package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

public final class MahjongTableRenderer implements BlockEntityRenderer<MahjongTableBlockEntity> {
    public MahjongTableRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public void render(MahjongTableBlockEntity table, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        var state = table.clientState();
        pose.pushPose();
        pose.translate(.5, 0, .5);
        FurnitureMesh.table(pose, buffers, light, table.wood(), table.equipment().hasCloth() ? table.equipment().clothColor() : null,
            table.automatic(), table.manualPayments());
        if (table.hasElectronicScorer() && (state == null || state.room().lobby()))
            TableIndicator.renderStandby(pose, buffers, light);
        pose.popPose();
        if (state != null) ClientVariantDefinitions.get(state.variant()).renderWorld(table, pose, buffers, light);
    }

    @Override public boolean shouldRenderOffScreen(MahjongTableBlockEntity table) { return true; }
    @Override public int getViewDistance() { return 32; }
    // Implements NeoForge's IBlockEntityRendererExtension hook so the 3x3 table is not frustum-culled by its center block.
    public AABB getRenderBoundingBox(MahjongTableBlockEntity table) { return TableGeometry.renderBounds(table.getBlockPos()); }
}
