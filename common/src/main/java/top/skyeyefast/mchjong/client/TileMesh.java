package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.item.TileMaterial;
import net.minecraft.world.item.DyeColor;

/** Material body, optional dyed back and opaque white face share one physical tile envelope. */
public final class TileMesh {
    private static final float WIDTH = TileDimensions.CANONICAL.width();
    private static final float HEIGHT = TileDimensions.CANONICAL.height();
    private static final float DEPTH = TileDimensions.CANONICAL.depth();
    public static final ResourceLocation BACK = top.skyeyefast.mchjong.platform.ResourceIds.of(MahjongContent.MOD_ID, "textures/tile/back.png");
    public static ResourceLocation atlas(top.skyeyefast.mchjong.item.TileFacePreset preset) {
        return TileFacePresets.definition(preset).atlas();
    }
    public static ResourceLocation glyphs(top.skyeyefast.mchjong.item.TileFacePreset preset) {
        return TileFacePresets.definition(preset).glyphs();
    }
    public static final int TILE_WIDTH = 256;
    public static final int TILE_HEIGHT = 384;
    public static final int ATLAS_WIDTH = 2048;
    public static final int ATLAS_HEIGHT = 4096;
    static final float CORE_BACK = -.011f;
    static final float CORE_FRONT = .0255f;
    public static final float SWATCH_U = (ATLAS_WIDTH - 16f) / ATLAS_WIDTH;
    public static final float SWATCH_V = (ATLAS_HEIGHT - 16f) / ATLAS_HEIGHT;
    private static final float[] OUTLINE = outline(WIDTH / 2, HEIGHT / 2, .003f);
    private static final float[] CAP_OUTLINE = outline(WIDTH / 2 - .0015f, HEIGHT / 2 - .0015f, .002f);
    private static final int[][] CAP_QUADS = {{0,1,4,5}, {1,2,3,4}, {5,6,7,0}};
    /** Half extents of the artwork on the canonical face. */
    private static final float ART_WIDTH = .048f, ART_HEIGHT = .073f;
    private TileMesh() {}

    public static int face(int tile) {
        if (tile < 0) throw new IllegalArgumentException("A concealed tile has no printed face");
        int kind = Tile.kind(tile);
        return Tile.red(tile) ? 34 + kind / 9 : kind;
    }

    public static int bodyColor(TileMaterial material, DyeColor dye) {
        return material == TileMaterial.GLASS && dye != null
            ? material.color() & 0xff000000 | dyeColor(dye) : material.color();
    }

    public static int backColor(TileMaterial material, DyeColor dye) {
        return dye != null && material != TileMaterial.GLASS
            ? 0xff000000 | dyeColor(dye) : bodyColor(material, dye);
    }

    static int dyeColor(DyeColor dye) {
        float[] rgb = dye.getTextureDiffuseColors();
        return (int) (rgb[0] * 255) << 16 | (int) (rgb[1] * 255) << 8 | (int) (rgb[2] * 255);
    }

    public static boolean usesMaterialBack(TileMaterial material, DyeColor dye) {
        return dye == null || material == TileMaterial.GLASS;
    }

    public static void drawBody(PoseStack pose, VertexConsumer vertices, int light, TileMaterial material, DyeColor dye) {
        band(pose, vertices, OUTLINE, CORE_BACK, OUTLINE, CORE_FRONT, bodyColor(material, dye), light, true, SWATCH_U, SWATCH_V);
    }

    public static void drawFace(PoseStack pose, VertexConsumer vertices, int tile, boolean concealed, int light) {
        drawFace(pose, vertices, tile, concealed, light, TileDimensions.CANONICAL);
    }

    /** As {@link #drawFace(PoseStack, VertexConsumer, int, boolean, int)} on a pose scaled to {@code dimensions}. */
    public static void drawFace(PoseStack pose, VertexConsumer vertices, int tile, boolean concealed, int light,
                                TileDimensions dimensions) {
        if (!concealed && tile >= 0) drawArtwork(pose, vertices, face(tile), light, dimensions);
        else drawWhiteFront(pose, vertices, light);
    }

