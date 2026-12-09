package top.skyeyefast.mchjong.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.skyeyefast.mchjong.client.HeldSupplyArm;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldSupplyArmMixin {
    @Redirect(method = "submitArmWithItem", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void mchjong$submitHeldItem(ItemStackRenderState item, PoseStack pose, SubmitNodeCollector collector,
                                      int light, int overlay, int outline, PlayerRenderState playerState,
                                      FirstPersonHandsAndItemsRenderState hands, float partialTick, float pitch,
                                      InteractionHand hand, float swing, ItemStack stack, float equip,
                                      PoseStack armPose, SubmitNodeCollector armCollector, int armLight) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            var arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            HeldSupplyArm.begin(player, stack, arm == HumanoidArm.LEFT
                ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, pose);
        }
        try {
            item.submit(pose, collector, light, overlay, outline);
        } finally {
            HeldSupplyArm.end();
        }
    }
}
