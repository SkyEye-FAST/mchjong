package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class RiichiWorldRenderer {
    private enum Layer { BACK, BODY, FACE, PATTERN, OUTLINE }
    private RiichiWorldRenderer() {}

    static void render(MahjongTableBlockEntity table, RiichiView view, PoseStack pose, MultiBufferSource buffers, int light) {
        long now = Util.getMillis();
        RiichiAnimation animation = RiichiAnimation.of(table);
        animation.accept(view, RiichiAnimation.dealTicks(table), now);
        boolean animated = TableSettings.get().animations;
        var frames = animated ? animation.sample(now) : animation.settled();
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        if (table.automatic() && view.handling() == null && !view.wall().isEmpty())
            WallLift.renderRiichi(view, animated && animation.lifting(now), pose, buffers, light);
        // Opaque shells and furniture first; glass shells are sorted and blended with the glass body pass.
        boolean glass = table.equipment().material() == top.skyeyefast.mchjong.item.TileMaterial.GLASS;
        if (!glass) {
            tiles(table, frames, pose, buffers, light, Layer.BACK);
            tiles(table, frames, pose, buffers, light, Layer.BODY);
        }
        tiles(table, frames, pose, buffers, light, Layer.FACE);
        if (table.hasElectronicScorer())
            TableIndicator.render(view, table.getBlockPos(), pose, buffers, light);
        RiichiDeposits.render(view, table.hasElectronicScorer(), animation, animated, now, pose, buffers, light);
        TableDice.renderWorld(view, table.hasElectronicScorer(), pose, buffers, light);
        if (glass) {
            tiles(table, frames, pose, buffers, light, Layer.BACK);
            tiles(table, frames, pose, buffers, light, Layer.BODY);
        }
        tiles(table, frames, pose, buffers, light, Layer.PATTERN);
        tiles(table, frames, pose, buffers, light, Layer.OUTLINE);
        pose.popPose();
    }

    private static void tiles(MahjongTableBlockEntity table, java.util.List<RiichiAnimation.Frame> frames,
            PoseStack pose, MultiBufferSource buffers, int light, Layer layer) {
        var material = table.equipment().material();
        var back = table.equipment().back();
        var vertices = buffers.getBuffer(switch (layer) {
            case BACK -> TileRenderTypes.back(material, back);
            case BODY -> TileRenderTypes.body(material);
            case FACE -> TileRenderTypes.faces(table.equipment().preset());
            case PATTERN -> TileRenderTypes.backPattern(table.equipment().backPreset());
            case OUTLINE -> net.minecraft.client.renderer.RenderType.lines();
        });
        RiichiTableScreen screen = RiichiTableScreen.active(Minecraft.getInstance().screen);
        for (RiichiAnimation.Frame frame : frames) {
            RiichiTableScene.Piece piece = frame.piece();
            if (piece.area() == RiichiTableScene.Area.RIVER && !TableSettings.get().showRiver) continue;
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
                case FACE -> TileMesh.drawFace(pose, vertices, piece.tile(), piece.back(), light, RiichiTableScene.DIMENSIONS);
                case BODY -> TileMesh.drawBody(pose, vertices, light, material, back);
                case BACK -> TileMesh.drawBack(pose, vertices, faceDown, light, material, back);
                case PATTERN -> TileMesh.drawBackPattern(pose, vertices, faceDown, light);
                case OUTLINE -> TileMesh.drawOutline(pose, vertices, highlight);
            }
            pose.popPose();
        }
    }

}
