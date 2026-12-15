package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;

/** Shows several sample tiles for each face preset before printing the box contents. */
public final class MahjongBoxFaceScreen extends MahjongBoxPresetScreen<TileFacePreset> {
    private static final int[] SAMPLES = {
        Tile.id(0, 0, false), Tile.id(13, 0, false), Tile.id(26, 0, false), Tile.id(Tile.EAST, 0, false)
    };

    public MahjongBoxFaceScreen(MahjongBoxScreen parent) {
        super(Component.translatable("box.mchjong.preset"), parent);
    }

    @Override protected List<TileFacePreset> choices(PresetSource source) {
        return TileFacePresets.choices().stream().filter(id -> source.includes(TileFacePresets.source(id))).toList();
    }

    @Override protected MahjongButton presetButton(TileFacePreset preset, int left, int top, int span) {
        var label = TileFacePresets.label(preset);
        return MahjongButton.create(label, ignored -> {
            parent.selectFace(preset);
            onClose();
        }).bounds(left + 76, top, span - 80, ROW_HEIGHT)
            .tooltip(TileFacePresets.source(preset).tooltip(label, preset.id())).build().selected(preset.equals(parent.facePreset()));
    }

    @Override protected void renderPreview(GuiGraphicsExtractor graphics, TileFacePreset preset, int left, int top) {
        for (int sample = 0; sample < SAMPLES.length; sample++)
            TileGui.tile(graphics, SAMPLES[sample], left + 7 + sample * 17, top, 13, false, false, false, preset);
    }
}
