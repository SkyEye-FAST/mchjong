package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/** Small textured furniture primitives, independent of texture selection and item components. */
public final class FurnitureShape {
    private FurnitureShape() {}

    /** Cuboid on a 32-texel/block grid, with pixel UV origins in down/up/north/south/west/east order. */
    static void uvBox(PoseStack pose, VertexConsumer out, int x, int y, int z,
            int width, int height, int depth, int textureSize, int light, int... uv) {
        float x0 = x / 32f, y0 = y / 32f, z0 = z / 32f;
        float x1 = (x + width) / 32f, y1 = (y + height) / 32f, z1 = (z + depth) / 32f;
        uvQuad(pose, out, light, textureSize, uv[0], uv[1], width, depth,
            x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1);
        uvQuad(pose, out, light, textureSize, uv[2], uv[3], width, depth,
            x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0);
        uvQuad(pose, out, light, textureSize, uv[4], uv[5], width, height,
            x1,y0,z0, x0,y0,z0, x0,y1,z0, x1,y1,z0);
        uvQuad(pose, out, light, textureSize, uv[6], uv[7], width, height,
            x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1);
        uvQuad(pose, out, light, textureSize, uv[8], uv[9], depth, height,
            x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0);
        uvQuad(pose, out, light, textureSize, uv[10], uv[11], depth, height,
            x1,y0,z1, x1,y0,z0, x1,y1,z0, x1,y1,z1);
    }

