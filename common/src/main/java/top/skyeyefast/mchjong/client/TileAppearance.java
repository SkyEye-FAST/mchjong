package top.skyeyefast.mchjong.client;

import java.util.function.IntPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.TableEquipment;

/** Resolves each tile's material, back color and back pattern from the table or replay rules. */
final class TileAppearance {
    record Style(TileMaterial material, DyeColor back, ResourceLocation backPreset) {
        boolean glass() { return material == TileMaterial.GLASS; }
    }

    static final TileAppearance DEFAULT = uniform(TileMaterial.BONE, null, TileBackPresets.DEFAULT);
    private static final Style DEFAULT_GLASS = new Style(TileMaterial.GLASS, null, TileBackPresets.DEFAULT);

    private final Style opaque;
    private final Style glass;
    private final IntPredicate glassTile;

    private TileAppearance(Style opaque, Style glass, IntPredicate glassTile) {
        this.opaque = opaque;
        this.glass = glass;
        this.glassTile = glassTile;
    }

    static TileAppearance uniform(TileMaterial material, DyeColor back, ResourceLocation backPreset) {
        return new TileAppearance(new Style(material, back, backPreset), null, null);
    }

    static TileAppearance of(TableEquipment equipment, RiichiRules rules) {
        var opaque = new Style(equipment.material(), equipment.back(), equipment.backPreset());
        if (rules != null && rules.preset() == RiichiPreset.WASHIZU) {
            var chosen = equipment.glassAppearance();
            var glass = chosen != null ? new Style(chosen.material(), chosen.back(), chosen.backPreset()) : DEFAULT_GLASS;
            return new TileAppearance(opaque, glass, rules::glassTile);
        }
        return new TileAppearance(opaque, null, null);
    }

    static TileAppearance replay(ReplayMatch match) {
        if (match.variant() == MahjongVariant.RIICHI) {
            var rules = match.payload(RiichiReplay.class).rules();
            if (rules.preset() == RiichiPreset.WASHIZU)
                return new TileAppearance(DEFAULT.opaque, DEFAULT_GLASS, rules::glassTile);
        }
        return DEFAULT;
    }

    Style of(int tile) {
        return glass != null && tile >= 0 && glassTile.test(tile) ? glass : opaque;
    }

    Style opaque() { return opaque; }
    Style glassStyle() { return glass != null ? glass : opaque; }
    boolean hasOpaque() { return !opaque.glass(); }
    boolean hasGlass() { return glass != null || opaque.glass(); }

    /** True only for a revealed Washizu mahjong glass tile, whose face shows through its glass body. */
    boolean glassThrough(int tile) {
        return glass != null && tile >= 0 && glassTile.test(tile);
    }
}
