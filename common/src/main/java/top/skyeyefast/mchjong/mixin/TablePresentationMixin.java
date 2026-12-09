package top.skyeyefast.mchjong.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.skyeyefast.mchjong.client.TableScreens;

@Mixin(GameRenderer.class)
public abstract class TablePresentationMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void mchjong$tableHands(CameraRenderState camera, PlayerRenderState player, GpuTextureView target, CallbackInfo callback) {
        var screen = Minecraft.getInstance().gui.screen();
        if (TableScreens.isOpen(screen)) callback.cancel();
    }

    @Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void mchjong$tableOutline(CallbackInfoReturnable<Boolean> callback) {
        var screen = Minecraft.getInstance().gui.screen();
        if (TableScreens.isOpen(screen)) callback.setReturnValue(false);
    }
}
