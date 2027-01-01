package top.skyeyefast.mchjong.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.PresetBundlePayload;
import top.skyeyefast.mchjong.network.PresetManifestPayload;
import top.skyeyefast.mchjong.network.PresetRequestPayload;
import top.skyeyefast.mchjong.network.RequestLimiter;

/** One server-wide collection loaded from ZIPs in the mod config directory. */
public final class ServerPresets {
    private static final Snapshot EMPTY = new Snapshot(List.of(),
        new PresetManifestPayload(UUID.randomUUID(), List.of("", "", "", "")), Map.of(), Set.of());
    private static Snapshot snapshot = EMPTY;
    private static final Map<String, ResourceLocation> appearances = new HashMap<>();
    private static final Map<String, ResourceLocation> voiceChoices = new HashMap<>();
    private static final Set<UUID> served = new HashSet<>();
    private static final Map<UUID, Integer> delayedRequests = new HashMap<>();
    private static final RequestLimiter REQUESTS = new RequestLimiter();
    private static ExecutorService worker;
    private static Loader loader;
    private static Future<Snapshot> pending;
    private static int ticks;
    private static final ResourceLocation DEFAULT_PRESET = BuiltinPresets.DEFAULT;

    private record Snapshot(List<byte[]> bundles, PresetManifestPayload manifest,
                            Map<ResourceLocation, PresetArchives.Stick> sharedSticks, Set<ResourceLocation> sharedVoices) {}

    private ServerPresets() {}

