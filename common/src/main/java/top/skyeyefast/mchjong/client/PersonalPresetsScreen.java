package top.skyeyefast.mchjong.client;

import java.io.IOException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** A player's local cosmetic choices. */
public final class PersonalPresetsScreen extends Screen implements TableChildScreen {
    private final Screen parent;
    private int tab;
    private int page;
    private boolean saveFailed;
    private PresetSource source = PresetSource.SERVER;
    private int presetRevision;
    private int contentLeft, contentSpan, previewWidth;
    private SettingsLayout layout;

    public PersonalPresetsScreen(Screen parent) {
        super(Component.translatable("settings.mchjong.personal_presets"));
        this.parent = parent;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {}

    @Override protected void init() {
        clearWidgets();
        presetRevision = PresetSource.revision();
        layout = SettingsLayout.of(width, height, 2 * 24, 24 + Math.max(1, choices().size()) * 22);
        contentLeft = layout.bodyLeft();
        contentSpan = layout.bodyWidth();
        previewWidth = tab == 0 ? Math.min(88, contentSpan / 4) : 0;
        // The preset kind is the category rail; the source only filters the list beside it.
        for (int category = 0; category < 2; category++) {
            int index = category;
            addRenderableWidget(MahjongButton.create(Component.translatable(category == 0 ? "settings.mchjong.stick_preset" : "settings.mchjong.voice_preset"), ignored -> {
                tab = index; page = 0; init();
            }).bounds(layout.left(), layout.contentTop() + category * 24, layout.rail(), 22)
                .build().navigation().selected(tab == category));
        }
        for (int origin = 0; origin < 2; origin++) {
            PresetSource choice = origin == 0 ? PresetSource.SERVER : PresetSource.LOCAL;
            addRenderableWidget(MahjongButton.create(choice.label(), ignored -> {
                source = choice; page = 0; init();
            }).bounds(contentLeft + origin * (contentSpan + 4) / 2, layout.contentTop(), (contentSpan - 4) / 2, 20)
                .build().selected(source == choice));
        }
        var choices = choices();
        int rows = rows();
        page = Math.clamp(page, 0, Math.max(0, (choices.size() - 1) / rows));
        for (int i = 0; i < rows && page * rows + i < choices.size(); i++) {
            Identifier id = choices.get(page * rows + i);
            var origin = tab == 0 ? RiichiStickPresets.source(id) : VoicePresets.source(id);
            Component label = tab == 0 ? RiichiStickPresets.label(id) : VoicePresets.label(id);
            addRenderableWidget(MahjongButton.create(label,
                ignored -> choose(id)).bounds(contentLeft + previewWidth, listTop() + i * 22,
                    contentSpan - previewWidth, 20)
                .tooltip(origin.tooltip(label, id)).build()
                .option(label, Component.empty()).checked(id.equals(tab == 0 ? TableSettings.get().riichiStickPreset : TableSettings.get().voicePreset)));
        }
        int navY = layout.paging();
        var previous = MahjongButton.create(Component.literal("<"), ignored -> { page--; init(); })
            .bounds(contentLeft, navY, 30, 20).build();
        previous.active = page > 0;
        addRenderableWidget(previous);
        var next = MahjongButton.create(Component.literal(">"), ignored -> { page++; init(); })
            .bounds(contentLeft + contentSpan - 30, navY, 30, 20).build();
        next.active = (page + 1) * rows < choices.size();
        addRenderableWidget(next);
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(contentLeft + contentSpan - Math.min(120, contentSpan), layout.footer(), Math.min(120, contentSpan), 20).build().primary());
    }

    private void choose(Identifier id) {
        var settings = TableSettings.get();
        if (tab == 0) {
            settings.riichiStickPreset = id;
            RiichiStickPresets.sendChoice();
        } else {
            settings.voicePreset = id;
            settings.voiceSource = TableSettings.VoiceSource.SELECTED;
            VoicePresets.sendChoice();
            RiichiAudio.settingsChanged();
        }
        try { settings.save(TableSettings.configPath()); saveFailed = false; }
        catch (IOException failure) { saveFailed = true; }
        init();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {
        layout.paint(graphics, font, title);
        var choices = choices();
        int rows = rows();
        if (tab == 0) for (int i = 0; i < rows && page * rows + i < choices.size(); i++) {
            graphics.fill(contentLeft, listTop() + i * 22, contentLeft + previewWidth, listTop() + 20 + i * 22, MahjongUi.INPUT);
            var id = choices.get(page * rows + i);
            var block = RiichiStickPresets.block(id);
            if (block != null) {
                graphics.item(new ItemStack(block.asItem()), contentLeft + (previewWidth - 16) / 2, listTop() + 2 + i * 22);
            } else if (RiichiStickPresets.COPPER_CHAIN.equals(id)) {
                chain(graphics, contentLeft + 4, listTop() + 7 + i * 22, previewWidth - 8);
            } else graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, RiichiStickPresets.texture(id),
                contentLeft + 4, listTop() + 7 + i * 22, 0, 0, previewWidth - 8, 7, 384, 32, 384, 32);
        }
        if (choices.size() > rows) graphics.centeredText(font,
            (page + 1) + " / " + ((choices.size() - 1) / rows + 1), contentLeft + contentSpan / 2, layout.paging() + 6, MahjongUi.MUTED);
        if (saveFailed) MahjongUi.text(graphics, font, Component.translatable("settings.mchjong.save_failed"),
            contentLeft, layout.paging() - 10, contentSpan, MahjongUi.NEGATIVE, false);
        super.extractRenderState(graphics, x, y, partialTick);
    }
    /** The copper chain lying along a row, drawn from its model texture's three-texel strip of links at twice the size. */
    private static void chain(GuiGraphicsExtractor graphics, int x, int y, int width) {
        int links = width / 32;
        var pose = graphics.pose();
        pose.pushMatrix();
        // Turning a quarter left lays the strip's length along the row; its width then spans y to y + 6.
        pose.translate(x + (width - links * 32) / 2, y + 6);
        pose.rotate((float) Math.toRadians(-90));
        pose.scale(2, 2);
        for (int link = 0; link < links; link++)
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, RiichiStickModel.COPPER_CHAIN_TEXTURE,
                0, link * 16, 0, 0, 3, 16, 16, 16, 16, 16);
        pose.popMatrix();
    }
    private java.util.List<Identifier> choices() {
        return (tab == 0 ? RiichiStickPresets.choices() : VoicePresets.choices()).stream()
            .filter(id -> source.includes(tab == 0 ? RiichiStickPresets.source(id) : VoicePresets.source(id))).toList();
    }
    private int listTop() { return layout.contentTop() + 24; }
    private int rows() { return Math.max(1, (layout.paging() - listTop()) / 22); }
    @Override public void tick() { if (presetRevision != PresetSource.revision()) init(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
