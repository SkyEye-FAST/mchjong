package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.platform.ResourceIds;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.config.BuiltinPresets;
import top.skyeyefast.mchjong.config.PresetArchives;

/** The back ID travels with physical tiles; missing artwork resolves to the default pattern. */
public final class TileBackPresets {
    public static final ResourceLocation DEFAULT = BuiltinPresets.DEFAULT;
    private static Map<ResourceLocation, ResourceLocation> local = Map.of(), server = Map.of();
    private static Map<ResourceLocation, String> localNames = Map.of(), serverNames = Map.of();
    private static Set<ResourceLocation> localTextures = Set.of(), serverTextures = Set.of();
    private static List<ResourceLocation> choices = java.util.stream.Stream.concat(
        java.util.stream.Stream.of(DEFAULT), BuiltinPresets.BACKS.stream()).toList();
    private TileBackPresets() {}

    public static List<ResourceLocation> choices() { return choices; }
    public static PresetSource source(ResourceLocation id) { return PresetSource.of(server.containsKey(id), local.containsKey(id)); }
    public static Component label(ResourceLocation id) {
        if (DEFAULT.equals(id)) return Component.translatable("preset.mchjong.default_back");
        String name = serverNames.getOrDefault(id, localNames.get(id));
        if (name != null) return Component.literal(name);
        if (BuiltinPresets.BACKS.contains(id)) return Component.translatable(switch (id.getPath()) {
            case "creeper" -> "entity.minecraft.creeper";
            case "diamond" -> "item.minecraft.diamond";
            default -> "preset.mchjong.back." + id.getPath();
        });
        return Component.literal(id.toString());
    }
    public static ResourceLocation texture(ResourceLocation id) {
        ResourceLocation custom = server.getOrDefault(id, local.get(id));
        if (custom != null) return custom;
        if (BuiltinPresets.BACKS.contains(id)) return ResourceIds.of("mchjong",
            "textures/preset/back/" + id.getPath() + ".png");
        return TileMesh.BACK;
    }
    public static void installLocal(Map<ResourceLocation, PresetArchives.Back> backs) throws IOException {
        local = install(backs, "local_backs", localTextures);
        localNames = names(backs);
        localTextures = Set.copyOf(local.values());
        update();
    }
    public static void installServer(Map<ResourceLocation, PresetArchives.Back> backs) throws IOException {
        server = install(backs, "server_backs", serverTextures);
        serverNames = names(backs);
        serverTextures = Set.copyOf(server.values());
        update();
    }
    public static void clearServer() {
        var textures = Minecraft.getInstance().getTextureManager();
        for (var id : serverTextures) textures.release(id);
        server = Map.of(); serverNames = Map.of(); serverTextures = Set.of();
        update();
    }

    private static Map<ResourceLocation, ResourceLocation> install(Map<ResourceLocation, PresetArchives.Back> backs,
            String prefix, Set<ResourceLocation> previous) throws IOException {
        var textures = Minecraft.getInstance().getTextureManager();
        var loaded = new HashMap<ResourceLocation, ResourceLocation>();
        var newTextures = new HashSet<ResourceLocation>();
        var images = new HashMap<ResourceLocation, NativeImage>();
        try {
            for (var entry : backs.entrySet()) {
                ResourceLocation id = entry.getKey();
                var image = NativeImage.read(new ByteArrayInputStream(entry.getValue().image()));
                if (image.getWidth() != 256 || image.getHeight() != 384) {
                    image.close();
                    throw new IOException("Invalid tile back dimensions: " + id);
                }
                images.put(id, image);
            }
            for (var entry : images.entrySet()) {
                ResourceLocation id = entry.getKey();
                ResourceLocation texture = ResourceIds.of("mchjong",
                    prefix + "/" + id.getNamespace() + "/" + id.getPath());
                textures.register(texture, new DynamicTexture(entry.getValue()));
                textures.getTexture(texture).setFilter(true, false);
                loaded.put(id, texture);
                newTextures.add(texture);
            }
        } catch (IOException | RuntimeException failure) {
            for (var entry : images.entrySet()) if (!loaded.containsKey(entry.getKey())) entry.getValue().close();
            throw failure;
        }
        for (var old : previous) if (!newTextures.contains(old)) textures.release(old);
        return Map.copyOf(loaded);
    }
    private static Map<ResourceLocation, String> names(Map<ResourceLocation, PresetArchives.Back> backs) {
        var result = new HashMap<ResourceLocation, String>();
        backs.forEach((id, back) -> result.put(id, back.name()));
        return Map.copyOf(result);
    }
    private static void update() {
        PresetSource.changed();
        var ids = new HashSet<>(local.keySet());
        ids.addAll(server.keySet());
        choices = java.util.stream.Stream.concat(java.util.stream.Stream.of(DEFAULT),
            java.util.stream.Stream.concat(BuiltinPresets.BACKS.stream(),
                ids.stream().filter(id -> !BuiltinPresets.BACKS.contains(id))
                    .sorted(java.util.Comparator.comparing(ResourceLocation::toString)))).toList();
        TileRenderTypes.reload();
    }
}