    public static int artwork(top.skyeyefast.mchjong.item.TileData tile) {
        if (!tile.valid()) throw new IllegalArgumentException("Invalid tile design");
        return tile.flower() ? tile.face() + 3 : tile.red() ? 34 + tile.face() / 9 : tile.face();
    }

    /** Physical item designs include flowers without allocating riichi wall tile IDs to them. */
    public static void drawArtwork(PoseStack pose, VertexConsumer vertices, int face, int light) {
        drawArtwork(pose, vertices, face, light, TileDimensions.CANONICAL);
    }

    /**
     * Draws the artwork on a pose that {@link TileDimensions#apply} scales to {@code dimensions}; the atlas region is
     * cropped so the scaling does not stretch the engraving.
     */
    public static void drawArtwork(PoseStack pose, VertexConsumer vertices, int face, int light, TileDimensions dimensions) {
        if (face < 0 || face >= 45) throw new IllegalArgumentException("Invalid tile artwork");
        drawWhiteFront(pose, vertices, light);
        engraving(pose, vertices, face, light, dimensions, DEPTH / 2, false);
    }

    /**
     * Draws the printed face on the rear of the white plate, mirrored as it shows from behind through a standing
     * glass tile.
     */
    public static void drawRearFace(PoseStack pose, VertexConsumer vertices, int tile, int light,
                                    TileDimensions dimensions) {
        if (tile < 0) return;
        engraving(pose, vertices, face(tile), light, dimensions, CORE_FRONT - .0004f, true);
    }

    /** Draws only the face of a tile, a white plate and its engraving, in the pose's z = 0 plane without a body. */
    public static void drawProjectedFace(PoseStack pose, VertexConsumer vertices, int tile, int light,
                                         TileDimensions dimensions) {
        cap(pose, vertices, CAP_OUTLINE, 0, false, false, false, 0xffffffff, light);
        engraving(pose, vertices, face(tile), light, dimensions, .0004f, false);
    }

    private static void engraving(PoseStack pose, VertexConsumer vertices, int face, int light, TileDimensions dimensions,
                                  float z, boolean rear) {
        float[] region = artworkRegion(face, ART_HEIGHT / ART_WIDTH * dimensions.ratio() / TileDimensions.CANONICAL.ratio());
        float u0 = (region[0] + 0.5f) / ATLAS_WIDTH, v0 = (region[1] + 0.5f) / ATLAS_HEIGHT;
        float u1 = (region[0] + region[2] - 0.5f) / ATLAS_WIDTH, v1 = (region[1] + region[3] - 0.5f) / ATLAS_HEIGHT;
        // A rear quad faces backwards but keeps the front's image, so the engraving reads mirrored from behind.
        if (rear) texturedFace(pose, vertices, u1, v0, u0, v1, ART_WIDTH, ART_HEIGHT, z, light, true, 0xffffffff);
        else texturedFace(pose, vertices, u0, v0, u1, v1, ART_WIDTH, ART_HEIGHT, z, light, false, 0xffffffff);
    }

    /**
     * The left, top, width and height in atlas pixels of a face's cell cropped around its centered engraving to
     * {@code aspect} (height over width). Mapping this region onto a face of the same aspect keeps the engraving in its
     * drawn proportions, whatever the tile size.
     */
    static float[] artworkRegion(int face, float aspect) {
        float width = aspect > 0 ? Math.min(TILE_WIDTH, TILE_HEIGHT / aspect) : TILE_WIDTH;
        float height = aspect > 0 ? width * aspect : TILE_HEIGHT;
        // Tiny GUI tiles can have an aspect narrower than the 240 x 320 engraving; keep the full engraving and its margins.
        if (width < 240 || height < 320) {
            width = TILE_WIDTH;
            height = TILE_HEIGHT;
        }
        return new float[]{face % 8 * TILE_WIDTH + (TILE_WIDTH - width) / 2, face / 8 * TILE_HEIGHT + (TILE_HEIGHT - height) / 2,
            width, height};
    }

