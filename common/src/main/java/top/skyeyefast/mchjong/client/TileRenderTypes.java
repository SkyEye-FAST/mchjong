package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.platform.ResourceIds;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Lit tile surfaces: smooth printed faces and crisp low-resolution body materials. */
public final class TileRenderTypes extends RenderType {
    private static final java.util.Map<ResourceLocation, RenderType> FACE_TYPES = new java.util.HashMap<>();
    public static RenderType faces(top.skyeyefast.mchjong.item.TileFacePreset preset) {
        var texture = TileMesh.glyphs(preset);
        if (texture.equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation()))
            return RenderType.entityCutout(texture);
        return FACE_TYPES.computeIfAbsent(texture, location ->
            material("mchjong_tile_faces", new TextureStateShard(location, true, true)));
    }
    public static final ResourceLocation PLAIN = ResourceIds.of("mchjong", "textures/tile/plain.png");
    public static final RenderType BACKS = material("mchjong_tile_backs", PLAIN);
    private static final java.util.Map<ResourceLocation, RenderType> BACK_PATTERNS = new java.util.HashMap<>();
    public static final RenderType BACK_PATTERN = backPattern(TileBackPresets.DEFAULT);
    public static RenderType backPattern(ResourceLocation preset) {
        ResourceLocation texture = TileBackPresets.texture(preset);
        return BACK_PATTERNS.computeIfAbsent(texture, key -> create("mchjong_back_pattern", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, false, true, CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(key, true, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(CULL)
                .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false)));
    }
    private static final java.util.Map<ResourceLocation, RenderType> STICKS = new java.util.HashMap<>();
    public static RenderType sticks(int points) {
        return STICKS.computeIfAbsent(FurnitureMesh.stickTexture(points), texture -> material("mchjong_point_sticks", texture));
    }
    private static final java.util.Map<ResourceLocation, RenderType> GUI = guiTypes(false);
    private static final java.util.Map<ResourceLocation, RenderType> GUI_DEPTH = guiTypes(true);
    private static final java.util.Map<top.skyeyefast.mchjong.item.TileMaterial, RenderType> BODIES =
        new java.util.EnumMap<>(top.skyeyefast.mchjong.item.TileMaterial.class);
    static {
        for (var tile : top.skyeyefast.mchjong.item.TileMaterial.values())
            if (tile != top.skyeyefast.mchjong.item.TileMaterial.GLASS)
                BODIES.put(tile, material("mchjong_tile_" + tile.getSerializedName(), bodyTexture(tile), false));
    }
    public static final RenderType GLASS = create("mchjong_glass_tiles", DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS, 1536, false, true, CompositeState.builder()
            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
            .setTextureState(new TextureStateShard(bodyTexture(top.skyeyefast.mchjong.item.TileMaterial.GLASS), false, false))
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(CULL)
            .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false));

    private TileRenderTypes() {
        super("mchjong_tiles", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, false, () -> {}, () -> {});
    }

    public static ResourceLocation bodyTexture(top.skyeyefast.mchjong.item.TileMaterial material) {
        return ResourceIds.of("mchjong", "textures/tile_material/" + material.texture() + ".png");
    }

    public static ResourceLocation backTexture(top.skyeyefast.mchjong.item.TileMaterial material,
                                               net.minecraft.world.item.DyeColor dye) {
        return TileMesh.usesMaterialBack(material, dye) ? bodyTexture(material) : PLAIN;
    }

    public static RenderType body(top.skyeyefast.mchjong.item.TileMaterial material) {
        return material == top.skyeyefast.mchjong.item.TileMaterial.GLASS ? GLASS : BODIES.get(material);
    }

    public static RenderType back(top.skyeyefast.mchjong.item.TileMaterial material,
                                  net.minecraft.world.item.DyeColor dye) {
        return TileMesh.usesMaterialBack(material, dye) ? body(material) : BACKS;
    }

    public static RenderType gui(ResourceLocation texture) {
        return GUI.computeIfAbsent(texture, key -> guiMaterial("mchjong_gui", key, true, false));
    }
    public static RenderType guiDepth(ResourceLocation texture) {
        return GUI_DEPTH.computeIfAbsent(texture, key -> guiMaterial("mchjong_gui_depth", key, true, true));
    }
    public static void reload() {
        FACE_TYPES.clear(); BACK_PATTERNS.clear();
        GUI.clear(); GUI.putAll(guiTypes(false));
        GUI_DEPTH.clear(); GUI_DEPTH.putAll(guiTypes(true));
    }

    private static java.util.Map<ResourceLocation, RenderType> guiTypes(boolean depth) {
        var result = new java.util.HashMap<ResourceLocation, RenderType>();
        result.put(TileMesh.BACK, guiMaterial("mchjong_gui_backs", TileMesh.BACK, true, depth));
        result.put(TableIndicator.CONSOLE_TEXTURE, guiMaterial("mchjong_gui_console", TableIndicator.CONSOLE_TEXTURE, false, depth));
        for (var material : top.skyeyefast.mchjong.item.TileMaterial.values()) {
            var texture = bodyTexture(material);
            result.put(texture, guiMaterial("mchjong_gui_" + material.getSerializedName(), texture, false, depth));
        }
        return result;
    }

    private static RenderType guiMaterial(String name, ResourceLocation texture, boolean blur, boolean depth) {
        return create(name, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 1536,
            false, false, CompositeState.builder()
                .setShaderState(RENDERTYPE_TEXT_SEE_THROUGH_SHADER)
                .setTextureState(new TextureStateShard(texture, blur, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(depth ? LEQUAL_DEPTH_TEST : NO_DEPTH_TEST)
                .setWriteMaskState(depth ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                .setLightmapState(LIGHTMAP).createCompositeState(false));
    }

    private static RenderType material(String name, ResourceLocation texture) {
        return material(name, texture, true);
    }

    private static RenderType material(String name, ResourceLocation texture, boolean blur) {
        return material(name, new TextureStateShard(texture, blur, false));
    }

    private static RenderType material(String name, TextureStateShard texture) {
        // Vanilla entityCutoutNoCull (including entitySmoothCutout) forces nearest sampling.
        return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536,
            false, false, CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                .setTextureState(texture)
                .setCullState(CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(false));
    }

    private static final java.util.Set<ResourceLocation> LOADED_CLOTHS = new java.util.HashSet<>();

    private static ResourceLocation clothId(net.minecraft.world.item.DyeColor dye, boolean folded) {
        return top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "cloth/" + dye.getName() + (folded ? "/folded" : "/table"));
    }

    public static RenderType cloth(net.minecraft.world.item.DyeColor dye, boolean folded) {
        var id = clothId(dye, folded);
        if (!LOADED_CLOTHS.contains(id)) {
            var client = net.minecraft.client.Minecraft.getInstance();
            if (client != null) {
                client.getTextureManager().register(id, new ClothTexture(dye, folded));
                LOADED_CLOTHS.add(id);
            }
        }
        return RenderType.entityCutout(id);
    }

    public static void reloadCloth() {
        var client = net.minecraft.client.Minecraft.getInstance();
        if (client != null) {
            var textures = client.getTextureManager();
            for (var id : LOADED_CLOTHS) textures.release(id);
        }
        LOADED_CLOTHS.clear();
    }

}
