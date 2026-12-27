package top.skyeyefast.mchjong.client;

import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.PresetBundlePayload;
import top.skyeyefast.mchjong.network.PresetManifestPayload;
import top.skyeyefast.mchjong.network.PresetRequestPayload;

/** Client resource definitions use Kansai artwork for unavailable IDs. */
public final class TileFacePresets {
    public record Definition(ResourceLocation atlas, ResourceLocation glyphs) {}
    private record BuiltinSource(ResourceLocation tiles, boolean blankWhiteDragon) {}
    private static Map<TileFacePreset, BuiltinSource> builtinSources = Map.of();
    private static ResourceManager activeResources;
    private static final Map<TileFacePreset, Definition> builtin = new HashMap<>();
    private static final Set<TileFacePreset> failedBuiltins = new HashSet<>();
    private static Map<TileFacePreset, Definition> local = Map.of();
    private static Map<TileFacePreset, String> localNames = Map.of();
    private static Map<TileFacePreset, Definition> server = Map.of();
    private static Map<TileFacePreset, String> serverNames = Map.of();
    private static final Set<ResourceLocation> builtinTextures = new HashSet<>();
    private static Set<ResourceLocation> serverTextures = Set.of();
    private static Set<ResourceLocation> localTextures = Set.of();
    private static List<TileFacePreset> choices = List.of();
    private static final Map<Kind, top.skyeyefast.mchjong.config.PresetDirectory> MONITORS = new EnumMap<>(Kind.class);
    private static int ticks;
    private static net.minecraft.client.multiplayer.ClientPacketListener connection;
    private static final Map<Kind, String> installed = new EnumMap<>(Kind.class);
    private static PresetManifestPayload manifest;
    private static int missing;
    private static UUID transfer;
    private static Kind transferKind;
    private static int nextPart, parts;
    private static ByteArrayOutputStream received;
    private static final Definition MISSING = new Definition(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation(),
        net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation());
    private TileFacePresets() {}

    public static List<TileFacePreset> choices() { return choices; }
    public static PresetSource source(TileFacePreset id) { return PresetSource.of(server.containsKey(id), localNames.containsKey(id)); }
    public static net.minecraft.network.chat.Component label(TileFacePreset preset) {
        String name = serverNames.getOrDefault(preset, localNames.get(preset));
        return name == null ? net.minecraft.network.chat.Component.translatable(preset.translationKey())
            : net.minecraft.network.chat.Component.literal(name);
    }
    public static Definition definition(TileFacePreset preset) {
        Definition resolved = resolve(preset);
        if (resolved != null) return resolved;
        if (!TileFacePreset.KANSAI.equals(preset)) {
            Definition fallback = resolve(TileFacePreset.KANSAI);
            if (fallback != null) return fallback;
        }
        return MISSING;
    }

    private static Definition resolve(TileFacePreset preset) {
        Definition custom = server.get(preset);
        if (custom != null) return custom;
        custom = local.get(preset);
        if (custom != null) return custom;
        Definition loaded = builtin.get(preset);
        if (loaded != null) return loaded;
        return loadBuiltin(preset);
    }

    private static Definition loadBuiltin(TileFacePreset preset) {
        BuiltinSource source = builtinSources.get(preset);
        if (source == null || activeResources == null || failedBuiltins.contains(preset)) return null;
        if (Minecraft.getInstance() == null) return null;
        try {
            var images = TileFaceImages.load(activeResources, source.tiles(), source.blankWhiteDragon());
            Definition registered = register(preset, images, "builtin_faces", builtinTextures);
            builtin.put(preset, registered);
            return registered;
        } catch (IOException | RuntimeException error) {
            failedBuiltins.add(preset);
            com.mojang.logging.LogUtils.getLogger().error("Cannot load tile face preset {}", preset.id(), error);
            return null;
        }
    }

