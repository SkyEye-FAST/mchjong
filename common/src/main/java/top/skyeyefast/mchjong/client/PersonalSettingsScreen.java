package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Client-local settings entry point for loader mod lists. */
public final class PersonalSettingsScreen extends Screen implements TableChildScreen {
    private static final int PANEL_HEIGHT = 162;
    private final Screen parent;
    private int left, top, span;

    public PersonalSettingsScreen(Screen parent) {
        super(Component.translatable("settings.mchjong.title"));
        this.parent = parent;
    }

    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    @Override protected void init() {
        clearWidgets();
        span = Math.min(300, width - 2 * MahjongUi.PANEL_CONTENT_MARGIN);
        left = (width - span) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        addRenderableWidget(MahjongButton.create(Component.translatable("settings.mchjong.preferences"), ignored ->
            minecraft.setScreen(new TableSettingsScreen(this))).bounds(left, top + 38, span, 20).build());
        addRenderableWidget(MahjongButton.create(Component.translatable("settings.mchjong.personal_presets"), ignored ->
            minecraft.setScreen(new PersonalPresetsScreen(this))).bounds(left, top + 64, span, 20).build());
        addRenderableWidget(MahjongButton.create(Component.translatable("controls.keybinds"), ignored ->
            minecraft.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, minecraft.options)))
            .bounds(left, top + 90, span, 20).build());
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(left, top + PANEL_HEIGHT - MahjongUi.INSET - 20, span, 20).build().primary());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        MahjongUi.panel(graphics, left - MahjongUi.INSET, top, span + 2 * MahjongUi.INSET, PANEL_HEIGHT);
        MahjongUi.text(graphics, font, title, left, top + MahjongUi.INSET, span, MahjongUi.TEXT, false);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