    private static void uvQuad(PoseStack pose, VertexConsumer out, int light, int size,
            int u, int v, int width, int height, float... p) {
        var normal = new Vector3f(p[3]-p[0], p[4]-p[1], p[5]-p[2])
            .cross(new Vector3f(p[9]-p[0], p[10]-p[1], p[11]-p[2])).normalize();
        for (int i = 0; i < 4; i++) {
            out.vertex(pose.last().pose(), p[3*i], p[3*i+1], p[3*i+2]).color(-1)
                .uv((u + (i == 1 || i == 2 ? width : 0)) / (float) size,
                    (v + (i < 2 ? height : 0)) / (float) size)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.last().normal(), normal.x, normal.y, normal.z).endVertex();
        }
    }

    public static void box(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, int color, int light) {
        box(pose, out, x0, y0, z0, x1, y1, z1, color, light, true, true);
    }

    static void box(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, int color, int light, boolean top, boolean bottom) {
        sides(pose, out, x0, y0, z0, x1, y1, z1, 0, color, light, top, bottom);
    }

    /** Inset the bottom footprint to make a solid tapered leg, not a stack of floating cubes. */
    public static void tapered(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, float inset, int color, int light) {
        sides(pose, out, x0, y0, z0, x1, y1, z1, inset, color, light, true, true);
    }

    private static void sides(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, float inset, int color, int light, boolean top, boolean bottom) {
        float a = x0 + inset, b = x1 - inset, c = z0 + inset, d = z1 - inset;
        quad(pose, out, color, light, Plane.XY, a,y0,d, b,y0,d, x1,y1,z1, x0,y1,z1);
        quad(pose, out, color, light, Plane.XY, b,y0,c, a,y0,c, x0,y1,z0, x1,y1,z0);
        if (top) quad(pose, out, color, light, Plane.XZ, x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0);
        if (bottom) quad(pose, out, color, light, Plane.XZ, a,y0,c, b,y0,c, b,y0,d, a,y0,d);
        quad(pose, out, color, light, Plane.ZY, b,y0,d, b,y0,c, x1,y1,z0, x1,y1,z1);
        quad(pose, out, color, light, Plane.ZY, a,y0,c, a,y0,d, x0,y1,z1, x0,y1,z0);
    }

    /** Clipped corners and a sloped top edge catch the light without rounded high-poly meshes. */
    public static void bevel(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, float radius, int color, int light) {
        bevel(pose, out, x0, y0, z0, x1, y1, z1, radius, color, light, true);
    }

    static void bevel(PoseStack pose, VertexConsumer out, float x0, float y0, float z0,
            float x1, float y1, float z1, float radius, int color, int light, boolean topCap) {
        float r = Math.min(radius, Math.min((y1 - y0) / 2, Math.min(x1 - x0, z1 - z0) / 4));
        float[] base = ring(x0, z0, x1, z1, r);
        float[] top = ring(x0 + r, z0 + r, x1 - r, z1 - r, r / 2);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            quad(pose, out, color, light, wallPlane(i),
                base[2*i],y0,base[2*i+1], base[2*i],y1-r,base[2*i+1],
                base[2*j],y1-r,base[2*j+1], base[2*j],y0,base[2*j+1]);
            quad(pose, out, color, light, Plane.XZ,
                base[2*i],y1-r,base[2*i+1], top[2*i],y1,top[2*i+1],
                top[2*j],y1,top[2*j+1], base[2*j],y1-r,base[2*j+1]);
        }
        cap(pose, out, base, y0, false, color, light);
        if (topCap) cap(pose, out, top, y1, true, color, light);
    }

    /**
     * An octagonal surface along a profile of radius and height pairs. The profile runs up the outside, and can continue
     * inwards and down for an open top. Neighboring sides alternate between two colors like the pleats of a cloth.
     */
    static void turned(PoseStack pose, VertexConsumer out, int color, int pleat, int light, float... profile) {
        for (int step = 0; step + 3 < profile.length; step += 2) {
            float[] lower = octagon(profile[step]), upper = octagon(profile[step + 2]);
            float y0 = profile[step + 1], y1 = profile[step + 3];
            for (int i = 0; i < 8; i++) {
                int j = (i + 1) % 8;
                quad(pose, out, i % 2 == 0 ? color : pleat, light, y0 == y1 ? Plane.XZ : wallPlane(i),
                    lower[2*i],y0,lower[2*i+1], upper[2*i],y1,upper[2*i+1],
                    upper[2*j],y1,upper[2*j+1], lower[2*j],y0,lower[2*j+1]);
            }
        }
    }

    private static float[] octagon(float radius) { return ring(-radius, -radius, radius, radius, .5857864f * radius); }

    static void topQuad(PoseStack pose, VertexConsumer out, float x0, float z0,
            float x1, float z1, float y, int color, int light) {
        quad(pose, out, color, light, Plane.XZ, x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0);
    }

    /** A continuous mitered rim. Adjacent sides share edges instead of overlapping at the corners. */
    public static void frame(PoseStack pose, VertexConsumer out, float inner, float outer,
                              float y0, float y1, float bevel, int color, int light) {
        float[] outside = ring(-outer, -outer, outer, outer, bevel);
        float[] topOutside = ring(-outer + bevel, -outer + bevel, outer - bevel, outer - bevel, bevel / 2);
        float[] inside = ring(-inner, -inner, inner, inner, bevel / 2);
        float[] topInside = ring(-inner - bevel, -inner - bevel, inner + bevel, inner + bevel, bevel / 2);
        float shoulder = y1 - bevel;
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            quad(pose, out, color, light, wallPlane(i),
                outside[2*i],y0,outside[2*i+1], outside[2*i],shoulder,outside[2*i+1],
                outside[2*j],shoulder,outside[2*j+1], outside[2*j],y0,outside[2*j+1]);
            quad(pose, out, color, light, Plane.XZ,
                outside[2*i],shoulder,outside[2*i+1], topOutside[2*i],y1,topOutside[2*i+1],
                topOutside[2*j],y1,topOutside[2*j+1], outside[2*j],shoulder,outside[2*j+1]);
            quad(pose, out, color, light, Plane.XZ,
                topOutside[2*i],y1,topOutside[2*i+1], topInside[2*i],y1,topInside[2*i+1],
                topInside[2*j],y1,topInside[2*j+1], topOutside[2*j],y1,topOutside[2*j+1]);
            quad(pose, out, color, light, Plane.XZ,
                topInside[2*i],y1,topInside[2*i+1], inside[2*i],shoulder,inside[2*i+1],
                inside[2*j],shoulder,inside[2*j+1], topInside[2*j],y1,topInside[2*j+1]);
            quad(pose, out, color, light, wallPlane(i),
                inside[2*i],shoulder,inside[2*i+1], inside[2*i],y0,inside[2*i+1],
                inside[2*j],y0,inside[2*j+1], inside[2*j],shoulder,inside[2*j+1]);
            quad(pose, out, color, light, Plane.XZ,
                outside[2*i],y0,outside[2*i+1], outside[2*j],y0,outside[2*j+1],
                inside[2*j],y0,inside[2*j+1], inside[2*i],y0,inside[2*i+1]);
        }
    }

    private static float[] ring(float x0, float z0, float x1, float z1, float r) {
        return new float[]{x0+r,z0, x1-r,z0, x1,z0+r, x1,z1-r,
            x1-r,z1, x0+r,z1, x0,z1-r, x0,z0+r};
    }

    private static void cap(PoseStack pose, VertexConsumer out, float[] ring, float y, boolean up, int color, int light) {
        for (int[] corners : new int[][]{{0,1,4,5}, {1,2,3,4}, {5,6,7,0}}) {
            float[] points = new float[12];
            for (int i = 0; i < 4; i++) {
                int corner = corners[up ? 3 - i : i];
                points[3*i] = ring[2*corner];
                points[3*i+1] = y;
                points[3*i+2] = ring[2*corner+1];
            }
            quad(pose, out, color, light, Plane.XZ, points);
        }
    }

    static void clothTop(PoseStack pose, VertexConsumer out, float x, float z, float y, float corner, int light) {
        float[] ring = ring(-x, -z, x, z, corner);
        int[][] caps = corner == 0 ? new int[][]{{0,1,4,5}} : new int[][]{{0,1,4,5}, {1,2,3,4}, {5,6,7,0}};
        for (int[] indices : caps) {
            for (int i = 3; i >= 0; i--) {
                float px = ring[2 * indices[i]], pz = ring[2 * indices[i] + 1];
                out.vertex(pose.last().pose(), px, y, pz).color(-1)
                    .uv((px / x + 1) / 2, (pz / z + 1) / 2)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(), 0, 1, 0).endVertex();
            }
        }
    }

    private enum Plane { XY, ZY, XZ, DIAGONAL_NE, DIAGONAL_SE }

    private static Plane wallPlane(int edge) {
        return switch (edge) {
            case 0, 4 -> Plane.XY;
            case 2, 6 -> Plane.ZY;
            case 1, 5 -> Plane.DIAGONAL_NE;
            default -> Plane.DIAGONAL_SE;
        };
    }

    private static void quad(PoseStack pose, VertexConsumer out, int color, int light, Plane plane, float... p) {
        var across = new Vector3f(p[3]-p[0], p[4]-p[1], p[5]-p[2]);
        var along = new Vector3f(p[9]-p[0], p[10]-p[1], p[11]-p[2]);
        var normal = new Vector3f(across).cross(along).normalize();
        // Face-local bases never change with aspect ratio or a nearly equal slope normal.
        // Bevel tops and split caps use X/Z; diagonal walls use their edge tangent.
        for (int i = 0; i < 4; i++) {
            float x = p[3*i], y = p[3*i+1], z = p[3*i+2];
            float u = switch (plane) {
                case XY, XZ -> x;
                case ZY -> z;
                case DIAGONAL_NE -> (x + z) * .70710678f;
                case DIAGONAL_SE -> (x - z) * .70710678f;
            };
            float v = plane == Plane.XZ ? z : y;
            out.vertex(pose.last().pose(), p[3*i], p[3*i+1], p[3*i+2]).color(color)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.last().normal(), normal.x, normal.y, normal.z).endVertex();
        }
    }
}
