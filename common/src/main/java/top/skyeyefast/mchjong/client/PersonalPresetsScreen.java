package top.skyeyefast.mchjong.client;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** A player's local cosmetic choices. */
public final class PersonalPresetsScreen extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 20, ROW_STEP = 22, NOTICE_HEIGHT = 12;
    private final KeyedFocus focus = new KeyedFocus();
    private final Screen parent;
    private int tab;
    private int page, pages;
    private boolean saveFailed;
    private PresetSource source = PresetSource.SERVER;
    private int presetRevision;
    private int contentLeft, contentSpan, previewWidth;
    private SettingsLayout layout;
    private List<Identifier> shown = List.of();

    public PersonalPresetsScreen(Screen parent) {
        super(Component.translatable("settings.mchjong.personal_presets"));
        this.parent = parent;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {}

    @Override protected void rebuildWidgets() {
        String key = focus.beforeRebuild(this);
        super.rebuildWidgets();
        if (key != null) focus.restore(this, key, this::fallbackFocus);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this, this::fallbackFocus);
        return true;
    }

    private String fallbackFocus(String key) {
        if (pages > 1 && key.equals("previous")) return "next";
        if (pages > 1 && key.equals("next")) return "previous";
        return "done";
    }

    private MahjongButton addKeyedWidget(String key, MahjongButton button) {
        return addRenderableWidget(focus.track(key, button));
    }

    @Override protected void init() {
        focus.clear();
        presetRevision = PresetSource.revision();
        var choices = choices();
        layout = SettingsLayout.of(width, height, 2 * 24, 24 + Math.max(1, choices.size()) * ROW_STEP);
        contentLeft = layout.bodyLeft();
        contentSpan = layout.bodyWidth();
        previewWidth = tab == 0 ? Math.min(88, contentSpan / 4) : 0;
        // The preset kind is the category rail; the source only filters the list beside it.
        for (int category = 0; category < 2; category++) {
            int index = category;
            addKeyedWidget("category:" + category, MahjongButton.create(Component.translatable(category == 0 ? "settings.mchjong.stick_preset" : "settings.mchjong.voice_preset"), ignored -> {
                tab = index; page = 0; rebuildWidgets();
            }).bounds(layout.left(), layout.contentTop() + category * 24, layout.rail(), 22)
                .build().navigation().selected(tab == category));
        }
        for (int origin = 0; origin < 2; origin++) {
            PresetSource choice = origin == 0 ? PresetSource.SERVER : PresetSource.LOCAL;
            addKeyedWidget("source:" + choice, MahjongButton.create(choice.label(), ignored -> {
                source = choice; page = 0; rebuildWidgets();
            }).bounds(contentLeft + origin * (contentSpan + 4) / 2, layout.contentTop(), (contentSpan - 4) / 2, 20)
                .build().selected(source == choice));
        }
        int rows = MahjongUi.fittingRows(layout.footer() - NOTICE_HEIGHT - listTop(), ROW_HEIGHT, ROW_STEP);
        if (choices.size() > rows)
            rows = MahjongUi.fittingRows(layout.paging() - NOTICE_HEIGHT - listTop(), ROW_HEIGHT, ROW_STEP);
        pages = Math.max(1, (choices.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        int first = page * rows;
        shown = choices.subList(first, Math.min(first + rows, choices.size()));
        for (int i = 0; i < shown.size(); i++) {
            Identifier id = shown.get(i);
            var origin = tab == 0 ? RiichiStickPresets.source(id) : VoicePresets.source(id);
            Component label = tab == 0 ? RiichiStickPresets.label(id) : VoicePresets.label(id);
            addKeyedWidget("preset:" + id, MahjongButton.create(label,
                ignored -> choose(id)).bounds(contentLeft + previewWidth, listTop() + i * ROW_STEP,
                    contentSpan - previewWidth, ROW_HEIGHT)
                .tooltip(origin.tooltip(label, id)).build()
                .option(label, Component.empty()).checked(id.equals(tab == 0 ? TableSettings.get().riichiStickPreset : TableSettings.get().voicePreset)));
        }
        if (pages > 1) {
            int navY = layout.paging();
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("<"), ignored -> { page--; rebuildWidgets(); })
                .bounds(contentLeft, navY, 30, 20).build());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal(">"), ignored -> { page++; rebuildWidgets(); })
                .bounds(contentLeft + contentSpan - 30, navY, 30, 20).build());
            next.active = page + 1 < pages;
        }
        addKeyedWidget("done", MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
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
        rebuildWidgets();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        layout.paint(graphics, font, title);
        if (tab == 0) for (int i = 0; i < shown.size(); i++) {
            int rowY = listTop() + i * ROW_STEP;
            graphics.fill(contentLeft, rowY, contentLeft + previewWidth, rowY + ROW_HEIGHT, MahjongUi.INPUT);
            var id = shown.get(i);
            var block = RiichiStickPresets.block(id);
            if (block != null) {
                graphics.item(new ItemStack(block.asItem()), contentLeft + (previewWidth - 16) / 2, rowY + 2);
            } else if (RiichiStickPresets.isCopperChain(id)) {
                chain(graphics, contentLeft + 4, rowY + 7, previewWidth - 8);
            } else graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, RiichiStickPresets.texture(id),
                contentLeft + 4, rowY + 7, 0, 0, previewWidth - 8, 7, 384, 32, 384, 32);
        }
        if (pages > 1) graphics.centeredText(font,
            (page + 1) + " / " + pages, contentLeft + contentSpan / 2, layout.paging() + 6, MahjongUi.MUTED);
        if (saveFailed) MahjongUi.text(graphics, font, Component.translatable("settings.mchjong.save_failed"),
            contentLeft, (pages > 1 ? layout.paging() : layout.footer()) - NOTICE_HEIGHT, contentSpan, MahjongUi.NEGATIVE, false);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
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
    private List<Identifier> choices() {
        return (tab == 0 ? RiichiStickPresets.choices() : VoicePresets.choices()).stream()
            .filter(id -> source.includes(tab == 0 ? RiichiStickPresets.source(id) : VoicePresets.source(id))).toList();
    }
    private int listTop() { return layout.contentTop() + 24; }
    @Override public void tick() { if (presetRevision != PresetSource.revision()) rebuildWidgets(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
