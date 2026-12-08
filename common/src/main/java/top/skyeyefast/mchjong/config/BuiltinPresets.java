package top.skyeyefast.mchjong.config;

import java.util.List;
import net.minecraft.resources.Identifier;

/** IDs shipped with the mod and available to every client and server. */
public final class BuiltinPresets {
    public static final Identifier DEFAULT = id("default");
    public static final List<Identifier> RESERVED_STICKS = List.of(id("bamboo"), id("lightning_rod"), id("end_rod"));
    public static final List<Identifier> RESERVED_BACKS = List.of(id("creeper"), id("mojang"));
    public static final List<Identifier> STICKS = List.of(id("bamboo"), id("lightning_rod"), id("end_rod"),
        id("ivory"), id("red_lacquer"), id("black_lacquer"), id("jade"), id("copper_chain"));
    public static final List<Identifier> BACKS = List.of(id("creeper"), id("mojang"), id("plum_blossom"),
        id("coin"), id("double_lozenge"), id("key_fret"), id("diamond"));

    private BuiltinPresets() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("mchjong", path);
    }
}