    public static void load(Path configDirectory) {
        stopWorker();
        loader = new Loader(configDirectory.resolve("mchjong/server-presets"));
        worker = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task, "MChjong server presets");
            thread.setDaemon(true);
            return thread;
        });
        pending = worker.submit(loader::poll);
    }

    public static void stop() {
        stopWorker();
        snapshot = EMPTY;
        appearances.clear();
        voiceChoices.clear();
        served.clear();
        delayedRequests.clear();
    }

    private static void stopWorker() {
        if (pending != null) pending.cancel(true);
        if (worker != null) worker.shutdownNow();
        worker = null;
        loader = null;
        pending = null;
        ticks = 0;
    }

    public static void tick(MinecraftServer server) {
        if (worker == null) return;
        if (pending != null && pending.isDone()) {
            try {
                var loaded = pending.get();
                if (loaded != null && !loaded.manifest().hashes().equals(snapshot.manifest().hashes())) {
                    snapshot = loaded;
                    served.clear();
                    delayedRequests.clear();
                    appearances.replaceAll((name, id) -> publicStick(id));
                    voiceChoices.replaceAll((name, id) -> publicVoice(id));
                    for (var player : server.getPlayerList().getPlayers()) send(player);
                }
            } catch (ExecutionException failure) {
                com.mojang.logging.LogUtils.getLogger().error("Cannot load server presets", failure.getCause());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                pending = null;
            }
        }
        delayedRequests.entrySet().removeIf(entry -> {
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.connection.isAcceptingMessages()) return true;
            if (!REQUESTS.allow(entry.getKey())) return false;
            sendBundles(player, entry.getValue());
            return true;
        });
        if (++ticks % 20 == 0 && pending == null) pending = worker.submit(loader::poll);
    }

    private static final class Loader {
        private final Path root;
        private PresetDirectory monitor;

        private Loader(Path root) { this.root = root; }

        private Snapshot poll() throws IOException, InterruptedException {
            if (monitor == null) monitor = new PresetDirectory(root);
            else if (!monitor.changed()) return null;
            try {
                var loaded = load();
                monitor.markApplied();
                return loaded;
            } catch (IOException | RuntimeException failure) {
                if (monitor.markFailed()) throw failure;
                return null;
            }
        }

        private Snapshot load() throws IOException, InterruptedException {
            var bundles = new ArrayList<byte[]>();
            var hashes = new ArrayList<String>();
            Map<ResourceLocation, PresetArchives.Stick> sticks = Map.of();
            Set<ResourceLocation> voices = Set.of();
            for (Kind kind : Kind.values()) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                var presets = PresetArchives.loadDirectory(root.resolve(kind.directory()), kind);
                boolean empty = switch (kind) {
                    case FACE -> presets.faces().isEmpty();
                    case BACK -> presets.backs().isEmpty();
                    case STICK -> presets.sticks().isEmpty();
                    case VOICE -> presets.voices().isEmpty();
                };
                if (kind == Kind.STICK) sticks = presets.sticks();
                if (kind == Kind.VOICE) voices = Set.copyOf(presets.voices().keySet());
                byte[] bundle = empty ? new byte[0] : PresetArchives.bundle(presets, kind);
                bundles.add(bundle);
                hashes.add(empty ? "" : PresetArchives.sha256(bundle));
            }
            return new Snapshot(List.copyOf(bundles), new PresetManifestPayload(UUID.randomUUID(), hashes), sticks, voices);
        }
    }

    public static void request(ServerPlayer player, PresetRequestPayload request) {
        if (!request.valid() || !snapshot.manifest().snapshot().equals(request.snapshot())) return;
        UUID id = player.getUUID();
        if (player.serverLevel().getServer().getPlayerList().getPlayer(id) != player) return;
        int kinds = 0;
        for (Kind kind : Kind.values()) {
            if ((request.kinds() & kind.bit()) != 0 && !snapshot.manifest().hash(kind).isEmpty()) kinds |= kind.bit();
        }
        // One transfer request per player for each advertised snapshot.
        if (kinds == 0 || !served.add(id)) return;
        if (REQUESTS.allow(id)) sendBundles(player, kinds);
        else delayedRequests.put(id, kinds);
    }

    private static void sendBundles(ServerPlayer player, int kinds) {
        for (Kind kind : Kind.values()) {
            if ((kinds & kind.bit()) == 0) continue;
            for (var part : PresetBundlePayload.split(snapshot.bundles().get(kind.ordinal()), kind))
                player.connection.send(PayloadPackets.clientbound(part));
        }
    }

    public static void send(ServerPlayer player) {
        player.connection.send(PayloadPackets.clientbound(snapshot.manifest()));
        for (var appearance : appearances.entrySet())
            player.connection.send(PayloadPackets.clientbound(new top.skyeyefast.mchjong.network.StickAppearancePayload(
                appearance.getKey(), appearance.getValue())));
        for (var choice : voiceChoices.entrySet())
            player.connection.send(PayloadPackets.clientbound(new top.skyeyefast.mchjong.network.VoiceAppearancePayload(
                choice.getKey(), choice.getValue())));
    }

    private static ResourceLocation publicStick(ResourceLocation id) {
        return snapshot.sharedSticks().containsKey(id) || BuiltinPresets.STICKS.contains(id) ? id : DEFAULT_PRESET;
    }

    private static ResourceLocation publicVoice(ResourceLocation id) {
        return snapshot.sharedVoices().contains(id) ? id : DEFAULT_PRESET;
    }

    public static void chooseStick(ServerPlayer player, ResourceLocation requested) {
        ResourceLocation publicId = publicStick(requested);
        String name = player.getGameProfile().getName();
        if (publicId.equals(appearances.put(name, publicId))) return;
        var payload = new top.skyeyefast.mchjong.network.StickAppearancePayload(name, publicId);
        for (var target : player.serverLevel().getServer().getPlayerList().getPlayers())
            target.connection.send(PayloadPackets.clientbound(payload));
    }

    public static void chooseVoice(ServerPlayer player, ResourceLocation requested) {
        ResourceLocation publicId = publicVoice(requested);
        String name = player.getGameProfile().getName();
        if (publicId.equals(voiceChoices.put(name, publicId))) return;
        var payload = new top.skyeyefast.mchjong.network.VoiceAppearancePayload(name, publicId);
        for (var target : player.serverLevel().getServer().getPlayerList().getPlayers())
            target.connection.send(PayloadPackets.clientbound(payload));
    }

    public static void leave(ServerPlayer player) {
        served.remove(player.getUUID());
        delayedRequests.remove(player.getUUID());
        String name = player.getGameProfile().getName();
        appearances.remove(name);
        voiceChoices.remove(name);
    }
}
