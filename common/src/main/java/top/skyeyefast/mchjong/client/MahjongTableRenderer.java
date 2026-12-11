package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

public final class MahjongTableRenderer
        implements BlockEntityRenderer<MahjongTableBlockEntity, MahjongTableRenderer.State> {
    interface WorldRender {
        void submit(PoseStack pose, DeferredBuffers buffers, SubmitNodeCollector collector, int light);
    }

    public static final class State extends BlockEntityRenderState {
        private FurnitureWood wood;
        private DyeColor cloth;
        private boolean automatic;
        private boolean manualPayments;
        private boolean hasScorer;
        private boolean lobby;
        private WorldRender world;
    }

    public MahjongTableRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(MahjongTableBlockEntity table, State state, float partialTick,
            Vec3 cameraPos, ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(table, state, partialTick, cameraPos, crumbling);
        var client = table.clientState();
        state.wood = table.wood();
        state.cloth = table.equipment().hasCloth() ? table.equipment().clothColor() : null;
        state.automatic = table.automatic();
        state.manualPayments = table.manualPayments();
        state.hasScorer = table.hasElectronicScorer();
        state.lobby = client == null || client.room().lobby();
        state.world = client == null ? null : ClientVariantDefinitions.get(client.variant()).extractWorldRender(table);
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        var buffers = new DeferredBuffers(collector);
        pose.pushPose();
        pose.translate(.5, 0, .5);
        FurnitureMesh.table(pose, buffers, state.lightCoords, state.wood, state.cloth, state.automatic, state.manualPayments);
        if (state.hasScorer && state.lobby) TableIndicator.renderStandby(pose, buffers, state.lightCoords);
        if (state.world != null) state.world.submit(pose, buffers, collector, state.lightCoords);
        pose.popPose();
        buffers.submit(pose);
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 32; }
    // Implements NeoForge's IBlockEntityRendererExtension hook so the 3x3 table is not frustum-culled by its center block.
    public AABB getRenderBoundingBox(MahjongTableBlockEntity table) { return TableGeometry.renderBounds(table.getBlockPos()); }
}
