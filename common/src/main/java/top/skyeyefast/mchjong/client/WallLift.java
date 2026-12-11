package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.function.Function;
import net.minecraft.client.renderer.rendertype.RenderType;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Shared automatic-table wall rise timing and cloth lift-opening geometry. */
final class WallLift {
    static final double DEPTH = .32;
    static final long DURATION = 360;
    static final long FLIGHT_DURATION = 300;
    private static final long STAGGER_STEP = 8;
    private static final int STAGGER_SLOTS = 18;
    private static final long STANDARD_FIRST_FLIGHT = 480;
    private static final long STANDARD_PACKET_STEP = 110;
    private static final long QUICK_PACKET_STEP = 30;
    private static final long TILE_STEP = 12;
    private static final double INFLATE = .01;
    private static final double SEAM = .008;
    private static final float LIFT_Y = (float) (TableGeometry.FELT_Y + .002);
    private static final int SEAM_COLOR = 0xffffffff;
    private static final int SHAFT_COLOR = 0xff383838;

    private WallLift() {}

    record DealSchedule(long durationMillis, long firstFlightMillis, long packetStepMillis) {}

    static DealSchedule dealSchedule(int dealTicks) {
        long duration = Math.max(0L, dealTicks * 50L);
        if (duration <= 0) return new DealSchedule(0, 0, 0);
        if (duration <= TableSession.QUICK_DEAL_TICKS * 50L)
            return new DealSchedule(duration, DURATION, QUICK_PACKET_STEP);
        return new DealSchedule(duration, STANDARD_FIRST_FLIGHT, STANDARD_PACKET_STEP);
    }

    static long dealFlightStart(DealSchedule schedule, long started, int packets, int players, int offset, int index) {
        int count = packets * 4, last = (packets + 1) * players;
        int packet = index < count ? index / 4 * players + offset : index == count ? packets * players + offset : last;
        // Sixteen-tile hands need more packets; tighter spacing keeps the last flight inside the deal.
        long step = Math.min(schedule.packetStepMillis(),
            Math.max(0, schedule.durationMillis() - schedule.firstFlightMillis() - FLIGHT_DURATION) / last);
        return started + schedule.firstFlightMillis() + packet * step + (index < count ? index % 4 * TILE_STEP : 0);
    }

    static long delay(int index) {
        return index % STAGGER_SLOTS * STAGGER_STEP;
    }

    static long finish(long started) {
        return started + (STAGGER_SLOTS - 1) * STAGGER_STEP + DURATION;
    }

    static double offset(long started, long now) {
        return -DEPTH * (1 - ImmersiveMotion.smooth((now - started) / (double) DURATION));
    }

    static void renderRiichi(RiichiView view, boolean openShaft, PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        int size = view.wall().size();
        if (size <= 0) return;
        int players = view.rules().players();
        int stacksPerSide = size / (view.rules().sanma() ? 6 : 8);
        double length = stacksPerSide * RiichiTableScene.WALL_STEP;
        double depth = RiichiTableScene.DIMENSIONS.height();
        var out = buffers.apply(FurnitureMesh.texture("edge"));
        for (int seat = 0; seat < players; seat++) {
            opening(pose, out, light, seat, 0, RiichiTableScene.WALL_Z, 0, length, depth, openShaft);
        }
    }

    static void renderChinese(ChineseTableModel model, boolean openShaft, PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        var slots = model.wall().slots();
        if (slots.isEmpty()) return;
        int players = model.board().players();
        int[] stacks = new int[players];
        for (var slot : slots) {
            int seat = slot.seat();
            if (seat >= 0 && seat < players) stacks[seat] = slot.stacks();
        }
        renderTilted(players, stacks, model.dimensions(), openShaft, pose, buffers, light);
    }

    static void renderTilted(int players, int[] stacks, TileDimensions dimensions, boolean openShaft,
                             PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        double width = dimensions.width(), height = dimensions.height();
        var out = buffers.apply(FurnitureMesh.texture("edge"));
        for (int seat = 0; seat < players; seat++) {
            if (stacks[seat] <= 0) continue;
            var rail = TiltedWallLayout.compact(stacks[seat], width, height);
            opening(pose, out, light, seat, rail.centerX(), rail.centerZ(), rail.yaw(),
                rail.stacks() * rail.pitch(), height, openShaft);
        }
    }

    private static void opening(PoseStack pose, VertexConsumer out, int light, int seat,
            double centerX, double centerZ, float localYaw, double length, double depth, boolean openShaft) {
        var center = TableGeometry.orient(centerX, LIFT_Y, centerZ, seat);
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        pose.rotateDegrees(Axis.YP, seat * 90 + localYaw);
        float outerX = (float) (length / 2 + INFLATE);
        float outerZ = (float) (depth / 2 + INFLATE);
        float innerX = outerX - (float) SEAM;
        float innerZ = outerZ - (float) SEAM;
        FurnitureShape.topQuad(pose, out, -outerX, -outerZ, outerX, -innerZ, 0, SEAM_COLOR, light);
        FurnitureShape.topQuad(pose, out, -outerX, innerZ, outerX, outerZ, 0, SEAM_COLOR, light);
        FurnitureShape.topQuad(pose, out, -outerX, -innerZ, -innerX, innerZ, 0, SEAM_COLOR, light);
        FurnitureShape.topQuad(pose, out, innerX, -innerZ, outerX, innerZ, 0, SEAM_COLOR, light);
        if (openShaft) {
            FurnitureShape.topQuad(pose, out, -innerX, -innerZ, innerX, innerZ, 0, SHAFT_COLOR, light);
        }
        pose.popPose();
    }
}
