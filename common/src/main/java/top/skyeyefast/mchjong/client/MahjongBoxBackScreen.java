package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Selects the decorative back for the physical tiles stored in the open box. */
public final class MahjongBoxBackScreen extends MahjongBoxPresetScreen<Identifier> {
    public MahjongBoxBackScreen(MahjongBoxScreen parent) {
        super(Component.translatable("box.mchjong.back_title"), parent);
    }

    @Override protected List<Identifier> choices(PresetSource source) {
        return TileBackPresets.choices().stream().filter(id -> source.includes(TileBackPresets.source(id))).toList();
    }

    @Override protected MahjongButton presetButton(Identifier id, int left, int top, int span) {
        var label = TileBackPresets.label(id);
        return MahjongButton.create(label, ignored -> {
            parent.selectBack(id);
            onClose();
        }).bounds(left + 38, top, span - 42, ROW_HEIGHT)
            .tooltip(TileBackPresets.source(id).tooltip(label, id)).build().selected(id.equals(parent.backPreset()));
    }

    @Override protected void renderPreview(GuiGraphicsExtractor graphics, Identifier id, int left, int top) {
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TileBackPresets.texture(id), left + 7, top, 0, 0, 14, ROW_HEIGHT, 256, 384, 256, 384);
    }
}