    private static void drawWhiteFront(PoseStack pose, VertexConsumer vertices, int light) {
        // The opaque face plate has a rear surface visible through a glass body.
        cap(pose, vertices, OUTLINE, CORE_FRONT, true, false, false, 0xffffffff, light);
        band(pose, vertices, OUTLINE, CORE_FRONT, OUTLINE, .0343f, 0xffffffff, light, false, SWATCH_U, SWATCH_V);
        band(pose, vertices, OUTLINE, .0343f, CAP_OUTLINE, .0359f, 0xffffffff, light, false, SWATCH_U, SWATCH_V);
        cap(pose, vertices, CAP_OUTLINE, .0359f, false, false, false, 0xffffffff, light);
    }

    /** Blank fronts use the same material and untinted color as the back. */
    public static void drawBlankFront(PoseStack pose, VertexConsumer vertices, int light, TileMaterial material) {
        int color = bodyColor(material, null);
        band(pose, vertices, OUTLINE, CORE_FRONT, OUTLINE, .0343f, color, light, true, 0, 0);
        band(pose, vertices, OUTLINE, .0343f, CAP_OUTLINE, .0359f, color, light, true, 0, 0);
        cap(pose, vertices, CAP_OUTLINE, .0359f, false, true, false, color, light);
    }

    public static void drawBack(PoseStack pose, VertexConsumer vertices, boolean faceDown, int light,
                                TileMaterial material, DyeColor dye) {
        int color = backColor(material, dye);
        band(pose, vertices, CAP_OUTLINE, -DEPTH / 2, OUTLINE, -.0343f, color, light, true, 0, 0);
        band(pose, vertices, OUTLINE, -.0343f, OUTLINE, CORE_BACK, color, light, true, 0, 0);
        cap(pose, vertices, CAP_OUTLINE, -DEPTH / 2, true, true, faceDown, color, light);
    }

    public static void drawBackPattern(PoseStack pose, VertexConsumer vertices, boolean faceDown, int light) {
        cap(pose, vertices, CAP_OUTLINE, -DEPTH / 2 - .0001f, true, true, faceDown, 0xffffffff, light);
    }

    private static float[] outline(float w, float h, float r) {
        return new float[]{-w+r,-h, w-r,-h, w,-h+r, w,h-r, w-r,h, -w+r,h, -w,h-r, -w,-h+r};
    }

