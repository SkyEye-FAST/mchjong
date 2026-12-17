package top.skyeyefast.mchjong.smoke;

import java.util.function.Function;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.client.CalculatorScreen;
import top.skyeyefast.mchjong.client.RiichiAudio;
import top.skyeyefast.mchjong.client.ScrollingButtonList;
import top.skyeyefast.mchjong.client.TableResults;
import top.skyeyefast.mchjong.client.TableScreens;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.stats.StatisticsStore;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.MahjongTableItem;
import top.skyeyefast.mchjong.world.TableGeometry;

/**
 * Captures table views, settlement pages, replays and related screens at the requested window sizes.
 * Started by {@code runUiPreview} in an isolated world.
 */
public final class UiPreview implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("mchjong-preview");
    private static final BlockPos CENTER = new BlockPos(0, 64, 0);
    private static final String TABLE_POS = CENTER.getX() + " " + CENTER.getY() + " " + CENTER.getZ();
    private static final Size NAVIGATION_SIZE = new Size(960, 540, 2);

    /** A window in pixels with the GUI scale that turns it into the GUI size being previewed. */
    private record Size(int width, int height, int guiScale) {
        static Size parse(String text) {
            var parts = text.trim().split("[x@]");
            return new Size(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
    }

    private record ScreenCapture(String name, String type, Runnable open, Runnable afterResize) {
        ScreenCapture(String name, String type, Runnable open) { this(name, type, open, () -> {}); }
        boolean matches(Screen screen) { return screen != null && screen.getClass().getSimpleName().equals(type); }
    }

    private enum Stage { TITLE, LANGUAGE, WORLD, SCREEN, SCREENS_SETUP, SCREENS_OPEN, SCREENS_READY, SCREENS_CAPTURE,
        RESULTS, RESULT_READOUT, RESULT_PAGE, RESULT_SEATED, RESULT_IMMERSIVE,
        MIDHAND, REPLAY, SETTLE, RESIZE, SEATED, MIDDLE, IMMERSIVE, DONE }

    private Path output;
    private String language, preset, variant, panel;
    private boolean stay, results, replay, midhand, screens;
    private CompletableFuture<top.skyeyefast.mchjong.engine.ReplayMatch> replayMatch;
    private CompletableFuture<RiichiView> resultView;
    private final List<TableResults.Page> resultPages = new ArrayList<>();
    private List<ScreenCapture> screenCaptures;
    private Screen openedScreen;
    private int screenIndex, pageIndex, openedAt, captured;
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
        screens = scene.equals("screens");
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
                    if (client.gui.screen() instanceof AccessibilityOnboardingScreen onboarding) onboarding.onClose();
                    else if (client.gui.screen() instanceof TitleScreen) {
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
                    if (screens ? !lobbyScreen(client) : !tableScreen(client)) {
                        // The first click can reach the client before the table does; click again until it opens.
                        if (ticks % 40 == 0) {
                            var server = client.getSingleplayerServer();
                            var id = client.player.getUUID();
                            pending = server.submit(() -> open(server.getPlayerList().getPlayer(id)));
                        }
                        return;
                    }
                    if (screens) {
                        resize(client, NAVIGATION_SIZE);
                        if (!variant.equals(room(client).variant().key())) selectLobbyVariant(client);
                        wait = settleTicks;
                        stage = Stage.SCREENS_SETUP;
                        return;
                    }
                    // The dealing animation and the computer players' first turns need time to settle.
                    wait = results ? 0 : settleTicks;
                    stage = results ? Stage.RESULTS : midhand ? Stage.MIDHAND : Stage.SETTLE;
                }
                case SCREENS_SETUP -> {
                    if (!lobbyScreen(client) || !variant.equals(room(client).variant().key())) return;
                    submit(client, UiPreview::seedProfile);
                    screenCaptures = screens(client);
                    stage = Stage.SCREENS_OPEN;
                }
                case SCREENS_OPEN -> {
                    if (screenIndex == screenCaptures.size()) { finish(client); return; }
                    resize(client, NAVIGATION_SIZE);
                    screenCaptures.get(screenIndex).open().run();
                    openedAt = ticks;
                    stage = Stage.SCREENS_READY;
                }
                case SCREENS_READY -> {
                    var target = screenCaptures.get(screenIndex);
                    if (!target.matches(client.gui.screen())) {
                        if (ticks - openedAt > 200) throw new IllegalStateException("Expected " + target.type()
                            + " for " + target.name() + ", found " + client.gui.screen());
                        return;
                    }
                    if (target.name() == null) {
                        screenIndex++;
                        stage = Stage.SCREENS_OPEN;
                        return;
                    }
                    resize(client, sizes.get(size));
                    target.afterResize().run();
                    openedScreen = client.gui.screen();
                    wait = 12;
                    stage = Stage.SCREENS_CAPTURE;
                }
                case SCREENS_CAPTURE -> {
                    var target = screenCaptures.get(screenIndex);
                    if (client.gui.screen() != openedScreen) throw new IllegalStateException(target.name() + " closed before capture");
                    save(client, "screens-" + target.name() + "-" + variantPrefix() + guiSize(client) + ".png");
                    if (++size < sizes.size()) {
                        resize(client, sizes.get(size));
                        target.afterResize().run();
                        openedScreen = client.gui.screen();
                        wait = 12;
                    } else {
                        size = 0;
                        screenIndex++;
                        stage = Stage.SCREENS_OPEN;
                    }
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
                    if (replay) {
                        // Ending the match saves its replay; the newest one of the player is then opened.
                        replayMatch = server.submit(() -> {
                            command(server.getPlayerList().getPlayer(id), "mchjong debug autoplay false");
                            endMatch(server.getPlayerList().getPlayer(id));
                            return null;
                        }).thenCompose(ignored -> server.submit(() -> newestReplay(server, id)));
                        stage = Stage.REPLAY;
                        return;
                    }
                    pending = resultView = server.submit(() -> {
                        var player = server.getPlayerList().getPlayer(id);
                        command(player, "mchjong debug autoplay false");
                        // Keep the settlement available while its page animations and window changes run on the client.
                        server.tickRateManager().setFrozen(true);
                        return ((RiichiSession) previewTable(player).participantRoom(player)).view(id);
                    });
                    wait = settleTicks;
                    stage = Stage.RESULT_READOUT;
                }
                case RESULT_READOUT -> {
                    var readout = RiichiAudio.result(CENTER, resultView.join());
                    if (readout == null || !readout.complete()) return;
                    resultPages.add(TableResults.Page.HAND);
                    resultPages.add(TableResults.Page.POINTS);
                    if (present(client, resultKey(TableResults.Page.STAKES))) resultPages.add(TableResults.Page.STAKES);
                    if (present(client, resultKey(TableResults.Page.MATCH))) resultPages.add(TableResults.Page.MATCH);
                    if (present(client, resultKey(TableResults.Page.PAYMENTS))) resultPages.add(TableResults.Page.PAYMENTS);
                    stage = Stage.SETTLE;
                }
                case RESULT_PAGE -> {
                    requirePress(client, resultKey(resultPages.get(pageIndex)));
                    press(client, "ui.mchjong.view_seated");
                    wait = 32;
                    stage = Stage.RESULT_SEATED;
                }
                case RESULT_SEATED -> {
                    captureResult(client, "seated");
                    requirePress(client, "ui.mchjong.view_immersive");
                    wait = 15;
                    stage = Stage.RESULT_IMMERSIVE;
                }
                case RESULT_IMMERSIVE -> {
                    captureResult(client, "immersive");
                    if (++pageIndex < resultPages.size()) stage = Stage.RESULT_PAGE;
                    else {
                        pageIndex = 0;
                        size++;
                        stage = Stage.RESIZE;
                    }
                }
                case REPLAY -> {
                    if (!replayMatch.isDone()) return;
                    var match = replayMatch.join();
                    if (match == null) { replayMatch = client.getSingleplayerServer().submit(() -> newestReplay(client.getSingleplayerServer(), client.player.getUUID())); return; }
                    client.gui.setScreen(new top.skyeyefast.mchjong.client.ReplayScreen(null, match));
                    wait = 20;
                    stage = Stage.SETTLE;
                }
                case SETTLE, RESIZE -> {
                    if (size == sizes.size()) { finish(client); return; }
                    resize(client, sizes.get(size));
                    wait = 10;
                    stage = results && !replay ? Stage.RESULT_PAGE : Stage.SEATED;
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

    private List<ScreenCapture> screens(Minecraft client) {
        var captures = new ArrayList<ScreenCapture>();
        captures.add(new ScreenCapture("lobby", client.gui.screen().getClass().getSimpleName(), () -> {}));
        if (variant.equals("riichi")) {
            captures.add(new ScreenCapture("hand-visibility", "TableLobbyScreen", () ->
                requirePress(client, "lobby.mchjong.match_settings"), () -> requirePress(client, "settings.mchjong.hand_visibility.label")));
        }
        captures.add(new ScreenCapture("help", "TableHelpScreen", () ->
            requirePress(client, room(client).equipmentProblems().getFirst().translationKey())));
        captures.add(new ScreenCapture("table-options", "TableOptionsScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "settings.mchjong.scopes");
        }));
        captures.add(new ScreenCapture("rules", switch (variant) {
            case "mcr", "zung_jung" -> "FixedRulesScreen";
            case "sichuan" -> "SichuanRulesScreen";
            case "taiwan" -> "TaiwanRulesScreen";
            case "hong_kong" -> "HongKongRulesScreen";
            default -> "RiichiRulesScreen";
        }, () -> {
            requirePress(client, "settings.mchjong.scope.room");
            requirePress(client, "rules.mchjong.title");
        }));
        if (List.of("riichi", "sichuan", "taiwan").contains(variant)) {
            captures.add(new ScreenCapture("rules-preset", "Overlay", () -> requirePress(client, "rules.mchjong.preset"),
                () -> reopenDropdown(client, "rules.mchjong.preset")));
        }
        if (variant.equals("riichi") || variant.equals("taiwan")) {
            captures.add(new ScreenCapture("rules-yaku", "YakuSelectionScreen", () -> {
                closeDropdown(client);
                requirePress(client, variant.equals("riichi") ? "rules.mchjong.group.scoring" : "taiwan.mchjong.payment_rules");
                requirePress(client, "rules.mchjong.yaku_set.select");
            }));
        }
        if (List.of("riichi", "mcr", "sichuan", "taiwan").contains(variant)) {
            captures.add(new ScreenCapture("rules-help", "TableHelpScreen", () -> {
                closeDropdown(client);
                if (client.gui.screen().getClass().getSimpleName().equals("YakuSelectionScreen")) client.gui.screen().onClose();
                requirePress(client, "rules.mchjong.explanation");
            }));
        }
        captures.add(new ScreenCapture("clock", "TableClockScreen", () -> {
            if (client.gui.screen().getClass().getSimpleName().equals("TableHelpScreen")) client.gui.screen().onClose();
            client.gui.screen().onClose();
            requirePress(client, "ui.mchjong.clock_settings");
        }));
        captures.add(new ScreenCapture("settings", "TableSettingsScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "settings.mchjong.scope.personal");
            requirePress(client, "settings.mchjong.title");
        }));
        captures.add(new ScreenCapture("choice", "Overlay", () -> {
            requirePress(client, "settings.mchjong.tab.2");
            requirePress(client, "settings.mchjong.panel_text");
        }, () -> reopenDropdown(client, "settings.mchjong.panel_text")));
        captures.add(new ScreenCapture("presets", "PersonalPresetsScreen", () -> {
            closeDropdown(client);
            client.gui.screen().onClose();
            requirePress(client, "settings.mchjong.personal_presets");
        }));
        captures.add(new ScreenCapture("invitation", "TableInviteScreen", () -> {
            client.gui.screen().onClose();
            client.gui.screen().onClose();
            requirePress(client, "ui.mchjong.invite");
        }));
        captures.add(new ScreenCapture("exit", "TableExitScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "room.mchjong.dissolve");
        }));
        captures.add(new ScreenCapture("replays", "ReplayBrowserScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "replay.mchjong.title");
        }));
        captures.add(new ScreenCapture("profile", "ProfileScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "profile.mchjong.title");
        }));
        captures.add(new ScreenCapture("leaderboard", "LeaderboardScreen", () -> requirePress(client, "leaderboard.mchjong.title")));
        captures.add(new ScreenCapture(null, variant.equals("riichi") ? "RiichiTableScreen" : "ChineseTableScreen", () -> {
            client.gui.setScreen(null);
            submit(client, player -> {
                var table = previewTable(player);
                table.useEquipment(player, new ItemStack(MahjongContent.CLOTH_ITEM));
                startMatch(player);
                return open(player);
            });
        }));
        captures.add(new ScreenCapture("participants", "TableParticipantsScreen", () -> {
            requirePress(client, "settings.mchjong.scopes");
            requirePress(client, "settings.mchjong.scope.room");
            requirePress(client, "room.mchjong.participants");
        }));
        captures.add(new ScreenCapture("leave", "TableLeaveScreen", () -> submit(client, player -> {
            player.stopRiding();
            return null;
        })));
        captures.add(new ScreenCapture("box", "MahjongBoxScreen", () -> {
            client.gui.screen().onClose();
            submit(client, player -> {
                var box = PointStickMenuSmoke.stockedBox(TileMaterial.BONE, DyeColor.GREEN);
                var contents = MahjongSupplies.contents(box);
                contents.set(MahjongSupplies.DYE_SLOT, new ItemStack(MahjongContent.MAHJONG_DYE, 16));
                MahjongSupplies.setContents(box, contents);
                player.setItemInHand(InteractionHand.MAIN_HAND, box);
                box.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
                return null;
            });
        }));
        captures.add(new ScreenCapture("box-face", "MahjongBoxFaceScreen", () -> requirePress(client, "box.mchjong.preset_choice")));
        captures.add(new ScreenCapture("box-back", "MahjongBoxBackScreen", () -> {
            client.gui.screen().onClose();
            requirePress(client, "box.mchjong.back_choice");
        }));
        captures.add(new ScreenCapture("point-sticks", "PointStickScreen", () -> {
            client.gui.screen().onClose();
            client.gui.screen().onClose();
            submit(client, UiPreview::openDrawer);
        }));
        captures.add(new ScreenCapture("calculator-waits", "CalculatorScreen", () -> {
            client.gui.setScreen(null);
            CalculatorScreen.open(null, calculatorHand(room(client).variant(), false));
        }));
        captures.add(new ScreenCapture("calculator-score", "CalculatorScreen", () -> {
            client.gui.setScreen(null);
            CalculatorScreen.open(null, calculatorHand(room(client).variant(), true));
        }));
        captures.add(new ScreenCapture("calculator-situation", "CalculatorScreen",
            () -> pressCalculatorPage(client, "situation"),
            () -> pressCalculatorPage(client, "situation")));
        captures.add(new ScreenCapture("calculator-details", "Details", () -> {
            pressCalculatorPage(client, "tiles");
            requirePress(client, "calculator.mchjong.details");
        }));
        captures.add(new ScreenCapture("calculator-standings", "CalculatorStandingsScreen", () -> {
            client.gui.setScreen(null);
            var variant = room(client).variant();
            // East trails two players, one of them by more than any Sichuan hand can make up on a third player's discard.
            var points = variant == MahjongVariant.RIICHI ? List.of(18_000L, 35_300L, 24_000L, 22_700L) : List.of(-12L, 30L, 4L, -22L);
            CalculatorScreen.open(null, calculatorHand(variant, true), null, () -> points);
            requirePress(client, "calculator.mchjong.standings");
        }));
        return captures;
    }

    /** A pure-characters hand waiting on the one and four of characters, which every variant scores. */
    private static CalculatorInput calculatorHand(MahjongVariant variant, boolean won) {
        var calculator = HandCalculators.get(variant).orElseThrow();
        var rules = calculator.presets().getFirst().rules();
        var setup = calculator.setup(rules);
        var tiles = new ArrayList<>(List.of(0, 4, 8, 12, 17, 20, 24, 28, 32, 5, 9, 18, 19));
        if (setup.handSize() == 16) tiles.addAll(List.of(40, 44, 48));
        var situation = new java.util.HashMap<String, String>();
        situation.put("method", "self_draw");
        situation.put("void_suit", "bamboo");
        return new CalculatorInput(variant, rules, tiles, List.of(), won ? 13 : null,
            setup.maxDoraIndicators() > 0 ? List.of(36) : List.of(), List.of(),
            setup.flowersAsTiles() ? List.of(136, 141) : List.of(), List.of(), situation, List.of());
    }

    private void selectLobbyVariant(Minecraft client) {
        String key = "variant.mchjong." + variant;
        if (!present(client, key)) {
            for (var child : client.gui.screen().children()) {
                if (child instanceof ScrollingButtonList variants) {
                    for (int i = 0; i < variants.children().size() && !present(client, key); i++)
                        variants.mouseScrolled(variants.getX() + 1, variants.getY() + 1, 0, -1);
                    break;
                }
            }
        }
        requirePress(client, key);
    }

    private void submit(Minecraft client, Function<ServerPlayer, Void> action) {
        var server = client.getSingleplayerServer();
        var id = client.player.getUUID();
        pending = server.submit(() -> action.apply(server.getPlayerList().getPlayer(id)));
    }

    private static Void openDrawer(ServerPlayer player) {
        var level = player.level();
        var pos = CENTER.west(3);
        level.setBlock(pos, MahjongContent.TABLE.defaultBlockState(), 3);
        MahjongContent.TABLE.setPlacedBy(level, pos, MahjongContent.TABLE.defaultBlockState(), player, new ItemStack(MahjongContent.TABLE_ITEM));
        var point = TableGeometry.world(pos, TableGeometry.drawerBounds(0).getCenter());
        var block = BlockPos.containing(point);
        level.getBlockState(block).useWithoutItem(level, player, new BlockHitResult(point, TableGeometry.SIDES[0], block, false));
        return null;
    }

    private static Void seedProfile(ServerPlayer player) {
        // The profile command requires a saved match summary, even in a fresh preview world.
        var room = previewTable(player).participantRoom(player);
        long now = System.currentTimeMillis();
        var summary = new MatchSummary(UUID.randomUUID(), room.variant(), room.capacity(), now - 60_000, now,
            false, room.seatOf(player.getUUID()), 0, 0, 25_000, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0,
            0, 0, 0, 0, 0, null, Map.of(), Map.of());
        var path = player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("data/mchjong/statistics");
        try {
            new StatisticsStore(path, TableNetworking.JSON).upsert(player.getUUID(), player.getGameProfile().name(), summary);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot seed the preview profile", failure);
        }
        return null;
    }

    /** Places and seats the preview player at the automatic table. */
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
        if (variant.equals("riichi") && preset.equalsIgnoreCase("washizu"))
            table.equipment().boxes().setItem(1, MahjongSupplies.completeBox(TileMaterial.GLASS, null));
        // The lobby explains the missing cloth. Install it when the screens scene is ready to start a match.
        if (!screens) table.useEquipment(player, new ItemStack(MahjongContent.CLOTH_ITEM));
        command(player, "mchjong debug clock false");
        command(player, "mchjong debug seed 7");
        command(player, "mchjong debug seat @s " + TABLE_POS + " 0");
        if (screens) {
            if (variant.equals("riichi") && !preset.isBlank()) {
                var target = top.skyeyefast.mchjong.engine.RiichiPreset.valueOf(preset.toUpperCase(Locale.ROOT));
                var session = table.participantRoom(player);
                if (session == null) throw new IllegalStateException("The preview player is not in the lobby");
                table.configureRules(player, MahjongVariant.RIICHI, session.tableId(),
                    session.incarnation(), session.decision(), target::config);
            }
            table.open(player);
            return null;
        }
        startMatch(player);
        return open(player);
    }

    private void startMatch(ServerPlayer player) {
        // Rigged walls need the Mahjong Soul four-player preset; Washizu mahjong plays out a hand with autoplay.
        if (results || midhand) command(player, "mchjong debug autoplay true");
        if (results) {
            if (preset.equalsIgnoreCase("washizu")) {
                command(player, "mchjong debug start " + TABLE_POS + " riichi washizu");
            } else {
                command(player, "mchjong debug rig " + TABLE_POS + " riichi_tsumo");
                command(player, "mchjong debug start " + TABLE_POS + " riichi mahjong_soul_4");
            }
        } else {
            command(player, "mchjong debug start " + TABLE_POS + " " + variant + (preset.isBlank() ? "" : " " + preset));
        }
        var session = previewTable(player).participantRoom(player);
        if (session == null || session.lobby() || session.seatOf(player.getUUID()) < 0)
            throw new IllegalStateException("The preview player is not seated in the started match");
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
        var table = previewTable(player);
        if (table.equipmentEditable()) table.open(player);
        else table.use(player, new BlockHitResult(Vec3.atCenterOf(CENTER).add(0, .5, 0), Direction.UP, CENTER, false));
        return null;
    }

    private static MahjongTableBlockEntity previewTable(ServerPlayer player) {
        return (MahjongTableBlockEntity) player.level().getBlockEntity(CENTER);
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
            .resolve("data/mchjong/replays"));
        try {
            var index = store.list(player, 0, "", false);
            return index.matches().isEmpty() ? null : store.load(player, index.matches().getFirst().id());
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot read the preview replay", failure);
        }
    }

    private static Void command(ServerPlayer player, String command) {
        try {
            var commands = player.level().getServer().getCommands();
            var source = player.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER);
            var parsed = commands.parseBox().parse(command, net.minecraft.commands.ParseContext.of(source));
            parsed.unpack();
            net.minecraft.commands.Commands.performCommand(source, parsed, command);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
            throw new IllegalStateException("/" + command + ": " + failure.getMessage(), failure);
        }
        return null;
    }

    private static top.skyeyefast.mchjong.client.ReplayScreen replayScreen(Minecraft client) {
        if (client.gui.screen() instanceof top.skyeyefast.mchjong.client.ReplayScreen screen) return screen;
        throw new IllegalStateException("Expected ReplayScreen, found " + client.gui.screen());
    }

    private static boolean tableScreen(Minecraft client) {
        return client.gui.screen() instanceof top.skyeyefast.mchjong.client.ChineseTableScreen
            || client.gui.screen() instanceof top.skyeyefast.mchjong.client.RiichiTableScreen
            || client.gui.screen() instanceof top.skyeyefast.mchjong.client.TableResultsScreen
            || client.gui.screen() instanceof top.skyeyefast.mchjong.client.ReplayScreen;
    }

    private static TableRoomView room(Minecraft client) {
        return client.level.getBlockEntity(CENTER) instanceof MahjongTableBlockEntity table ? table.clientRoom() : null;
    }

    private static boolean lobbyScreen(Minecraft client) {
        var room = room(client);
        return room != null && room.lobby() && room.viewerSeat() >= 0 && TableScreens.isOpen(client.gui.screen());
    }

    /** A dropdown opened over its screen closes when the window size changes; open it again from the same button. */
    private static void reopenDropdown(Minecraft client, String key) {
        if (!dropdownOpen(client)) requirePress(client, key);
    }

    /** Returns to the screen beneath a dropdown, unless a resize has already done so. */
    private static void closeDropdown(Minecraft client) {
        if (dropdownOpen(client)) client.gui.screen().onClose();
    }

    private static boolean dropdownOpen(Minecraft client) {
        return client.gui.screen().getClass().getSimpleName().equals("Overlay");
    }

    private static void resize(Minecraft client, Size size) {
        client.getWindow().setWindowed(size.width(), size.height());
        client.resizeGui();
        // The GUI scale option rejects values above what the current window allows, so set it after resizing.
        client.options.guiScale().set(size.guiScale());
        client.resizeGui();
    }

    private void pressCalculatorPage(Minecraft client, String page) {
        if (!press(client, "calculator.mchjong." + variant + ".page." + page))
            press(client, "calculator.mchjong.page." + page);
    }

    /** Presses the screen's button labelled with the translation key; the view toggle names the view it switches to. */
    private static boolean press(Minecraft client, String key) {
        var button = button(client, key);
        if (button != null) button.onPress(new net.minecraft.client.input.MouseButtonInfo(0, 0));
        return button != null;
    }

    private static boolean present(Minecraft client, String key) { return button(client, key) != null; }

    private static void requirePress(Minecraft client, String key) {
        var button = button(client, key);
        if (button == null || !button.active) throw new IllegalStateException("Cannot press " + key + " on " + client.gui.screen());
        button.onPress(new net.minecraft.client.input.MouseButtonInfo(0, 0));
    }

    private static AbstractButton button(Minecraft client, String key) {
        if (client.gui.screen() == null) return null;
        for (var child : client.gui.screen().children())
            if (child instanceof AbstractButton button && button.isVisible() && hasKey(button.getMessage(), key))
                return button;
        return null;
    }

    private static boolean hasKey(Component label, String key) {
        if (!(label.getContents() instanceof TranslatableContents contents)) return false;
        if (contents.getKey().equals(key)) return true;
        return contents.getKey().equals("settings.mchjong.toggle")
            && contents.getArgs()[0] instanceof Component name && hasKey(name, key);
    }

    private static String resultKey(TableResults.Page page) { return "ui.mchjong.result_page." + page.ordinal(); }

    private void captureResult(Minecraft client, String view) throws java.io.IOException {
        var page = resultPages.get(pageIndex);
        if (!present(client, resultKey(page))) throw new IllegalStateException("The settlement closed before the " + page + " capture");
        capture(client, view + "-" + page.name().toLowerCase(Locale.ROOT));
    }

    private String variantPrefix() { return variant.equals("riichi") ? "" : variant + "-"; }

    private static String guiSize(Minecraft client) {
        var window = client.getWindow();
        return window.getGuiScaledWidth() + "x" + window.getGuiScaledHeight();
    }

    private void capture(Minecraft client, String view) throws java.io.IOException {
        if (!tableScreen(client)) throw new IllegalStateException("The table screen closed before the " + view + " capture");
        save(client, (replay ? "replay-" : results ? "results-" : midhand ? "midhand-" : "")
            + variantPrefix() + guiSize(client) + "-" + view + ".png");
    }

    private void save(Minecraft client, String name) throws java.io.IOException {
        var window = client.getWindow();
        var done = new CompletableFuture<Void>();
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(output.resolve(name));
                LOG.info("Captured {} from a {}x{} window at GUI scale {}", name, window.getWidth(), window.getHeight(), (int) window.getGuiScale());
                done.complete(null);
            } catch (java.io.IOException failure) {
                done.completeExceptionally(failure);
            }
        });
        pending = done;
        captured++;
    }

    private void finish(Minecraft client) throws java.io.IOException {
        Files.writeString(output.resolve("DONE.txt"), "Captured " + captured + " screens.\n");
        stage = Stage.DONE;
        if (!stay) client.stop();
        else if (results && !replay) {
            var server = client.getSingleplayerServer();
            server.execute(() -> server.tickRateManager().setFrozen(false));
        }
    }
}
