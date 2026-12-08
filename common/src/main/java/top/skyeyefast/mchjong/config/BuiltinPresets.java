package top.skyeyefast.mchjong.config;

import top.skyeyefast.mchjong.platform.ResourceIds;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** IDs shipped with the mod and available to every client and server. */
public final class BuiltinPresets {
    public static final ResourceLocation DEFAULT = id("default");
    public static final List<ResourceLocation> RESERVED_STICKS = List.of(id("bamboo"), id("lightning_rod"), id("end_rod"));
    public static final List<ResourceLocation> RESERVED_BACKS = List.of(id("creeper"), id("mojang"));
    public static final List<ResourceLocation> STICKS = List.of(id("bamboo"), id("lightning_rod"), id("end_rod"),
        id("ivory"), id("red_lacquer"), id("black_lacquer"), id("jade"), id("copper_chain"));
    public static final List<ResourceLocation> BACKS = List.of(id("creeper"), id("mojang"), id("plum_blossom"),
        id("coin"), id("double_lozenge"), id("key_fret"), id("diamond"));

    private BuiltinPresets() {}

    private static ResourceLocation id(String path) {
        return ResourceIds.of("mchjong", path);
    }
}
