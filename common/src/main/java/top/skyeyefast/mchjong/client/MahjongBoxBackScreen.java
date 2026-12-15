package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Selects the decorative back for the physical tiles stored in the open box. */
public final class MahjongBoxBackScreen extends MahjongBoxPresetScreen<ResourceLocation> {
    public MahjongBoxBackScreen(MahjongBoxScreen parent) {
        super(Component.translatable("box.mchjong.back_title"), parent);
    }

    @Override protected List<ResourceLocation> choices(PresetSource source) {
        return TileBackPresets.choices().stream().filter(id -> source.includes(TileBackPresets.source(id))).toList();
    }

    @Override protected MahjongButton presetButton(ResourceLocation id, int left, int top, int span) {
        var label = TileBackPresets.label(id);
        return MahjongButton.create(label, ignored -> {
            parent.selectBack(id);
            onClose();
        }).bounds(left + 38, top, span - 42, ROW_HEIGHT)
            .tooltip(TileBackPresets.source(id).tooltip(label, id)).build().selected(id.equals(parent.backPreset()));
    }

    @Override protected void renderPreview(GuiGraphics graphics, ResourceLocation id, int left, int top) {
        graphics.blit(TileBackPresets.texture(id), left + 7, top, 14, ROW_HEIGHT, 0, 0, 256, 384, 256, 384);
    }
}