    public static void reload(ResourceManager resources) {
        var sources = new HashMap<TileFacePreset, BuiltinSource>();
        resources.listResources("tile_face_presets", path -> path.getPath().endsWith(".json")).forEach((path, resource) -> {
            try (var reader = resource.openAsReader()) {
                String name = path.getPath().substring("tile_face_presets/".length(), path.getPath().length() - 5);
                var id = new TileFacePreset(top.skyeyefast.mchjong.platform.ResourceIds.of(path.getNamespace(), name));
                if (!TileFacePreset.BUILTINS.contains(id)) return;
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                sources.put(id, new BuiltinSource(top.skyeyefast.mchjong.platform.ResourceIds.of(json.get("tiles").getAsString()),
                    json.get("blank_white_dragon").getAsBoolean()));
            } catch (java.io.IOException | RuntimeException error) {
                com.mojang.logging.LogUtils.getLogger().error("Cannot load tile face preset {}", path, error);
            }
        });
        var client = Minecraft.getInstance();
        if (client != null) {
            var textures = client.getTextureManager();
            for (var old : builtinTextures) textures.release(old);
        }
        builtinTextures.clear();
        builtin.clear();
        failedBuiltins.clear();
        builtinSources = Map.copyOf(sources);
        activeResources = resources;

        Path root = presetsRoot();
        for (Kind kind : Kind.values()) {
            try {
                MONITORS.put(kind, new top.skyeyefast.mchjong.config.PresetDirectory(root, kind));
            } catch (IOException failure) {
                MONITORS.remove(kind);
                com.mojang.logging.LogUtils.getLogger().error("Cannot watch local {} presets", kind, failure);
            }
            if (reloadLocal(kind)) {
                var monitor = MONITORS.get(kind);
                if (monitor != null) monitor.markApplied();
            }
        }
        TileRenderTypes.reloadCloth();
        update();
    }

