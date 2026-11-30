package top.skyeyefast.mchjong.smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.MahjongTableItem;
import top.skyeyefast.mchjong.world.TableGeometry;

/**
 * Captures a mahjong table screen in the seated and immersive views at several window sizes, so layout changes can be
 * compared without playing to the same state by hand. The table scene stops on the player's first turn in any variant;
 * the results scene plays a rigged Riichi mahjong self-drawn win and stops on its settlement; the replay scene ends
 * that match and opens its replay in the middle and at the end of the hand. Started by {@code runUiPreview}.
 */
public final class UiPreview implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("mchjong-preview");
    private static final BlockPos CENTER = new BlockPos(0, 64, 0);
    private static final java.util.Set<String> TABLE_SCREENS =
        java.util.Set.of("RiichiTableScreen", "McrTableScreen", "SichuanTableScreen", "TaiwanTableScreen");

    /** A window in pixels with the GUI scale that turns it into the GUI size being previewed. */
    private record Size(int width, int height, int guiScale) {
        static Size parse(String text) {
            var parts = text.trim().split("[x@]");
            return new Size(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
    }

    private enum Stage { TITLE, LANGUAGE, WORLD, SCREEN, RESULTS, MIDHAND, REPLAY, SETTLE, RESIZE, SEATED, MIDDLE, IMMERSIVE, DONE }

    private Path output;
    private String language, preset, variant, panel;
    private boolean stay, results, replay, midhand;
    private CompletableFuture<top.skyeyefast.mchjong.engine.ReplayMatch> replayMatch;
    private int settleTicks;
    private final List<Size> sizes = new ArrayList<>();
    private Stage stage = Stage.TITLE;
    private int wait, ticks, size, joined;
    private CompletableFuture<?> pending;

    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("mchjong.preview")) return;
        output = Path.of(System.getProperty("mchjong.preview.output"));
        language = System.getProperty("mchjong.preview.language", "zh_cn");
        preset = System.getProperty("mchjong.preview.preset", "");
        variant = System.getProperty("mchjong.preview.variant", "riichi");
        stay = Boolean.getBoolean("mchjong.preview.stay");
        String scene = System.getProperty("mchjong.preview.scene", "table");
        replay = scene.equals("replay");
        results = replay || scene.equals("results");
        midhand = scene.equals("midhand");
        panel = System.getProperty("mchjong.preview.panel", "");
        if (results && !variant.equals("riichi")) throw new IllegalArgumentException("Rigged results need Riichi mahjong");
        // A settlement stays open only about ten seconds after its readout, so the results scene waits less.
        settleTicks = Integer.getInteger("mchjong.preview.settle", results ? 100 : 160);
        for (var entry : System.getProperty("mchjong.preview.sizes", "960x540@2").split(","))
            if (!entry.isBlank()) sizes.add(Size.parse(entry));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (stage == Stage.DONE) return;
        try {
            if (++ticks > 12_000) throw new IllegalStateException("Preview timed out at " + stage);
            if (wait > 0) { wait--; return; }
            if (pending != null) {
                if (!pending.isDone()) return;
                pending.join();
                pending = null;
            }
            switch (stage) {
                case TITLE -> {
                    if (client.screen instanceof AccessibilityOnboardingScreen onboarding) onboarding.onClose();
                    else if (client.screen instanceof TitleScreen) {
                        Files.createDirectories(output);
                        if (!client.options.languageCode.equals(language)) {
                            client.getLanguageManager().setSelected(language);
                            client.options.languageCode = language;
                            pending = client.reloadResourcePacks();
                        }
                        stage = Stage.LANGUAGE;
                    }
                }
                case LANGUAGE -> {
                    if (!panel.isBlank()) top.skyeyefast.mchjong.client.TableSettings.get().panelText =
                        top.skyeyefast.mchjong.client.TableSettings.PanelText.valueOf(panel.toUpperCase(java.util.Locale.ROOT));
                    FabricSmoke.createWorld(client, "ui-preview-" + System.currentTimeMillis(), "MChjong interface preview");
                    stage = Stage.WORLD;
                }
                case WORLD -> {
                    if (client.player == null || client.getSingleplayerServer() == null) return;
                    // Seating on the tick the player logs in can fail silently, leaving a match without the player.
                    if (joined == 0) joined = ticks;
                    if (ticks - joined < 40) return;
                    var server = client.getSingleplayerServer();
                    var id = client.player.getUUID();
                    pending = server.submit(() -> stageTable(server.getPlayerList().getPlayer(id)));
                    stage = Stage.SCREEN;
                }
                case SCREEN -> {
                    if (!tableScreen(client)) {
                        // The first click can reach the client before the table does; click again until it opens.
                        if (ticks % 40 == 0) {
                            var server = client.getSingleplayerServer();
                            var id = client.player.getUUID();
                            pending = server.submit(() -> open(server.getPlayerList().getPlayer(id)));
                        }
                        return;
                    }
                    // The dealing animation and the computer players' first turns need time to settle.
                    wait = results ? 0 : settleTicks;
                    stage = results ? Stage.RESULTS : midhand ? Stage.MIDHAND : Stage.SETTLE;
                }
                case MIDHAND -> {
                    // Autoplay has filled the rivers; stopping it leaves the table waiting for the player.
                    var server = client.getSingleplayerServer();
                    var id = client.player.getUUID();
                    pending = server.submit(() -> command(server.getPlayerList().getPlayer(id), "mchjong debug autoplay false"));
                    wait = 60;
                    stage = Stage.SETTLE;
                }
                case RESULTS -> {
                    // The rigged hand is played automatically up to its settlement, which then waits for the player.
                    if (press(client, "ui.mchjong.view_results")) return;
                    if (!present(client, "ui.mchjong.view_table")) return;
                    var server = client.getSingleplayerServer();
                    var id = client.player.getUUID();
                    pending = server.submit(() -> command(server.getPlayerList().getPlayer(id), "mchjong debug autoplay false"));
                    if (replay) {
                        // Ending the match saves its replay; the newest one of the player is then opened.
                        replayMatch = server.submit(() -> {
                            endMatch(server.getPlayerList().getPlayer(id));
                            return null;
                        }).thenCompose(ignored -> server.submit(() -> newestReplay(server, id)));
                        stage = Stage.REPLAY;
                        return;
                    }
                    wait = settleTicks;
                    stage = Stage.SETTLE;
                }
                case REPLAY -> {
                    if (!replayMatch.isDone()) return;
                    var match = replayMatch.join();
                    if (match == null) { replayMatch = client.getSingleplayerServer().submit(() -> newestReplay(client.getSingleplayerServer(), client.player.getUUID())); return; }
                    client.setScreen(new top.skyeyefast.mchjong.client.ReplayScreen(null, match));
                    wait = 20;
                    stage = Stage.SETTLE;
                }
                case SETTLE, RESIZE -> {
                    if (size == sizes.size()) { finish(client); return; }
                    resize(client, sizes.get(size));
                    wait = 10;
                    stage = Stage.SEATED;
                }
                case SEATED -> {
                    if (replay) {
                        // The replay is always on the canvas: the middle of the hand, then its end.
                        var screen = replayScreen(client);
                        press(client, "ui.mchjong.view_table");
                        if (!press(client, "replay.mchjong.first_step")) {
                            int before;
                            do { before = screen.cursor(); }
                            while (press(client, "replay.mchjong.previous_step") && screen.cursor() < before);
                        }
                        for (int step = 0; step < 6; step++) press(client, "replay.mchjong.next_step");
                        if (screen.cursor() != 6 || present(client, "ui.mchjong.view_table"))
                            throw new IllegalStateException("Replay preview failed to reach middle step 6 (cursor=" + screen.cursor() + ")");
                        wait = 10;
                        stage = Stage.MIDDLE;
                        return;
                    }
                    if (press(client, "ui.mchjong.view_seated")) { wait = 10; return; }
                    capture(client, "seated");
                    press(client, "ui.mchjong.view_immersive");
                    wait = 15;
                    stage = Stage.IMMERSIVE;
                }
                case MIDDLE -> {
                    var screen = replayScreen(client);
                    if (screen.cursor() != 6 || present(client, "ui.mchjong.view_table"))
                        throw new IllegalStateException("Replay preview expected middle frame at step 6 (cursor=" + screen.cursor() + ")");
                    capture(client, "middle");
                    if (!press(client, "replay.mchjong.last_step")) {
                        int before;
                        do { before = screen.cursor(); }
                        while (press(client, "replay.mchjong.next_step") && screen.cursor() > before);
                    }
                    press(client, "ui.mchjong.view_results");
                    wait = 10;
                    stage = Stage.IMMERSIVE;
                }
                case IMMERSIVE -> {
                    if (replay) {
                        var screen = replayScreen(client);
                        if (screen.cursor() <= 6 || !present(client, "ui.mchjong.view_table"))
                            throw new IllegalStateException("Replay preview expected settled end frame (cursor=" + screen.cursor() + ")");
                    }
                    capture(client, replay ? "end" : "immersive");
                    size++;
                    stage = Stage.RESIZE;
                }
                case DONE -> { }
            }
        } catch (Throwable failure) {
            LOG.error("Interface preview failed", failure);
            stage = Stage.DONE;
            try {
                Files.createDirectories(output);
                Files.writeString(output.resolve("FAIL.txt"), failure.toString());
            } catch (java.io.IOException writeFailure) {
                LOG.error("Cannot write failure marker", writeFailure);
            }
            client.stop();
        }
    }

    /** Places an automatic table with stools and a stocked case, seats the player east and starts against bots. */
    private Void stageTable(ServerPlayer player) {
        if (player == null) throw new IllegalStateException("The preview player is missing");
        var level = player.level();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            level.setBlock(CENTER.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        player.teleportTo(level, CENTER.getX() + .5, CENTER.getY(), CENTER.getZ() + 3.5, java.util.Set.of(), 180, 30, false);
        var furniture = new ItemStack(MahjongContent.AUTO_TABLE);
        player.setItemInHand(InteractionHand.MAIN_HAND, furniture);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(CENTER), Direction.UP, CENTER.below(), false);
        if (!((MahjongTableItem) furniture.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, furniture, hit)).consumesAction())
            throw new IllegalStateException("Cannot place the preview table");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int seat = 0; seat < 4; seat++)
            level.setBlock(TableGeometry.stool(CENTER, seat), MahjongContent.STOOL.defaultBlockState(), 3);
        var table = (MahjongTableBlockEntity) level.getBlockEntity(CENTER);
        table.equipment().boxes().setItem(0, variant.equals("riichi") ? PointStickMenuSmoke.stockedBox(TileMaterial.BONE, DyeColor.GREEN)
            : cardBox());
        table.useEquipment(player, new ItemStack(MahjongContent.CLOTH_ITEM));
        String pos = CENTER.getX() + " " + CENTER.getY() + " " + CENTER.getZ();
        var commands = new ArrayList<>(List.of("mchjong debug clock false", "mchjong debug seed 7",
            "mchjong debug seat @s " + pos + " 0"));
        // Rigged walls need the Mahjong Soul four-player preset.
        if (results) commands.addAll(List.of("mchjong debug autoplay true", "mchjong debug rig " + pos + " riichi_tsumo",
            "mchjong debug start " + pos + " riichi mahjong_soul_4"));
        else {
            if (midhand) commands.add("mchjong debug autoplay true");
            commands.add("mchjong debug start " + pos + " " + variant + (preset.isBlank() ? "" : " " + preset));
        }
        for (String command : commands) command(player, command);
        var session = table.participantRoom(player);
        if (session == null || session.lobby() || session.seatOf(player.getUUID()) < 0)
            throw new IllegalStateException("The preview player is not seated in the started match");
        return open(player);
    }

    /** A complete case with flowers and one scoring-card kit per seat, as the Chinese variants require. */
    private static ItemStack cardBox() {
        var box = MahjongSupplies.stockedBox(top.skyeyefast.mchjong.engine.RedFives.NONE);
        var items = MahjongSupplies.contents(box);
        int slot = MahjongSupplies.TILE_SLOTS;
        for (int[] cards : new int[][]{{100, 4}, {50, 16}, {10, 40}, {8, 40}, {1, 64}, {1, 16}, {-500, 4}}) {
            var stack = new ItemStack(MahjongContent.SCORING_CARD, cards[1]);
            stack.set(MahjongComponents.POINTS, cards[0]);
            items.set(slot++, stack);
        }
        MahjongSupplies.setContents(box, items);
        return box;
    }

    /** Clicks the table top as the seated player, which opens the table screen. */
    private static Void open(ServerPlayer player) {
        var table = (MahjongTableBlockEntity) player.level().getBlockEntity(CENTER);
        table.use(player, new BlockHitResult(Vec3.atCenterOf(CENTER).add(0, .5, 0), Direction.UP, CENTER, false));
        return null;
    }

    /** Ends the single-player match as its exit button does, which saves the replay. */
    private static void endMatch(ServerPlayer player) {
        var table = (MahjongTableBlockEntity) player.level().getBlockEntity(CENTER);
        var session = table.participantRoom(player);
        table.sessionControl(player, new top.skyeyefast.mchjong.network.TableSessionControlPayload(CENTER, session.tableId(),
            top.skyeyefast.mchjong.network.TableSessionControlPayload.Operation.REQUEST_EXIT, session.decision(), false));
    }

    private static top.skyeyefast.mchjong.engine.ReplayMatch newestReplay(net.minecraft.server.MinecraftServer server, java.util.UUID player) {
        var store = new top.skyeyefast.mchjong.replay.ReplayStore(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
            .resolve("data/mchjong/replays"), top.skyeyefast.mchjong.network.TableNetworking.JSON);
        try {
            var index = store.list(player, 0, "", false);
            return index.matches().isEmpty() ? null : store.load(player, index.matches().getFirst().id());
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot read the preview replay", failure);
        }
    }

    private static Void command(ServerPlayer player, String command) {
        try {
            player.level().getServer().getCommands().getDispatcher().execute(command,
                player.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
            throw new IllegalStateException("/" + command + ": " + failure.getMessage(), failure);
        }
        return null;
    }

    private static top.skyeyefast.mchjong.client.ReplayScreen replayScreen(Minecraft client) {
        if (client.screen instanceof top.skyeyefast.mchjong.client.ReplayScreen screen) return screen;
        throw new IllegalStateException("Expected ReplayScreen, found " + client.screen);
    }

    private static boolean tableScreen(Minecraft client) {
        return client.screen != null && (TABLE_SCREENS.contains(client.screen.getClass().getSimpleName())
            || client.screen instanceof top.skyeyefast.mchjong.client.ReplayScreen);
    }

    private static void resize(Minecraft client, Size size) {
        long window = client.getWindow().handle();
        GLFW.glfwRestoreWindow(window);
        client.options.guiScale().set(size.guiScale());
        GLFW.glfwSetWindowSize(window, size.width(), size.height());
        client.resizeGui();
    }

    /** Presses the screen's button labelled with the translation key; the view toggle names the view it switches to. */
    private static boolean press(Minecraft client, String key) {
        var button = button(client, key);
        if (button != null) button.onPress(new net.minecraft.client.input.MouseButtonInfo(0, 0));
        return button != null;
    }

    private static boolean present(Minecraft client, String key) { return button(client, key) != null; }

    private static AbstractButton button(Minecraft client, String key) {
        if (client.screen == null) return null;
        for (var child : client.screen.children())
            if (child instanceof AbstractButton button && button.visible
                && button.getMessage().getContents() instanceof TranslatableContents contents && contents.getKey().equals(key))
                return button;
        return null;
    }

    private void capture(Minecraft client, String view) {
        if (!tableScreen(client)) throw new IllegalStateException("The table screen closed before the " + view + " capture");
        var window = client.getWindow();
        String name = (replay ? "replay-" : results ? "results-" : midhand ? "midhand-" : "") + (variant.equals("riichi") ? "" : variant + "-") + window.getGuiScaledWidth() + "x" + window.getGuiScaledHeight() + "-" + view + ".png";
        int width = window.getWidth(), height = window.getHeight(), scale = (int) window.getGuiScale();
        var done = new CompletableFuture<Void>();
        Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(output.resolve(name));
                LOG.info("Captured {} from a {}x{} window at GUI scale {}", name, width, height, scale);
                done.complete(null);
            } catch (java.io.IOException failure) {
                done.completeExceptionally(failure);
            }
        });
        pending = done;
    }

    private void finish(Minecraft client) throws java.io.IOException {
        Files.writeString(output.resolve("DONE.txt"), "Captured " + sizes.size() * 2 + (replay ? " replay" : results ? " result" : " table") + " screens.\n");
        stage = Stage.DONE;
        if (!stay) client.stop();
    }
}
