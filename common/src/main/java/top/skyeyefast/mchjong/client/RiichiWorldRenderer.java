package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class RiichiWorldRenderer {
    private enum Layer { BACK, BODY, FACE, PATTERN, OUTLINE }
    private RiichiWorldRenderer() {}

    static MahjongTableRenderer.WorldRender extract(MahjongTableBlockEntity table, RiichiView view) {
        long now = Util.getMillis();
        var animation = RiichiAnimation.of(table);
        animation.accept(view, RiichiAnimation.dealTicks(table), now);
        boolean animated = TableSettings.get().animations;
        var frames = animated ? animation.sample(now) : animation.settled();
        var equipment = table.equipment();
        boolean console = table.hasElectronicScorer();
        boolean lift = table.automatic() && view.handling() == null && !view.wall().isEmpty();
        boolean openShaft = animated && animation.lifting(now);
        return new State(table.getBlockPos(), view, console, lift, openShaft, animation, animated, now, frames,
            equipment.material(), equipment.back(), equipment.preset(), equipment.backPreset());
    }

    private record State(BlockPos pos, RiichiView view, boolean console, boolean lift, boolean openShaft, RiichiAnimation animation,
            boolean animated, long now, List<RiichiAnimation.Frame> frames, TileMaterial material,
            DyeColor back, TileFacePreset preset, Identifier backPreset) implements MahjongTableRenderer.WorldRender {
        @Override public void submit(PoseStack pose, DeferredBuffers buffers, SubmitNodeCollector collector, int light) {
            var screen = RiichiTableScreen.active(Minecraft.getInstance().gui.screen());
            if (lift) WallLift.renderRiichi(view, openShaft, pose, buffers, light);
            // Glass shells are sorted and blended with the glass body pass.
            boolean glass = material == TileMaterial.GLASS;
            if (!glass) {
                tiles(pose, buffers, light, screen, Layer.BACK);
                tiles(pose, buffers, light, screen, Layer.BODY);
            }
            tiles(pose, buffers, light, screen, Layer.FACE);
            if (console) TableIndicator.render(view, pos, pose, buffers, collector, light);
            RiichiDeposits.render(view, console, animation, animated, now, pose, buffers, collector, light);
            TableDice.renderWorld(view, console, pose, collector, light);
            if (glass) {
                tiles(pose, buffers, light, screen, Layer.BACK);
                tiles(pose, buffers, light, screen, Layer.BODY);
            }
            tiles(pose, buffers, light, screen, Layer.PATTERN);
            tiles(pose, buffers, light, screen, Layer.OUTLINE);
            buffers.submit(pose);
        }

        private void tiles(PoseStack pose, DeferredBuffers buffers, int light, RiichiTableScreen screen, Layer layer) {
            var vertices = buffers.apply(switch (layer) {
                case BACK -> TileRenderTypes.back(material, back);
                case BODY -> TileRenderTypes.body(material);
                case FACE -> TileRenderTypes.faces(preset);
                case PATTERN -> TileRenderTypes.backPattern(backPreset);
                case OUTLINE -> RenderTypes.lines();
            });
            for (var frame : frames) {
                var piece = frame.piece();
                if (piece.area() == RiichiTableScene.Area.RIVER && !TableSettings.get().showRiver) continue;
                int highlight = layer == Layer.OUTLINE && screen != null ? screen.highlight(pos, piece) : 0;
                if (layer == Layer.OUTLINE && highlight == 0) continue;
                pose.pushPose();
                boolean selected = screen != null && screen.selected(pos, piece);
                var position = piece.position().add(screen == null ? Vec3.ZERO : screen.handlingOffset(pos, piece));
                pose.translate(position.x, position.y + (selected ? .035 : 0), position.z);
                pose.rotateDegrees(Axis.YP, piece.yaw());
                pose.rotateDegrees(Axis.XP, frame.pitch());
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
}