    /** Front/back bevel rims and the eight side edges; depth testing hides occluded edges. */
    public static void drawOutline(PoseStack pose, VertexConsumer vertices, int color) {
        pose.pushPose();
        // Lift the lines just clear of the shell without changing picking or tile contact.
        pose.scale(1.012f, 1.008f, 1.02f);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            for (float z : new float[]{-.0343f, .0343f})
                edge(pose, vertices, OUTLINE[2*i], OUTLINE[2*i+1], z,
                    OUTLINE[2*j], OUTLINE[2*j+1], z, color);
            edge(pose, vertices, OUTLINE[2*i], OUTLINE[2*i+1], -.0343f,
                OUTLINE[2*i], OUTLINE[2*i+1], .0343f, color);
            for (float z : new float[]{-DEPTH / 2, .0359f})
                edge(pose, vertices, CAP_OUTLINE[2*i], CAP_OUTLINE[2*i+1], z,
                    CAP_OUTLINE[2*j], CAP_OUTLINE[2*j+1], z, color);
        }
        pose.popPose();
    }

    private static void edge(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
                             float x1, float y1, float z1, int color) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        var normal = new org.joml.Vector3f(dx / length, dy / length, dz / length).mul(pose.last().normal()).normalize();
        out.vertex(pose.last().pose(), x0, y0, z0).color(color).normal(normal.x, normal.y, normal.z).endVertex();
        out.vertex(pose.last().pose(), x1, y1, z1).color(color).normal(normal.x, normal.y, normal.z).endVertex();
    }

    private static void band(PoseStack pose, VertexConsumer out, float[] a, float z0, float[] b, float z1,
                             int color, int light, boolean texture, float sampleU, float sampleV) {
        float perimeter = 0;
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            perimeter += (float) Math.hypot(a[2*j] - a[2*i], a[2*j+1] - a[2*i+1]);
        }
        float distance = 0;
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            float dx = a[2*j] - a[2*i], dy = a[2*j+1] - a[2*i+1];
            float nx = dy * (z1 - z0), ny = -dx * (z1 - z0);
            float nz = dx * (b[2*j+1] - a[2*i+1]) - dy * (b[2*j] - a[2*i]);
            float length = (float) Math.sqrt(nx*nx + ny*ny + nz*nz);
            nx /= length; ny /= length; nz /= length;
            float u0 = texture ? distance / perimeter : sampleU;
            distance += (float) Math.hypot(dx, dy);
            float u1 = texture ? distance / perimeter : sampleU;
            float v0 = texture ? 0 : sampleV, v1 = texture ? 1 : sampleV;
            vertex(pose, out, a[2*i], a[2*i+1], z0, u0, v0, color, nx, ny, nz, light);
            vertex(pose, out, a[2*j], a[2*j+1], z0, u1, v0, color, nx, ny, nz, light);
            vertex(pose, out, b[2*j], b[2*j+1], z1, u1, v1, color, nx, ny, nz, light);
            vertex(pose, out, b[2*i], b[2*i+1], z1, u0, v1, color, nx, ny, nz, light);
        }
    }

    private static void cap(PoseStack pose, VertexConsumer out, float[] ring, float z, boolean back,
                            boolean texture, boolean rotateTexture, int color, int light) {
        float w = WIDTH / 2 - .0015f, h = HEIGHT / 2 - .0015f;
        for (int[] corners : CAP_QUADS) for (int i = 0; i < 4; i++) {
            int corner = corners[back ? 3 - i : i];
            float x = ring[2*corner], y = ring[2*corner+1];
            float u = texture ? (w + (rotateTexture ? x : -x)) / (2*w) : SWATCH_U;
            float v = texture ? (h + (rotateTexture ? y : -y)) / (2*h) : SWATCH_V;
            vertex(pose, out, x, y, z, u, v, color, 0, 0, back ? -1 : 1, light);
        }
    }

    private static void texturedFace(PoseStack pose, VertexConsumer out, float u0, float v0, float u1, float v1,
            float w, float h, float z, int light, boolean reverse, int color) {
        float normal = reverse ? -1 : 1;
        float left = reverse ? w : -w, right = -left;
        vertex(pose, out, left, -h, z, u0, v1, color, 0, 0, normal, light);
        vertex(pose, out, right, -h, z, u1, v1, color, 0, 0, normal, light);
        vertex(pose, out, right, h, z, u1, v0, color, 0, 0, normal, light);
        vertex(pose, out, left, h, z, u0, v0, color, 0, 0, normal, light);
    }

    public static void box(PoseStack pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
        box(pose, out, x0, y0, z0, x1, y1, z1, color, light, SWATCH_U, SWATCH_V);
    }

    private static void box(PoseStack pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1,
            int color, int light, float u, float v) {
        quad(pose, out, color, light, u, v, 0, 0, 1, x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1);
        quad(pose, out, color, light, u, v, 0, 0,-1, x1,y0,z0, x0,y0,z0, x0,y1,z0, x1,y1,z0);
        quad(pose, out, color, light, u, v, 0, 1, 0, x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0);
        quad(pose, out, color, light, u, v, 0,-1, 0, x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1);
        quad(pose, out, color, light, u, v, 1, 0, 0, x1,y0,z1, x1,y0,z0, x1,y1,z0, x1,y1,z1);
        quad(pose, out, color, light, u, v,-1, 0, 0, x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0);
    }

    private static void quad(PoseStack pose, VertexConsumer out, int color, int light, float u, float v,
            float nx, float ny, float nz, float... points) {
        for (int i = 0; i < 12; i += 3)
            vertex(pose, out, points[i], points[i+1], points[i+2], u, v, color, nx, ny, nz, light);
    }

    private static void vertex(PoseStack pose, VertexConsumer out, float x, float y, float z, float u, float v,
            int color, float nx, float ny, float nz, int light) {
        var normal = new org.joml.Vector3f(nx, ny, nz).mul(pose.last().normal()).normalize();
        out.vertex(pose.last().pose(), x, y, z).color(color).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
            .uv2(light).normal(normal.x, normal.y, normal.z).endVertex();
    }
}
