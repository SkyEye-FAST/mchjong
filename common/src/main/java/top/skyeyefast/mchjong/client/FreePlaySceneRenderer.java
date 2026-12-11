package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.client.ChineseTableScene.Piece;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.DeckAdmission;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Draws a physical free play table by reusing ChineseSceneRenderer, WallLift, TableIndicator, TableDice and RiichiDeposits. */
final class FreePlaySceneRenderer {
    private static final int MAX_REPEAT_STICKS = 8;

    private FreePlaySceneRenderer() {}

    static void render(FreePlayView view, FreePlayProfile profile, DeckAdmission.Appearance deck,
                       List<Piece> pieces, TableBoardState board, BlockPos tablePos,
                       boolean automatic, boolean hasScorer, TableAnimation animation, long now, boolean openShaft,
                       PoseStack pose, Function<RenderType, VertexConsumer> buffers, SubmitNodeCollector collector, int light,
                       ToIntFunction<Piece> highlight, Predicate<Piece> selected) {
        var dimensions = FreePlayTableScene.dimensions(profile);
        if (automatic && !view.manual()) {
            int seatCount = view.seatCount();
            int tileCount = view.wall().size();
            int[] stacks = new int[seatCount];
            for (int side = 0; side < seatCount; side++) {
                stacks[side] = FreePlayWallLayout.stacks(seatCount, tileCount, side);
            }
            WallLift.renderTilted(seatCount, stacks, dimensions, openShaft, pose, buffers, light);
        }
        ChineseSceneRenderer.renderPieces(pieces, deck.material(), deck.back(), deck.face(), deck.backPreset(),
            FreePlayTableScene::artwork, pose, buffers, light, highlight, selected, animation, now, piece -> Vec3.ZERO);
        renderDealerMarker(view, dimensions, deck, pose, buffers, light);
        if (hasScorer) {
            TableIndicator.render(board, false, true, tablePos, pose, buffers, collector, light);
        }
        if (view.centreSticks() > 0) {
            RiichiDeposits.renderCount(view.centreSticks(), view.seatCount(), hasScorer, pose, buffers, light);
        }
        TableDice.renderWorld(view, hasScorer, pose, collector, light);
    }

    /**
     * Draws a face-up round-wind tile on the felt at the dealer's right-hand corner outside the wall, with up to
     * eight 100-point sticks beside it for the repeat count.
     */
    private static void renderDealerMarker(FreePlayView view, TileDimensions dimensions, DeckAdmission.Appearance deck,
                                           PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        int dealer = view.markers().dealer();
        int windFace = Tile.EAST + view.markers().roundWind();
        double cornerX = TableGeometry.FELT_HALF_WIDTH - dimensions.width() / 2.0 - .02;
        double cornerZ = TableGeometry.FELT_HALF_WIDTH - dimensions.height() / 2.0 - .02;
        var position = TableGeometry.orient(cornerX, TableGeometry.FELT_Y + dimensions.depth() / 2.0, cornerZ, dealer);
        float yaw = dealer * 90f;

        boolean glass = deck.material() == TileMaterial.GLASS;
        if (glass) drawMarkerFace(position, yaw, dimensions, deck, windFace, pose, buffers, light);
        drawMarkerShell(position, yaw, dimensions, deck, pose, buffers, light);
        if (!glass) drawMarkerFace(position, yaw, dimensions, deck, windFace, pose, buffers, light);

        int sticks = Math.min(MAX_REPEAT_STICKS, view.markers().repeatCount());
        if (sticks <= 0) return;
        float lengthScale = RiichiDeposits.HALF_LENGTH * .65f / FurnitureMesh.STICK_HALF_LENGTH;
        float heightScale = RiichiDeposits.HEIGHT / FurnitureMesh.STICK_HEIGHT;
        float widthScale = RiichiDeposits.HALF_WIDTH / FurnitureMesh.STICK_HALF_WIDTH;
        for (int i = 0; i < sticks; i++) {
            int row = i % 4;
            int layer = i / 4;
            double stickX = cornerX - dimensions.width() / 2.0 - .02 - RiichiDeposits.HALF_LENGTH * .65;
            double stickZ = cornerZ + dimensions.height() / 2.0 - .015 - row * (RiichiDeposits.HALF_WIDTH * 2 + .004);
            var stickPos = TableGeometry.orient(stickX, TableGeometry.FELT_Y + .001 + layer * (RiichiDeposits.HEIGHT + .002), stickZ, dealer);
            pose.pushPose();
            pose.translate(stickPos.x, stickPos.y, stickPos.z);
            pose.rotateDegrees(Axis.YP, yaw);
            pose.scale(lengthScale, heightScale, widthScale);
            FurnitureMesh.stick(pose, buffers, light, 100);
            pose.popPose();
        }
    }

    private static void drawMarkerShell(Vec3 position, float yaw, TileDimensions dimensions, DeckAdmission.Appearance deck,
                                        PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        pose.rotateDegrees(Axis.YP, yaw);
        pose.rotateDegrees(Axis.XP, -90);
        dimensions.apply(pose);
        TileMesh.drawBack(pose, buffers.apply(TileRenderTypes.back(deck.material(), deck.back())), false, light,
            deck.material(), deck.back());
        TileMesh.drawBody(pose, buffers.apply(TileRenderTypes.body(deck.material())), light,
            deck.material(), deck.back());
        TileMesh.drawBackPattern(pose, buffers.apply(TileRenderTypes.backPattern(deck.backPreset())), false, light);
        pose.popPose();
    }

    private static void drawMarkerFace(Vec3 position, float yaw, TileDimensions dimensions, DeckAdmission.Appearance deck,
                                       int windFace, PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        pose.rotateDegrees(Axis.YP, yaw);
        pose.rotateDegrees(Axis.XP, -90);
        dimensions.apply(pose);
        TileMesh.drawArtwork(pose, buffers.apply(TileRenderTypes.faces(deck.face())), windFace, light, dimensions);
        pose.popPose();
    }
}
