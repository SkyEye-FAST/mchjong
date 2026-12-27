package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

final class RiichiWorldRenderer {
    private enum Layer { BACK, BODY, FACE, PATTERN, OUTLINE }
    private static final float HOLE_Y = (float) (TableGeometry.FELT_Y + .002);
    private static final int HOLE_RIM_COLOR = 0xffb8c0c4;
    private static final int HOLE_EDGE_COLOR = 0xff283236;
    private static final int HOLE_COLOR = 0xff101417;
    private RiichiWorldRenderer() {}

    static MahjongTableRenderer.WorldRender extract(MahjongTableBlockEntity table, RiichiView view) {
        long now = Util.getMillis();
        var animation = RiichiAnimation.of(table);
        animation.accept(view, RiichiAnimation.dealTicks(table), now);
        boolean animated = TableSettings.get().animations;
        var frames = animated ? animation.sample(now) : animation.settled();
        var equipment = table.equipment();
        var appearance = TileAppearance.of(equipment, view.rules());
        boolean hole = view.rules().holeWall();
        boolean bagTable = RiichiTableScene.bagTable(view);
        double bagHeight = animated ? animation.bagHeight(now) : RiichiTableScene.bagHeight(view);
        boolean wallLift = table.automatic() && view.handling() == null && !view.wall().isEmpty();
        boolean openShaft = animated && animation.lifting(now);
        return new State(table.getBlockPos(), view, table.hasElectronicScorer() && !hole, hole, bagTable, bagHeight,
            wallLift, openShaft, animation, animated, now, frames, appearance, equipment.preset());
    }

    private static void renderHole(PoseStack pose, DeferredBuffers buffers, int light) {
        var out = buffers.getBuffer(FurnitureMesh.texture("edge"));
        float inner = (float) RiichiTableScene.HOLE_HALF;
        float outer = inner + (float) RiichiTableScene.HOLE_RIM;
        float well = inner - .008f;
        FurnitureShape.topQuad(pose, out, -outer, -outer, outer, -inner, HOLE_Y, HOLE_RIM_COLOR, light);
        FurnitureShape.topQuad(pose, out, -outer, inner, outer, outer, HOLE_Y, HOLE_RIM_COLOR, light);
        FurnitureShape.topQuad(pose, out, -outer, -inner, -inner, inner, HOLE_Y, HOLE_RIM_COLOR, light);
        FurnitureShape.topQuad(pose, out, inner, -inner, outer, inner, HOLE_Y, HOLE_RIM_COLOR, light);
        FurnitureShape.topQuad(pose, out, -inner, -inner, inner, -well, HOLE_Y, HOLE_EDGE_COLOR, light);
        FurnitureShape.topQuad(pose, out, -inner, well, inner, inner, HOLE_Y, HOLE_EDGE_COLOR, light);
        FurnitureShape.topQuad(pose, out, -inner, -well, -well, well, HOLE_Y, HOLE_EDGE_COLOR, light);
        FurnitureShape.topQuad(pose, out, well, -well, inner, well, HOLE_Y, HOLE_EDGE_COLOR, light);
        FurnitureShape.topQuad(pose, out, -well, -well, well, well, HOLE_Y, HOLE_COLOR, light);
    }

