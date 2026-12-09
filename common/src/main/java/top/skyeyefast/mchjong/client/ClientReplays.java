package top.skyeyefast.mchjong.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TenhouReplay;
import top.skyeyefast.mchjong.network.ChunkedPayload;
import top.skyeyefast.mchjong.network.ChunkedTransfer;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.replay.ReplayStore;

public final class ClientReplays {
    private static final ChunkedTransfer TRANSFER = new ChunkedTransfer();
    private static final ExecutorService LOCAL_SCANNER = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "MChjong local replays");
        thread.setDaemon(true);
        return thread;
    });
    private static Object connection;
    private ClientReplays() {}

    public static void tick() {
        Object current = Minecraft.getInstance().getConnection();
        if (connection != current) { TRANSFER.reset(); connection = current; }
        TRANSFER.expire(Util.getMillis());
    }

    public static void receive(ChunkedPayload payload) {
        tick();
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null) return;
        try {
            var completed = TRANSFER.accept(payload, Util.getMillis());
            if (completed == null) return;
            if (completed.kind() == ChunkedPayload.Kind.REPLAY_INDEX) {
                var index = ReplayCodec.decode(completed.text(), ReplayMatch.Index.class);
                Screen parent = client.gui.screen() instanceof ReplayBrowserScreen browser ? browser.parent() : client.gui.screen();
                client.gui.setScreen(new ReplayBrowserScreen(parent, index));
            } else if (completed.kind() == ChunkedPayload.Kind.REPLAY_MATCH) {
                var match = ReplayCodec.decode(completed.text(), ReplayMatch.class);
                if (match == null || match.handCount() == 0) throw new IllegalArgumentException("Empty replay");
                // Compile and validate every completed hand before user-controlled seeking can render it.
                ReplayCodec.validate(match);
                client.gui.setScreen(new ReplayScreen(client.gui.screen(), match));
            } else {
                throw new IllegalArgumentException("Unexpected replay chunk kind: " + completed.kind());
            }
        } catch (RuntimeException failure) {
            TRANSFER.reset();
            LoggerFactory.getLogger("mchjong").warn("Rejected invalid replay transfer", failure);
            client.gui.hud.getChat().addClientSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
        }
    }

    public record LocalMatch(Path file, ReplayMatch.Header header) {}
    public record LocalCatalog(List<LocalMatch> matches, int skipped) {}

    public static void list(int page, String search, boolean oldestFirst) {
        list(page, search, oldestFirst, "", ReplayMatch.CompletionFilter.ALL);
    }

    public static void list(int page, String search, boolean oldestFirst,
                            String variant, ReplayMatch.CompletionFilter completion) {
        var client = Minecraft.getInstance();
        if (client.getConnection() != null) client.getConnection().sendCommand("mchjong replays " + (page + 1)
            + " " + oldestFirst + " " + searchArgument(search) + " " + variantArgument(variant)
            + " " + completion.name().toLowerCase(Locale.ROOT));
    }

    public static void open(UUID id) {
        var client = Minecraft.getInstance();
        if (client.getConnection() != null) client.getConnection().sendCommand("mchjong replay " + id);
    }

    public static void delete(UUID id, String search, boolean oldestFirst) {
        delete(id, search, oldestFirst, "", ReplayMatch.CompletionFilter.ALL);
    }

    public static void delete(UUID id, String search, boolean oldestFirst,
                              String variant, ReplayMatch.CompletionFilter completion) {
        var client = Minecraft.getInstance();
        if (client.getConnection() != null) client.getConnection().sendCommand("mchjong replay " + id + " delete "
            + oldestFirst + " " + searchArgument(search) + " " + variantArgument(variant)
            + " " + completion.name().toLowerCase(Locale.ROOT));
    }

    static String variantArgument(String variant) {
        return variant == null || variant.isBlank() ? "all" : variant.strip().toLowerCase(Locale.ROOT);
    }

    static String searchArgument(String search) {
        // Brigadier's escapeIfRequired returns an empty string unchanged; an argument still needs quotes.
        return search.isEmpty() ? "\"\"" : com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired(search);
    }

    public static Path exportDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("replays/mchjong");
    }

    public static CompletableFuture<LocalCatalog> scanLocalAsync() {
        return CompletableFuture.supplyAsync(ClientReplays::scanLocal, LOCAL_SCANNER);
    }

    public static LocalCatalog scanLocal() {
        Path dir = exportDirectory();
        if (!Files.isDirectory(dir)) return new LocalCatalog(List.of(), 0);
        var found = new ArrayList<LocalMatch>();
        int skipped = 0;
        try (var files = Files.newDirectoryStream(dir, "*.json")) {
            for (Path file : files) {
                if (!Files.isRegularFile(file)) continue;
                if (file.getFileName().toString().endsWith(".tenhou.json")) {
                    skipped++;
                    continue;
                }
                try {
                    found.add(new LocalMatch(file, readLocalHeader(file)));
                } catch (IOException | RuntimeException ignored) {
                    skipped++;
                }
            }
        } catch (IOException failure) {
            LoggerFactory.getLogger("mchjong").warn("Cannot list local replays in {}", dir, failure);
        }
        return new LocalCatalog(List.copyOf(found), skipped);
    }

    public static LocalCatalog filterLocal(LocalCatalog catalog, String search, boolean oldestFirst,
                                           String variant, ReplayMatch.CompletionFilter completion) {
        String query = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        String variantFilter = variant == null ? "" : variant.strip().toLowerCase(Locale.ROOT);
        var filtered = new ArrayList<LocalMatch>();
        for (var entry : catalog.matches()) {
            ReplayMatch.Header header = entry.header();
            if (!variantFilter.isEmpty() && !header.variant().key().equals(variantFilter)) continue;
            if (completion == ReplayMatch.CompletionFilter.FINISHED && !header.complete()) continue;
            if (completion == ReplayMatch.CompletionFilter.ONGOING && header.complete()) continue;
            if (query.isEmpty()
                || header.id().toString().contains(query)
                || header.names().stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).contains(query)))
                filtered.add(entry);
        }
        Comparator<LocalMatch> order = Comparator.comparingLong(entry -> entry.header().updatedAt());
        if (!oldestFirst) order = order.reversed();
        filtered.sort(order.thenComparing(entry -> entry.header().id()));
        return new LocalCatalog(List.copyOf(filtered), catalog.skipped());
    }

    public static LocalCatalog listLocal(String search, boolean oldestFirst,
                                         String variant, ReplayMatch.CompletionFilter completion) {
        return filterLocal(scanLocal(), search, oldestFirst, variant, completion);
    }

    private static ReplayMatch.Header readLocalHeader(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > ReplayStore.MAX_BYTES)
            throw new IOException("Invalid replay file size");
        String text = Files.readString(file, StandardCharsets.UTF_8);
        try {
            ReplayMatch match = ReplayCodec.decode(text, ReplayMatch.class);
            if (match == null || match.handCount() == 0) throw new IOException("Empty replay");
            return match.header();
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid native replay", invalid);
        }
    }

    public static ReplayMatch loadLocal(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > ReplayStore.MAX_BYTES)
            throw new IOException("Invalid replay file size");
        String text = Files.readString(file, StandardCharsets.UTF_8);
        try {
            ReplayMatch match = ReplayCodec.decode(text, ReplayMatch.class);
            if (match == null || match.handCount() == 0) throw new IOException("Empty replay");
            ReplayCodec.validate(match);
            return match;
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid native replay", invalid);
        }
    }

    public static Path export(ReplayMatch match) throws IOException {
        boolean tenhou = TenhouReplay.supports(match);
        Path path = exportDirectory().resolve(match.id() + (tenhou ? ".tenhou.json" : ".json"));
        String json = tenhou ? TableNetworking.JSON.toJson(TenhouReplay.export(match)) : ReplayCodec.encode(match);
        ReplayStore.atomicWrite(path, json.getBytes(StandardCharsets.UTF_8));
        return path.toAbsolutePath();
    }
}
