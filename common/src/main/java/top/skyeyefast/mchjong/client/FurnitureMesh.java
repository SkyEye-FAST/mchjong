package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Original furniture materials and compact meshes shared by world and item rendering. */
public final class FurnitureMesh {
    public static final float STICK_HALF_LENGTH = .35f;
    public static final float STICK_HALF_WIDTH = .03f;
    public static final float STICK_HEIGHT = .025f;
    public static ResourceLocation stickTexture(int points) {
        if (points != 0 && points != 100 && points != 1000 && points != 5000 && points != 10000 && points != -10000)
            throw new IllegalArgumentException("Unknown point-stick denomination: " + points);
        return top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "textures/point_stick/" + points + ".png");
    }
    public static final ResourceLocation CLOTH_PATTERN = top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "textures/furniture/cloth_pattern.png");
    private static final int WHITE = 0xffffffff;
    private static final int SHADE = 0xffb7aca0;
    private FurnitureMesh() {}

    public static void table(PoseStack pose, MultiBufferSource buffers, int light,
                             FurnitureWood wood, DyeColor cloth, boolean automatic, boolean drawers) {
        var wooden = buffers.getBuffer(texture("wood_" + wood.getSerializedName()));
        float felt = (float) TableGeometry.FELT_HALF_WIDTH;
        float outer = (float) TableGeometry.OUTER_HALF_WIDTH;
        float leg = felt - .1625f;
        FurnitureShape.box(pose, wooden, -felt - .0625f, .78125f, -felt - .0625f,
            felt + .0625f, .890625f, felt + .0625f, SHADE, light);
        // Both a bare playing surface and an installed mat finish at TableGeometry.FELT_Y.
        FurnitureShape.box(pose, wooden, -felt, .875f, -felt, felt,
            cloth == null ? .9375f : .925f, felt, WHITE, light, cloth == null, true);
        FurnitureShape.frame(pose, wooden, felt, outer, .859375f, 1, .015625f, WHITE, light);
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            FurnitureShape.box(pose, wooden, -felt + .03125f, .640625f, felt - .09375f,
                felt - .03125f, .84375f, felt + .03125f, WHITE, light);
            FurnitureShape.box(pose, wooden, -felt + .03125f, .625f, felt - .109375f,
                felt - .03125f, .671875f, felt + .046875f, SHADE, light);
            if (drawers) {
                var drawer = TableGeometry.STICK_DRAWER;
                var edge = buffers.getBuffer(texture("edge"));
                FurnitureShape.box(pose, edge, (float) drawer.minX, (float) drawer.minY, (float) drawer.minZ,
                    (float) drawer.maxX, (float) drawer.maxY, (float) drawer.maxZ - .006f, WHITE, light);
                wooden = buffers.getBuffer(texture("wood_" + wood.getSerializedName()));
                FurnitureShape.box(pose, wooden, (float) drawer.minX + .012f, (float) drawer.minY + .012f, (float) drawer.minZ,
                    (float) drawer.maxX - .012f, (float) drawer.maxY - .012f, (float) drawer.maxZ - .003f, WHITE, light);
                var handle = buffers.getBuffer(texture("brass"));
                FurnitureShape.box(pose, handle, -.105f, .715f, (float) drawer.maxZ - .003f,
                    .105f, .76f, (float) drawer.maxZ, WHITE, light);
                wooden = buffers.getBuffer(texture("wood_" + wood.getSerializedName()));
            }
            if (!automatic) FurnitureShape.box(pose, wooden, -leg, .171875f, leg - .040625f,
                leg, .234375f, leg + .0375f, SHADE, light);
            pose.popPose();
        }
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
            if (!automatic) {
                FurnitureShape.tapered(pose, wooden, x * leg - .109375f, 0, z * leg - .109375f,
                    x * leg + .109375f, .796875f, z * leg + .109375f, .03125f, WHITE, light);
                FurnitureShape.box(pose, wooden, x * leg - .1171875f, .5625f, z * leg - .1171875f,
                    x * leg + .1171875f, .609375f, z * leg + .1171875f, SHADE, light);
            }
        }
        if (automatic) automaticBase(pose, buffers, light);
        var brass = buffers.getBuffer(texture("brass"));
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            if (automatic && !drawers) FurnitureShape.bevel(pose, brass, -.11f, .707f, felt + .0315f, .11f, .758f, felt + .0475f, .004f, WHITE, light);
            FurnitureShape.box(pose, brass, felt + .03125f, 1, felt + .03125f, felt + .09375f, 1.002f, felt + .09375f, WHITE, light);
            pose.popPose();
        }
        if (cloth != null) tableCloth(pose, buffers, light, cloth);
    }

    private static void automaticBase(PoseStack pose, MultiBufferSource buffers, int light) {
        var metal = buffers.getBuffer(texture("steel"));
        FurnitureShape.bevel(pose, metal, -.75f, .025f, -.75f, .75f, .14f, .75f, .05f, WHITE, light);
        FurnitureShape.tapered(pose, metal, -.34375f, .125f, -.34375f, .34375f, .6875f, .34375f, .03125f, WHITE, light);
        FurnitureShape.bevel(pose, metal, -.453125f, .640625f, -.453125f, .453125f, .8125f, .453125f, .03125f, WHITE, light);
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            pose.pushPose();
            pose.translate(0, .49f, .31f);
            pose.mulPose(Axis.XP.rotationDegrees(63.435f));
            FurnitureShape.tapered(pose, metal, -.036f, 0, -.016f, .036f, .60f, .016f, -.012f, SHADE, light);
            pose.popPose();
            pose.popPose();
        }
        var brass = buffers.getBuffer(texture("brass"));
        FurnitureShape.box(pose, brass, -.35f, .4375f, -.35f, .35f, .4765625f, .35f, WHITE, light);
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            FurnitureShape.tapered(pose, brass, -.11f, .735f, .78f, .11f, .78125f, .92f, .015f, WHITE, light);
            pose.popPose();
        }
        var edge = buffers.getBuffer(texture("edge"));
        FurnitureShape.box(pose, edge, -.703125f, 0, -.703125f, .703125f, .03125f, .703125f, WHITE, light);
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            for (int vent = 0; vent < 3; vent++) {
                float x = (vent - 1) * .125f;
                FurnitureShape.box(pose, edge, x - .03125f, .53125f, .339f, x + .03125f, .59375f, .346f, WHITE, light);
            }
            pose.popPose();
        }
    }

    private static void tableCloth(PoseStack pose, MultiBufferSource buffers, int light, DyeColor color) {
        var felt = buffers.getBuffer(texture("felt"));
        float half = (float) TableGeometry.FELT_HALF_WIDTH;
        FurnitureShape.box(pose, felt, -half, .925f, -half, half, .9375f, half, tint(color, 1), light, false, false);
        // One opaque plane: weave, edge line and pack artwork cannot fight for depth.
        FurnitureShape.clothTop(pose, buffers.getBuffer(TileRenderTypes.cloth(color, false)), half, half, .9375f, 0, light);
    }

    public static void stool(PoseStack pose, MultiBufferSource buffers, int light, FurnitureWood wood, DyeColor color) {
        var wooden = buffers.getBuffer(texture("wood_" + wood.getSerializedName()));
        FurnitureShape.bevel(pose, wooden, -.390625f, .40625f, -.390625f, .390625f, .515625f, .390625f, .0234375f, WHITE, light);
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
            FurnitureShape.tapered(pose, wooden, x * .265625f - .078125f, 0, z * .265625f - .078125f,
                x * .265625f + .078125f, .4375f, z * .265625f + .078125f, .0234375f, WHITE, light);
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 90));
            FurnitureShape.box(pose, wooden, -.265625f, .14f, .24f, .265625f, .1875f, .29f, SHADE, light);
            FurnitureShape.box(pose, wooden, -.28f, .34375f, .265625f, .28f, .421875f, .328125f, SHADE, light);
            pose.popPose();
        }
        var felt = buffers.getBuffer(texture("felt"));
        float top = (float) TableGeometry.STOOL_HEIGHT;
        FurnitureShape.bevel(pose, felt, -.375f, .5f, -.375f, .375f, .54375f, .375f, .0125f, tint(color, .68f), light);
        FurnitureShape.bevel(pose, felt, -.359375f, .52f, -.359375f, .359375f, top - .001f, .359375f, .04f, tint(color, 1), light);
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
            FurnitureShape.box(pose, felt, x * .15625f - .03125f, top - .002f, z * .15625f - .03125f,
                x * .15625f + .03125f, top, z * .15625f + .03125f, tint(color, .8f), light);
    }

    public static void box(PoseStack pose, MultiBufferSource buffers, int light) {
        var out = buffers.getBuffer(texture("mahjong_box"));
        // A vanilla cube net would be 84 pixels wide; separate faces fit this 64-pixel atlas.
        // Hidden horizontal faces share the plain underside region.
        FurnitureShape.uvBox(pose, out, -12, 0, -9, 24, 1, 18, 64, light,
            24,0, 24,0, 24,38, 0,38, 0,39, 18,39);
        FurnitureShape.uvBox(pose, out, -11, 1, -8, 22, 7, 16, 64, light,
            24,0, 24,0, 22,18, 0,18, 0,25, 16,25);
        FurnitureShape.uvBox(pose, out, -12, 8, -9, 24, 3, 18, 64, light,
            24,0, 0,0, 24,32, 0,32, 0,35, 18,35);
        FurnitureShape.uvBox(pose, out, -1, 5, 8, 2, 4, 2, 64, light,
            52,0, 50,0, 50,2, 54,2, 48,2, 52,2);
        // The lid inlay is a real Kansai Green Dragon tile front, sharper than the 32-texel case around it.
        pose.pushPose();
        pose.translate(0, 11 / 32f - .055f, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(1.75f, 1.75f, 1.75f);
        TileMesh.drawArtwork(pose, buffers.getBuffer(TileRenderTypes.faces(TileFacePreset.KANSAI)), 32, light);
        pose.popPose();
    }

    public static void foldedCloth(PoseStack pose, MultiBufferSource buffers, int light, DyeColor color) {
        var felt = buffers.getBuffer(texture("felt"));
        FurnitureShape.bevel(pose, felt, -.3125f, .1875f, -.28125f, .3125f, .24375f, .28125f, .015625f, tint(color, .78f), light);
        FurnitureShape.bevel(pose, felt, -.3f, .235f, -.28125f, .3f, .3f, .28125f, .015625f, tint(color, 1), light, false);
        FurnitureShape.clothTop(pose, buffers.getBuffer(TileRenderTypes.cloth(color, true)),
            .284375f, .265625f, .3f, .0078125f, light);
    }

    private static int tint(DyeColor dye, float brightness) {
        int rgb = TileMesh.dyeColor(dye);
        return 0xff000000 | (int) ((rgb >> 16 & 255) * brightness) << 16
            | (int) ((rgb >> 8 & 255) * brightness) << 8 | (int) ((rgb & 255) * brightness);
    }

    public static void stick(PoseStack pose, MultiBufferSource buffers, int light, int points) {
        stick(pose, buffers.getBuffer(TileRenderTypes.sticks(points)), light);
    }

    public static void card(PoseStack pose, MultiBufferSource buffers, int light, int points) {
        var texture = top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "textures/scoring_card/" + points + ".png");
        var out = buffers.getBuffer(RenderType.entityCutout(texture));
        float x = .32f, z = .20f, y = .006f;
        for (int face : new int[]{-1, 1}) {
            float h = face > 0 ? y : 0;
            float[] corners = face > 0 ? new float[]{-x,z, x,z, x,-z, -x,-z} : new float[]{-x,-z, x,-z, x,z, -x,z};
            for (int i = 0; i < 4; i++) out.vertex(pose.last().pose(), corners[i * 2], h, corners[i * 2 + 1])
                .color(WHITE).uv((corners[i * 2] + x) / (2 * x), (corners[i * 2 + 1] + z) / (2 * z))
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(), 0, face, 0).endVertex();
        }
        TileMesh.box(pose, buffers.getBuffer(TileRenderTypes.BACKS), -x, .0005f, -z, x, y - .0005f, z, 0xffeee9da, light);
    }

    /** A custom riichi texture occupies one 384 by 32 strip on the same bounded bar mesh. */
    public static void customStick(PoseStack pose, MultiBufferSource buffers, int light, ResourceLocation texture) {
        stick(pose, buffers.getBuffer(RenderType.entityCutout(texture)), light);
    }

    private static void stick(PoseStack pose, VertexConsumer out, int light) {
        float x = STICK_HALF_LENGTH, z = STICK_HALF_WIDTH, y = STICK_HEIGHT;
        stickFace(pose, out, light, 0, 1, 0, -x,y,z, x,y,z, x,y,-z, -x,y,-z);
        stickFace(pose, out, light, 0,-1, 0, -x,0,-z, x,0,-z, x,0,z, -x,0,z);
        stickFace(pose, out, light, 0, 0, 1, -x,0,z, x,0,z, x,y,z, -x,y,z);
        stickFace(pose, out, light, 0, 0,-1, x,0,-z, -x,0,-z, -x,y,-z, x,y,-z);
        stickFace(pose, out, light, 1, 0, 0, x,0,z, x,0,-z, x,y,-z, x,y,z);
        stickFace(pose, out, light,-1, 0, 0, -x,0,-z, -x,0,z, -x,y,z, -x,y,-z);
    }

    private static void stickFace(PoseStack pose, VertexConsumer out, int light,
                                  float nx, float ny, float nz, float... corners) {
        float u0 = .5f / 384, u1 = 1 - u0;
        float v0 = .5f / 32, v1 = 1 - v0;
        for (int i = 0; i < 4; i++) {
            float x = corners[3 * i], y = corners[3 * i + 1], z = corners[3 * i + 2];
            // Both broad faces are printed; side faces sample the unmarked end of the same strip.
            float u = ny == 0 ? u0 : u0 + (x + STICK_HALF_LENGTH) / (2 * STICK_HALF_LENGTH) * (u1 - u0);
            float v = ny == 0 ? (v0 + v1) / 2 : v0 + (z + STICK_HALF_WIDTH) / (2 * STICK_HALF_WIDTH) * (v1 - v0);
            out.vertex(pose.last().pose(), x, y, z).color(WHITE).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(), nx, ny, nz).endVertex();
        }
    }

    public static RenderType texture(String texture) {
        return RenderType.entityCutout(top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "textures/furniture/" + texture + ".png"));
    }
}
