package top.skyeyefast.mchjong.client;

import java.io.IOException;
import java.io.UncheckedIOException;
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
import java.util.function.Supplier;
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
    private static final ExecutorService REPLAYS = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "MChjong client replays");
        thread.setDaemon(true);
        return thread;
    });
    private static Object connection;
    private static CompletableFuture<ReplayMatch> pendingOpen;
    private ClientReplays() {}

    public static void tick() {
        Object current = Minecraft.getInstance().getConnection();
        if (connection != current) { cancelOpen(); TRANSFER.reset(); connection = current; }
        TRANSFER.expire(Util.getMillis());
    }

    public static void receive(ChunkedPayload payload) {
        tick();
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null) return;
        try {
            if (payload.part() == 0) cancelOpen();
            var completed = TRANSFER.accept(payload, Util.getMillis());
            if (completed == null) return;
            if (completed.kind() == ChunkedPayload.Kind.REPLAY_INDEX) {
                var index = ReplayCodec.decode(completed.text(), ReplayMatch.Index.class);
                Screen parent = client.gui.screen() instanceof ReplayBrowserScreen browser ? browser.parent() : client.gui.screen();
                client.gui.setScreen(new ReplayBrowserScreen(parent, index));
            } else if (completed.kind() == ChunkedPayload.Kind.REPLAY_MATCH) {
                openAsync(completed::text, () -> client.gui.hud.getChat().addClientSystemMessage(Component.translatable("message.mchjong.replay_unavailable")));
            } else {
                throw new IllegalArgumentException("Unexpected replay chunk kind: " + completed.kind());
            }
        } catch (RuntimeException failure) {
            TRANSFER.reset();
            LoggerFactory.getLogger("mchjong").warn("Rejected invalid replay transfer", failure);
            client.gui.hud.getChat().addClientSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
        }
    }

    static void cancelOpen() {
        var pending = pendingOpen;
        pendingOpen = null;
        if (pending != null) pending.cancel(false);
    }

    private static void openAsync(Supplier<String> source, Runnable invalid) {
        cancelOpen();
        var client = Minecraft.getInstance();
        var listener = client.getConnection();
        Screen parent = client.gui.screen();
        var request = CompletableFuture.supplyAsync(() -> {
            var match = decodeMatch(source.get());
            ReplayCodec.validate(match);
            return match;
        }, REPLAYS);
        pendingOpen = request;
        request.whenCompleteAsync((match, failure) -> {
            if (pendingOpen != request) return;
            pendingOpen = null;
            if (client.getConnection() != listener || client.gui.screen() != parent) return;
            if (failure == null) {
                try {
                    client.gui.setScreen(new ReplayScreen(parent, match));
                    return;
                } catch (RuntimeException error) {
                    failure = error;
                }
            }
            LoggerFactory.getLogger("mchjong").warn("Cannot open replay", failure);
            invalid.run();
        }, client);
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
        cancelOpen();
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
        return CompletableFuture.supplyAsync(ClientReplays::scanLocal, REPLAYS);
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
                    found.add(new LocalMatch(file, decodeMatch(readLocal(file)).header()));
                } catch (RuntimeException ignored) {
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

    static void openLocal(Path file, Runnable invalid) {
        openAsync(() -> readLocal(file), invalid);
    }

    private static String readLocal(Path file) {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > ReplayStore.MAX_BYTES)
                throw new IOException("Invalid replay file size");
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static ReplayMatch decodeMatch(String text) {
        var match = ReplayCodec.decode(text, ReplayMatch.class);
        if (match == null || match.handCount() == 0) throw new IllegalArgumentException("Empty replay");
        return match;
    }

    public static Path export(ReplayMatch match) throws IOException {
        boolean tenhou = TenhouReplay.supports(match);
        Path path = exportDirectory().resolve(match.id() + (tenhou ? ".tenhou.json" : ".json"));
        String json = tenhou ? TableNetworking.JSON.toJson(TenhouReplay.export(match)) : ReplayCodec.encode(match);
        ReplayStore.atomicWrite(path, json.getBytes(StandardCharsets.UTF_8));
        return path.toAbsolutePath();
    }
}