    private record State(BlockPos pos, RiichiView view, boolean console, boolean hole, boolean bagTable, double bagHeight,
            boolean wallLift, boolean openShaft, RiichiAnimation animation, boolean animated, long now,
            List<RiichiAnimation.Frame> frames, TileAppearance appearance, TileFacePreset preset)
            implements MahjongTableRenderer.WorldRender {
        @Override public void submit(PoseStack pose, DeferredBuffers buffers, SubmitNodeCollector collector, int light) {
            var screen = RiichiTableScreen.active(Minecraft.getInstance().screen);
            if (bagTable) TileBagRenderer.render(bagHeight, pose, buffers, light);
            else if (hole) renderHole(pose, buffers, light);
            else if (wallLift) WallLift.renderRiichi(view, openShaft, pose, buffers, light);
            if (appearance.hasOpaque()) {
                tiles(pose, buffers, light, screen, Layer.BACK, false);
                tiles(pose, buffers, light, screen, Layer.BODY, false);
            }
            tiles(pose, buffers, light, screen, Layer.FACE, false);
            projectedFaces(pose, buffers, light);
            if (console) TableIndicator.render(view, pos, pose, buffers, light);
            RiichiDeposits.render(view, console, animation, animated, now, pose, buffers, collector, light);
            TableDice.renderWorld(view, console, pose, collector, light);
            if (appearance.hasGlass()) {
                tiles(pose, buffers, light, screen, Layer.BACK, true);
                tiles(pose, buffers, light, screen, Layer.BODY, true);
            }
            tiles(pose, buffers, light, screen, Layer.PATTERN, false);
            tiles(pose, buffers, light, screen, Layer.OUTLINE, false);
            buffers.submit(pose);
        }

        private void projectedFaces(PoseStack pose, DeferredBuffers buffers, int light) {
            var size = RiichiTableScene.DIMENSIONS;
            var vertices = buffers.getBuffer(TileRenderTypes.faces(preset));
            double standingY = TableGeometry.FELT_Y + size.height() / 2.0;
            for (RiichiAnimation.Frame frame : frames) {
                RiichiTableScene.Piece piece = frame.piece();
                if (piece.area() != RiichiTableScene.Area.HAND || piece.flat() || piece.back()
                    || piece.seat() == view.viewerSeat() || !appearance.glassThrough(piece.tile())) continue;
                var outward = TableGeometry.orient(0, 0, 1, piece.seat());
                // A tile still flying to the rail gets its projection when it lands.
                if (Math.abs(piece.position().dot(outward) - RiichiTableScene.HAND_Z) > 1e-4
                    || Math.abs(piece.position().y - standingY) > 1e-4) continue;
                var position = piece.position().subtract(outward.scale(size.depth() / 2.0 + .005 + size.height() / 2.0));
                pose.pushPose();
                pose.translate(position.x, TableGeometry.FELT_Y + .001, position.z);
                pose.mulPose(Axis.YP.rotationDegrees(piece.yaw()));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                size.apply(pose);
                TileMesh.drawProjectedFace(pose, vertices, piece.tile(), light, size);
                pose.popPose();
            }
        }

        private void tiles(PoseStack pose, DeferredBuffers buffers, int light, RiichiTableScreen screen, Layer layer, boolean glassPass) {
            var passStyle = glassPass ? appearance.glassStyle() : appearance.opaque();
            var vertices = layer == Layer.PATTERN ? null : buffers.getBuffer(switch (layer) {
                case BACK -> TileRenderTypes.back(passStyle.material(), passStyle.back());
                case BODY -> TileRenderTypes.body(passStyle.material());
                case FACE -> TileRenderTypes.faces(preset);
                case OUTLINE -> RenderTypes.lines();
                case PATTERN -> throw new AssertionError();
            });
            for (RiichiAnimation.Frame frame : frames) {
                RiichiTableScene.Piece piece = frame.piece();
                if (piece.area() == RiichiTableScene.Area.RIVER && !TableSettings.get().showRiver) continue;
                var style = appearance.of(piece.tile());
                if ((layer == Layer.BACK || layer == Layer.BODY) && style.glass() != glassPass) continue;
                boolean rearFace = !piece.flat() && !piece.back() && piece.area() == RiichiTableScene.Area.HAND
                    && appearance.glassThrough(piece.tile());
                if (layer == Layer.PATTERN && rearFace) continue;
                int highlight = layer == Layer.OUTLINE && screen != null ? screen.highlight(pos, piece) : 0;
                if (layer == Layer.OUTLINE && highlight == 0) continue;
                pose.pushPose();
                boolean selected = screen != null && screen.selected(pos, piece);
                var position = piece.position().add(screen == null ? Vec3.ZERO : screen.handlingOffset(pos, piece));
                pose.translate(position.x, position.y + (selected ? 0.035 : 0), position.z);
                pose.mulPose(Axis.YP.rotationDegrees(piece.yaw()));
                pose.mulPose(Axis.XP.rotationDegrees(frame.pitch()));
                RiichiTableScene.DIMENSIONS.apply(pose);
                // A face-down tile turns the back image toward the table center, including during a flip.
                boolean faceDown = frame.pitch() > 0;
                switch (layer) {
                    case FACE -> {
                        TileMesh.drawFace(pose, vertices, piece.tile(), piece.back(), light, RiichiTableScene.DIMENSIONS);
                        if (rearFace) TileMesh.drawRearFace(pose, vertices, piece.tile(), light, RiichiTableScene.DIMENSIONS);
                    }
                    case BODY -> TileMesh.drawBody(pose, vertices, light, style.material(), style.back());
                    case BACK -> TileMesh.drawBack(pose, vertices, faceDown, light, style.material(), style.back());
                    case PATTERN -> TileMesh.drawBackPattern(pose, buffers.getBuffer(TileRenderTypes.backPattern(style.backPreset())), faceDown, light);
                    case OUTLINE -> TileMesh.drawOutline(pose, vertices, highlight);
                }
                pose.popPose();
            }
        }
    }
}
