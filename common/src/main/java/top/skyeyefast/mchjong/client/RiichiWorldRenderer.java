package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

final class RiichiWorldRenderer {
    private enum Layer { BACK, BODY, FACE, PATTERN, OUTLINE }
    private static final float HOLE_Y = (float) (TableGeometry.FELT_Y + .002);
    private static final int HOLE_RIM_COLOR = 0xffb8c0c4;
    private static final int HOLE_EDGE_COLOR = 0xff283236;
    private static final int HOLE_COLOR = 0xff101417;
    private RiichiWorldRenderer() {}

    static void render(MahjongTableBlockEntity table, RiichiView view, PoseStack pose, MultiBufferSource buffers, int light) {
        long now = Util.getMillis();
        RiichiAnimation animation = RiichiAnimation.of(table);
        animation.accept(view, RiichiAnimation.dealTicks(table), now);
        boolean animated = TableSettings.get().animations;
        var frames = animated ? animation.sample(now) : animation.settled();
        var appearance = TileAppearance.of(table.equipment(), view.rules());
        boolean hole = view.rules().holeWall();
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        if (RiichiTableScene.bagTable(view)) {
            TileBagRenderer.render(animated ? animation.bagHeight(now) : RiichiTableScene.bagHeight(view), pose, buffers, light);
        } else if (hole) {
            renderHole(pose, buffers, light);
        } else if (table.automatic() && view.handling() == null && !view.wall().isEmpty()) {
            WallLift.renderRiichi(view, animated && animation.lifting(now), pose, buffers, light);
        }
        // Opaque shells and furniture first; glass shells are sorted and blended with the glass body pass.
        if (appearance.hasOpaque()) {
            tiles(table, appearance, frames, pose, buffers, light, Layer.BACK, false);
            tiles(table, appearance, frames, pose, buffers, light, Layer.BODY, false);
        }
        tiles(table, appearance, frames, pose, buffers, light, Layer.FACE, false);
        projectedFaces(table, view, appearance, frames, pose, buffers, light);
        if (table.hasElectronicScorer() && !hole)
            TableIndicator.render(view, table.getBlockPos(), pose, buffers, light);
        RiichiDeposits.render(view, table.hasElectronicScorer() && !hole, animation, animated, now, pose, buffers, light);
        TableDice.renderWorld(view, table.hasElectronicScorer() && !hole, pose, buffers, light);
        if (appearance.hasGlass()) {
            tiles(table, appearance, frames, pose, buffers, light, Layer.BACK, true);
            tiles(table, appearance, frames, pose, buffers, light, Layer.BODY, true);
        }
        tiles(table, appearance, frames, pose, buffers, light, Layer.PATTERN, false);
        tiles(table, appearance, frames, pose, buffers, light, Layer.OUTLINE, false);
        pose.popPose();
    }

    private static void renderHole(PoseStack pose, MultiBufferSource buffers, int light) {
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

    /**
     * Another player's standing glass tile is hard to read through its body, so its face is also projected onto the
     * cloth in front of it, facing that player like a discard.
     */
    private static void projectedFaces(MahjongTableBlockEntity table, RiichiView view, TileAppearance appearance,
            java.util.List<RiichiAnimation.Frame> frames, PoseStack pose, MultiBufferSource buffers, int light) {
        var size = RiichiTableScene.DIMENSIONS;
        var vertices = buffers.getBuffer(TileRenderTypes.faces(table.equipment().preset()));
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

    private static void tiles(MahjongTableBlockEntity table, TileAppearance appearance,
            java.util.List<RiichiAnimation.Frame> frames, PoseStack pose, MultiBufferSource buffers,
            int light, Layer layer, boolean glassPass) {
        var passStyle = glassPass ? appearance.glassStyle() : appearance.opaque();
        var vertices = layer == Layer.PATTERN ? null : buffers.getBuffer(switch (layer) {
            case BACK -> TileRenderTypes.back(passStyle.material(), passStyle.back());
            case BODY -> TileRenderTypes.body(passStyle.material());
            case FACE -> TileRenderTypes.faces(table.equipment().preset());
            case OUTLINE -> net.minecraft.client.renderer.RenderType.lines();
            case PATTERN -> throw new AssertionError();
        });
        RiichiTableScreen screen = RiichiTableScreen.active(Minecraft.getInstance().screen);
        for (RiichiAnimation.Frame frame : frames) {
            RiichiTableScene.Piece piece = frame.piece();
            if (piece.area() == RiichiTableScene.Area.RIVER && !TableSettings.get().showRiver) continue;
            var style = appearance.of(piece.tile());
            if ((layer == Layer.BACK || layer == Layer.BODY) && style.glass() != glassPass) continue;
            boolean rearFace = !piece.flat() && !piece.back() && piece.area() == RiichiTableScene.Area.HAND
                && appearance.glassThrough(piece.tile());
            if (layer == Layer.PATTERN && rearFace) continue;
            int highlight = layer == Layer.OUTLINE && screen != null ? screen.highlight(table.getBlockPos(), piece) : 0;
            if (layer == Layer.OUTLINE && highlight == 0) continue;
            pose.pushPose();
            boolean selected = screen != null && screen.selected(table.getBlockPos(), piece);
            var position = piece.position().add(screen == null ? net.minecraft.world.phys.Vec3.ZERO : screen.handlingOffset(table.getBlockPos(), piece));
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
