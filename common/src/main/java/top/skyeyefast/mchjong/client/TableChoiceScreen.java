package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.ArrayList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Explicit choices with native focus, replacing hidden click-to-cycle values: a small window sized to its choices,
 * with the current choice turned face up when there is one and the cancel button at its foot.
 */
final class TableChoiceScreen extends Screen implements TableChildScreen {
    private final Screen parent;
    private final List<Component> choices;
    private final int selected;
    private final IntConsumer choose;
    private final IntFunction<Component> unavailable;
    private final List<MahjongButton> buttons = new ArrayList<>();
    private int page, pages, rows;
    private int left, top, dialogWidth, dialogHeight;
    private static final int ROW = 26;

    TableChoiceScreen(Screen parent, Component title, List<Component> choices, int selected, IntConsumer choose) {
        this(parent, title, choices, selected, choose, index -> null);
    }
    TableChoiceScreen(Screen parent, Component title, List<Component> choices, int selected, IntConsumer choose,
                      IntFunction<Component> unavailable) {
        super(title);
        this.parent = parent;
        this.choices = List.copyOf(choices);
        this.selected = selected;
        this.choose = choose;
        this.unavailable = unavailable;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
    @Override protected void init() {
        clearWidgets(); buttons.clear();
        int widest = font.width(title);
        for (var choice : choices) widest = Math.max(widest, font.width(choice));
        dialogWidth = Math.clamp(widest + 56, 180, Math.max(180, Math.min(300, width - 24)));
        int fitting = Math.max(1, (height - 24 - 34 - 40) / ROW);
        rows = Math.min(choices.size(), fitting);
        pages = Math.max(1, (choices.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        dialogHeight = 34 + rows * ROW + (pages > 1 ? ROW : 0) + 38;
        left = (width - dialogWidth) / 2;
        top = (height - dialogHeight) / 2;
        int inner = left + 12, span = dialogWidth - 24;
        for (int index = page * rows; index < Math.min(choices.size(), (page + 1) * rows); index++) {
            int value = index;
            var button = RoomLobbyControls.button(choices.get(index), inner, top + 32 + (index % rows) * ROW, span, 22, () -> {
                if (unavailable.apply(value) == null) { choose.accept(value); onClose(); }
            });
            if (selected >= 0) button.selected(index == selected);
            buttons.add(addRenderableWidget(button));
        }
        int below = top + 32 + rows * ROW;
        if (pages > 1) {
            var previous = addRenderableWidget(RoomLobbyControls.button(Component.literal("‹"), inner, below, 28, 22, () -> { page--; init(); }));
            previous.active = page > 0;
            var next = addRenderableWidget(RoomLobbyControls.button(Component.literal("›"), inner + span - 28, below, 28, 22, () -> { page++; init(); }));
            next.active = page + 1 < pages;
        }
        int cancelWidth = Math.max(72, font.width(Component.translatable("gui.cancel")) + 24);
        addRenderableWidget(RoomLobbyControls.button(Component.translatable("gui.cancel"), inner + span - cancelWidth,
            top + dialogHeight - 32, cancelWidth, 22, this::onClose));
        tick();
    }
    @Override public void tick() {
        for (int i = 0; i < buttons.size(); i++) {
            var reason = unavailable.apply(page * rows + i);
            buttons.get(i).active = reason == null;
            if (reason != null) buttons.get(i).setTooltip(Tooltip.create(reason));
            else buttons.get(i).clearTooltip();
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(graphics, left, top, dialogWidth, dialogHeight);
        MahjongUi.big(graphics, font, title, left + 12, top + 13, MahjongUi.TEXT, 1, -1);
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages, width / 2, top + 38 + rows * ROW, MahjongUi.MUTED);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
