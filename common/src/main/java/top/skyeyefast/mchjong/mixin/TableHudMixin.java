package top.skyeyefast.mchjong.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.skyeyefast.mchjong.client.TableScreens;

/** Hide only the ordinary HUD while the in-world table interaction layer is open. */
@Mixin(Hud.class)
public abstract class TableHudMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void mchjong$tableHud(GuiGraphicsExtractor graphics, CallbackInfo callback) {
        var screen = Minecraft.getInstance().gui.screen();
        if (TableScreens.isOpen(screen)) callback.cancel();
    }
}
