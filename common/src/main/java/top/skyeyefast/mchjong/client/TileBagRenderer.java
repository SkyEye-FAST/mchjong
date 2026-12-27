package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import top.skyeyefast.mchjong.world.TableGeometry;

/** The cloth bag that holds the undrawn tiles in the center of an ordinary table. */
final class TileBagRenderer {
    private static final int CLOTH = 0xff7d5890;
    private static final int PLEAT = 0xff6a4a7b;
    private static final int LINING = 0xff241a2b;
    private static final int LINING_PLEAT = 0xff1d1523;
    private static final int CORD = 0xffd8b365;
    private static final float NECK = .07f;
    private static final float SHOULDER = .108f;
    private TileBagRenderer() {}

    static void render(double height, PoseStack pose, MultiBufferSource buffers, int light) {
        var out = buffers.getBuffer(FurnitureMesh.texture("felt"));
        float h = (float) height, neck = .8f * h, shoulder = .55f * h, belly = (float) RiichiTableScene.BAG_HALF;
        pose.pushPose();
        pose.translate(0, TableGeometry.FELT_Y, 0);
        FurnitureShape.turned(pose, out, CLOTH, PLEAT, light,
            belly - .02f, .001f, belly, .25f * h, SHOULDER, shoulder, NECK, neck, .088f, h, .078f, h);
        FurnitureShape.turned(pose, out, LINING, LINING_PLEAT, light, .078f, h, .056f, .86f * h, 0, .86f * h);
        FurnitureShape.turned(pose, out, CORD, CORD, light,
            NECK, neck - .008f, NECK + .008f, neck - .005f, NECK + .008f, neck + .005f, NECK, neck + .008f);
        // Both ends of the drawstring lie on the shoulder of the bag.
        pose.mulPose(Axis.YP.rotationDegrees(45));
        pose.translate(0, neck, NECK);
        pose.mulPose(Axis.XP.rotation(-(float) Math.atan2(SHOULDER - NECK, neck - shoulder)));
        for (int end = -1; end <= 1; end += 2) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(end * 14));
            FurnitureShape.box(pose, out, -.0035f, -.045f, 0, .0035f, 0, .009f, CORD, light);
            FurnitureShape.box(pose, out, -.006f, -.055f, -.001f, .006f, -.043f, .011f, CORD, light);
            pose.popPose();
        }
        pose.popPose();
    }
}
