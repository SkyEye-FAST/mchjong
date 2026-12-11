package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.client.ChineseTableScene.Piece;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Draw a physical Chinese mahjong table using the shared tile meshes and controls. */
final class ChineseSceneRenderer {
    private enum Layer { BACK, BODY, FACE, PATTERN, OUTLINE }
    private ChineseSceneRenderer() {}

    static void render(ChineseTableModel model, ChineseDeck deck, MahjongTableBlockEntity table,
                       PoseStack pose, MultiBufferSource buffers, int light,
                       ToIntFunction<Piece> highlight, Predicate<Piece> selected, Function<Piece, Vec3> offset) {
        pose.pushPose();
        pose.translate(.5, 0, .5);
        var animation = TableAnimation.of(table);
        long now = Util.getMillis();
        if (table.automatic() && model.handling().state() == null && !model.wall().slots().isEmpty())
            WallLift.renderChinese(model, animation.lifting(now), pose, buffers, light);
        renderPieces(animation.scene(model), deck, pose, buffers, light, highlight, selected,
            animation, now, offset);
        if (table.hasElectronicScorer()) TableIndicator.render(model, table.getBlockPos(), pose, buffers, light);
        TableDice.renderWorld(model, table.hasElectronicScorer(), pose, buffers, light);
        pose.popPose();
    }

    private static void renderPieces(List<Piece> pieces, ChineseDeck deck, PoseStack pose, MultiBufferSource buffers, int light,
                                     ToIntFunction<Piece> highlight, Predicate<Piece> selected, TableAnimation animation,
                                     long now, Function<Piece, Vec3> offset) {
        renderPieces(pieces, deck.material(), deck.back(), deck.preset(), deck.backPreset(),
            tile -> TileMesh.artwork(deck.tile(tile)), pose, buffers, light, highlight, selected, animation, now, offset);
    }

    static void renderPieces(List<Piece> pieces, top.skyeyefast.mchjong.item.TileMaterial material,
                             net.minecraft.world.item.DyeColor back, top.skyeyefast.mchjong.item.TileFacePreset preset,
                             net.minecraft.resources.ResourceLocation backPreset, java.util.function.IntUnaryOperator artwork,
                             PoseStack pose, MultiBufferSource buffers, int light,
                             ToIntFunction<Piece> highlight, Predicate<Piece> selected, TableAnimation animation,
                             long now, Function<Piece, Vec3> offset) {
        var order = material == top.skyeyefast.mchjong.item.TileMaterial.GLASS
            ? new Layer[]{Layer.FACE, Layer.BACK, Layer.BODY, Layer.PATTERN, Layer.OUTLINE} : Layer.values();
        for (var layer : order) {
            var vertices = buffers.getBuffer(switch (layer) {
                case BACK -> TileRenderTypes.back(material, back);
                case BODY -> TileRenderTypes.body(material);
                case FACE -> TileRenderTypes.faces(preset);
                case PATTERN -> TileRenderTypes.backPattern(backPreset);
                case OUTLINE -> net.minecraft.client.renderer.RenderType.lines();
            });
            for (var piece : pieces) {
                int color = layer == Layer.OUTLINE ? highlight.applyAsInt(piece) : 0;
                if (layer == Layer.OUTLINE && color == 0) continue;
                pose.pushPose();
                var frame = animation.worldPose(piece, now);
                var position = frame.position().add(offset.apply(piece));
                pose.translate(position.x, position.y + (selected.test(piece) ? .035 : 0), position.z);
                pose.mulPose(Axis.YP.rotationDegrees(frame.yaw()));
                boolean faceDown = frame.back() && frame.pitch() > 0;
                pose.mulPose(Axis.XP.rotationDegrees(frame.pitch()));
                piece.dimensions().apply(pose);
                switch (layer) {
                    case BACK -> TileMesh.drawBack(pose, vertices, faceDown, light, material, back);
                    case BODY -> TileMesh.drawBody(pose, vertices, light, material, back);
                    case FACE -> {
                        if (frame.tile() >= 0 && !frame.back())
                            TileMesh.drawArtwork(pose, vertices, artwork.applyAsInt(frame.tile()), light, piece.dimensions());
                        else TileMesh.drawFace(pose, vertices, -1, true, light);
                    }
                    case PATTERN -> TileMesh.drawBackPattern(pose, vertices, faceDown, light);
                    case OUTLINE -> TileMesh.drawOutline(pose, vertices, color);
                }
                pose.popPose();
            }
        }
    }
}
