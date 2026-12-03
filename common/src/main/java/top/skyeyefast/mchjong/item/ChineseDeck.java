package top.skyeyefast.mchjong.item;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantApi;

/** The composition and appearance of a uniform Chinese mahjong tile set. */
@VariantApi
public record ChineseDeck(Composition composition, TileMaterial material, DyeColor back,
                          TileFacePreset preset, ResourceLocation backPreset) {
    public enum Composition { WITH_FLOWERS, WITHOUT_FLOWERS, SUITED_ONLY }

    public ChineseDeck {
        Objects.requireNonNull(composition);
        Objects.requireNonNull(material);
        Objects.requireNonNull(preset);
        Objects.requireNonNull(backPreset);
    }

    public List<Integer> tiles() {
        return switch (composition) {
            case WITH_FLOWERS -> Tile.standard144Set();
            case WITHOUT_FLOWERS -> Tile.set(false, RedFives.NONE);
            case SUITED_ONLY -> Tile.sichuanSet();
        };
    }

    /** Physical flowers have independent identities and use their own face artwork. */
    public TileData tile(int physicalId) {
        if (composition != Composition.SUITED_ONLY && Tile.red(physicalId))
            throw new IllegalArgumentException("Standard Chinese mahjong stock has no red fives");
        FlowerTile flower = composition == Composition.SUITED_ONLY ? null : FlowerTile.of(physicalId);
        int face = flower == null ? Tile.kind(physicalId) : switch (flower) {
            case SPRING -> 34;
            case SUMMER -> 35;
            case AUTUMN -> 36;
            case WINTER -> 37;
            case PLUM -> 38;
            case ORCHID -> 39;
            case BAMBOO -> 40;
            case CHRYSANTHEMUM -> 41;
        };
        return new TileData(face, material, false);
    }

    /** Inspect a case for one uniform subset without modifying inventory. */
    public static ChineseDeck select(ItemStack box, Composition composition) {
        var required = DeckAdmission.requirements(false, RedFives.NONE,
            composition == Composition.SUITED_ONLY, composition == Composition.WITH_FLOWERS);
        var appearance = DeckAdmission.inspect(box, required).appearance();
        return appearance == null ? null : new ChineseDeck(composition,
            appearance.material(), appearance.back(), appearance.face(), appearance.backPreset());
    }
}
