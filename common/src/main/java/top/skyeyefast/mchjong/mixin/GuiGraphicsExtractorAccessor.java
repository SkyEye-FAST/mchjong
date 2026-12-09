package top.skyeyefast.mchjong.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
    @Accessor("guiRenderState")
    GuiRenderState mchjong$guiRenderState();

    @Mutable
    @Accessor("mouseX")
    void mchjong$setMouseX(int x);

    @Mutable
    @Accessor("mouseY")
    void mchjong$setMouseY(int y);
}