    private static Path presetsRoot() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/mchjong/presets");
    }

    private static boolean reloadLocal(Kind kind) {
        Path directory = presetsRoot().resolve(kind.directory());
        return switch (kind) {
            case FACE -> {
                var loaded = new HashMap<TileFacePreset, Definition>();
                var names = new HashMap<TileFacePreset, String>();
                var dynamic = new HashSet<ResourceLocation>();
                var composed = new HashMap<TileFacePreset, TileFaceImages.Pair>();
                try {
                    var archives = PresetArchives.loadDirectory(directory, Kind.FACE);
                    for (var entry : archives.faces().entrySet())
                        composed.put(entry.getKey(), TileFaceImages.compose(entry.getValue().tiles(), true));
                    for (var entry : archives.faces().entrySet()) {
                        loaded.put(entry.getKey(), register(entry.getKey(), composed.remove(entry.getKey()), "local_faces", dynamic));
                        names.put(entry.getKey(), entry.getValue().name());
                    }
                    for (var old : localTextures) if (!dynamic.contains(old)) Minecraft.getInstance().getTextureManager().release(old);
                    localTextures = Set.copyOf(dynamic);
                    local = Map.copyOf(loaded);
                    localNames = Map.copyOf(names);
                    update();
                    yield true;
                } catch (IOException | RuntimeException failure) {
                    for (var pair : composed.values()) { pair.atlas().close(); pair.glyphs().close(); }
                    com.mojang.logging.LogUtils.getLogger().error("Cannot load local tile face presets", failure);
                    yield false;
                }
            }
            case BACK -> {
                try {
                    TileBackPresets.installLocal(PresetArchives.loadDirectory(directory, Kind.BACK).backs());
                    yield true;
                } catch (IOException | RuntimeException failure) {
                    com.mojang.logging.LogUtils.getLogger().error("Cannot load local tile back presets", failure);
                    yield false;
                }
            }
            case STICK -> {
                try {
                    RiichiStickPresets.installLocal(PresetArchives.loadDirectory(directory, Kind.STICK).sticks());
                    yield true;
                } catch (IOException | RuntimeException failure) {
                    com.mojang.logging.LogUtils.getLogger().error("Cannot load local riichi stick presets", failure);
                    yield false;
                }
            }
            case VOICE -> {
                try {
                    VoicePresets.installLocal(PresetArchives.loadDirectory(directory, Kind.VOICE).voices());
                    yield true;
                } catch (IOException | RuntimeException failure) {
                    com.mojang.logging.LogUtils.getLogger().error("Cannot load local voice presets", failure);
                    yield false;
                }
            }
        };
    }

    public static void tick() {
        if (connection != null && connection != Minecraft.getInstance().getConnection()) clearServer();
        if (++ticks % 20 != 0 || Minecraft.getInstance().getOverlay() != null) return;
        Path root = presetsRoot();
        for (Kind kind : Kind.values()) {
            var monitor = MONITORS.get(kind);
            if (monitor == null) {
                try {
                    monitor = new top.skyeyefast.mchjong.config.PresetDirectory(root, kind);
                    MONITORS.put(kind, monitor);
                } catch (IOException failure) {
                    com.mojang.logging.LogUtils.getLogger().error("Cannot watch local {} presets", kind, failure);
                    continue;
                }
                if (reloadLocal(kind)) monitor.markApplied();
                continue;
            }
            try {
                if (monitor.changed() && reloadLocal(kind)) monitor.markApplied();
            } catch (IOException failure) {
                com.mojang.logging.LogUtils.getLogger().error("Cannot inspect local {} presets", kind, failure);
            }
        }
    }

    public static void receive(PresetManifestPayload payload) {
        var current = Minecraft.getInstance().getConnection();
        if (current == null) return;
        if (connection != null && connection != current) clearServer();
        if (manifest != null && manifest.snapshot().equals(payload.snapshot())) return;
        connection = current;
        manifest = payload;
        resetTransfer();
        missing = 0;
        for (Kind kind : Kind.values()) {
            String hash = manifest.hash(kind);
            if (hash.equals(installed.get(kind))) continue;
            try {
                if (hash.isEmpty()) {
                    apply(kind, new PresetArchives.Collection(Map.of(), Map.of(), Map.of(), Map.of()));
                    installed.put(kind, hash);
                    continue;
                }
                if (loadCached(kind, hash)) continue;
            } catch (IOException | RuntimeException failure) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot apply cached {} presets", kind, failure);
            }
            if (!hash.isEmpty()) missing |= kind.bit();
        }
        if (missing != 0) current.send(PayloadPackets.serverbound(new PresetRequestPayload(payload.snapshot(), missing)));
    }

    public static void receive(PresetBundlePayload chunk) {
        if (connection == null || connection != Minecraft.getInstance().getConnection()
            || (missing & chunk.kind().bit()) == 0) return;
        if (chunk.part() == 0) {
            transfer = chunk.transfer(); transferKind = chunk.kind(); nextPart = 0; parts = chunk.parts();
            received = new ByteArrayOutputStream();
        }
        if (!chunk.transfer().equals(transfer) || chunk.kind() != transferKind || chunk.part() != nextPart || chunk.parts() != parts
            || received.size() + chunk.data().length > PresetArchives.MAX_ARCHIVE_BYTES) {
            resetTransfer();
            return;
        }
        received.writeBytes(chunk.data());
        if (++nextPart != parts) return;
        byte[] bundle = received.toByteArray();
        resetTransfer();
        Kind kind = chunk.kind();
        String hash = PresetArchives.sha256(bundle);
        if (!hash.equals(manifest.hash(kind))) return;
        try {
            applyBundle(kind, hash, bundle);
            missing &= ~kind.bit();
            saveCached(kind, hash, bundle);
        } catch (IOException | RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().warn("Cannot apply or cache server {} presets", kind, failure);
        }
    }

    private static void resetTransfer() {
        transfer = null;
        transferKind = null;
        received = null;
    }

    private static Path cacheDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("cache/mchjong/server-presets");
    }

    private static String cachePrefix(Kind kind) { return kind.name().toLowerCase(Locale.ROOT) + "-"; }

    private static boolean loadCached(Kind kind, String hash) throws IOException {
        Path file = cacheDirectory().resolve(cachePrefix(kind) + hash + ".bin");
        if (!Files.isRegularFile(file)) return false;
        try (var input = Files.newInputStream(file)) {
            byte[] bytes = input.readNBytes(PresetArchives.MAX_ARCHIVE_BYTES + 1);
            if (bytes.length > PresetArchives.MAX_ARCHIVE_BYTES || !hash.equals(PresetArchives.sha256(bytes))) return false;
            applyBundle(kind, hash, bytes);
            return true;
        }
    }

    private static void saveCached(Kind kind, String hash, byte[] bundle) throws IOException {
        Path directory = Files.createDirectories(cacheDirectory());
        String prefix = cachePrefix(kind);
        Path target = directory.resolve(prefix + hash + ".bin");
        Path temporary = Files.createTempFile(directory, prefix, ".tmp");
        try {
            Files.write(temporary, bundle);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        try (var files = Files.newDirectoryStream(directory, prefix + "*.bin")) {
            for (Path file : files) {
                if (!file.equals(target) && Files.isRegularFile(file)) Files.deleteIfExists(file);
            }
        }
    }

    private static void applyBundle(Kind kind, String hash, byte[] bytes) throws IOException {
        apply(kind, PresetArchives.read(new ByteArrayInputStream(bytes), kind));
        installed.put(kind, hash);
    }

    private static void apply(Kind kind, PresetArchives.Collection archive) throws IOException {
        switch (kind) {
            case FACE -> install(archive.faces());
            case BACK -> TileBackPresets.installServer(archive.backs());
            case STICK -> RiichiStickPresets.installServer(archive.sticks());
            case VOICE -> VoicePresets.installServer(archive.voices());
        }
    }

    private static void install(Map<TileFacePreset, PresetArchives.Images> images) throws IOException {
        var textures = Minecraft.getInstance().getTextureManager();
        var loaded = new HashMap<TileFacePreset, Definition>();
        var names = new HashMap<TileFacePreset, String>();
        var locations = new HashSet<ResourceLocation>();
        var composed = new HashMap<TileFacePreset, TileFaceImages.Pair>();
        try {
            for (var entry : images.entrySet()) composed.put(entry.getKey(), TileFaceImages.compose(entry.getValue().tiles(), true));
        } catch (IOException | RuntimeException failure) {
            for (var pair : composed.values()) { pair.atlas().close(); pair.glyphs().close(); }
            throw failure;
        }
        for (var entry : images.entrySet()) {
            var preset = entry.getKey();
            loaded.put(preset, register(preset, composed.get(preset), "server_faces", locations));
            names.put(preset, entry.getValue().name());
        }
        for (var old : serverTextures) if (!locations.contains(old)) textures.release(old);
        serverTextures = Set.copyOf(locations);
        server = Map.copyOf(loaded);
        serverNames = Map.copyOf(names);
        update();
    }

    private static Definition register(TileFacePreset preset, TileFaceImages.Pair pair, String prefix,
                                       Set<ResourceLocation> locations) {
        String path = prefix + "/" + preset.id().getNamespace() + "/" + preset.id().getPath();
        var atlasId = top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", path + "/tiles");
        var glyphsId = top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", path + "/glyphs");
        var textures = Minecraft.getInstance().getTextureManager();
        textures.register(atlasId, new DynamicTexture(pair.atlas()));
        textures.register(glyphsId, new TileFaceTexture(pair.glyphs()));
        textures.getTexture(atlasId).setFilter(true, false);
        locations.add(atlasId); locations.add(glyphsId);
        return new Definition(atlasId, glyphsId);
    }

    private static void clearServer() {
        for (var location : serverTextures) Minecraft.getInstance().getTextureManager().release(location);
        serverTextures = Set.of(); server = Map.of(); serverNames = Map.of(); connection = null;
        TileBackPresets.clearServer();
        RiichiStickPresets.clearServer();
        VoicePresets.clearServer();
        installed.clear();
        manifest = null;
        missing = 0;
        resetTransfer();
        update();
    }

    private static void update() {
        PresetSource.changed();
        var ids = new HashSet<>(builtinSources.keySet());
        ids.addAll(local.keySet());
        ids.addAll(server.keySet());
        choices = ids.stream().sorted(java.util.Comparator
            .comparingInt((TileFacePreset id) -> {
                int index = TileFacePreset.BUILTINS.indexOf(id);
                return index < 0 ? TileFacePreset.BUILTINS.size() : index;
            }).thenComparing(TileFacePreset::getSerializedName)).toList();
        TileRenderTypes.reload();
    }
}
