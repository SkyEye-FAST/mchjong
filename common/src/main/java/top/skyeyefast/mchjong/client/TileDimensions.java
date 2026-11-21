package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.AABB;
import top.skyeyefast.mchjong.engine.MahjongVariant;

/** Physical envelope in blocks on the 2.625-block felt. */
public record TileDimensions(float width, float height, float depth) {
    /** Reference geometry used by {@link TileMesh} before per-variant scaling. */
    static final TileDimensions CANONICAL = new TileDimensions(.104f, .160f, .0726f);
    /** AMOS 28 mm tile (20.5 x 28 x 16.5 mm) on a 700 mm felt, scaled 1.12x for readability. */
    public static final TileDimensions SMALL = new TileDimensions(20.5f * 2.625f / 700 * 1.12f, 28.0f * 2.625f / 700 * 1.12f, 16.5f * 2.625f / 700 * 1.12f);
    /** Taiwanese 36 mm tile (26 x 36 x 19 mm) on an 815 mm felt, scaled 1.05x for readability. */
    public static final TileDimensions TAIWAN = new TileDimensions(26.0f * 2.625f / 815 * 1.05f, 36.0f * 2.625f / 815 * 1.05f, 19.0f * 2.625f / 815 * 1.05f);
    /** Chinese 42 mm tile (32 x 42 x 22 mm) on an 875 mm 40-size felt. */
    public static final TileDimensions LARGE = new TileDimensions(32.0f * 2.625f / 875, 42.0f * 2.625f / 875, 22.0f * 2.625f / 875);

    public static TileDimensions of(MahjongVariant variant) {
        return switch (variant) {
            case RIICHI -> SMALL;
            case TAIWAN -> TAIWAN;
            case MCR, SICHUAN -> LARGE;
        };
    }

    public float ratio() { return height / width; }
    /** Unrotated tile-local box centered on the mesh origin: width along x, height along y, depth along z. */
    public AABB bounds() {
        return new AABB(-width / 2.0, -height / 2.0, -depth / 2.0, width / 2.0, height / 2.0, depth / 2.0);
    }

    /** Scales the current pose from the canonical mesh to this envelope; apply once after its rotations. */
    public void apply(PoseStack pose) {
        pose.scale(width / CANONICAL.width, height / CANONICAL.height, depth / CANONICAL.depth);
    }
}
