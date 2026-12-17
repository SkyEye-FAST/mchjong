package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MatchAutomation;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.MatchAutomationPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;

/** Collapsible match controls backed by the seated player's authoritative preferences. */
final class TableAutomation {
    private final Screen parent;
    private final Supplier<List<Toggle>> options;
    record Toggle(String key, boolean enabled, boolean local, Runnable send) {
        Toggle(String key, boolean enabled, Runnable send) { this(key, enabled, false, send); }
    }
    private final Runnable rebuild;
    private boolean expanded;
    private boolean pending;
    private List<MahjongButton> buttons = List.of();

    TableAutomation(Screen parent, Supplier<List<Toggle>> options, Runnable rebuild) {
        this.parent = parent;
        this.options = options;
        this.rebuild = rebuild;
    }

    boolean available() { return !options.get().isEmpty(); }

    static List<Toggle> common(BlockPos pos, TableRoomView room, long decision) {
        if (room == null || room.automation() == null || room.paused() || room.exitVote() != null) return List.of();
        var toggles = new ArrayList<Toggle>();
        for (var option : MatchAutomation.Option.values()) {
            String key = switch (option) {
                case WIN -> "ui.mchjong.auto_win";
                case NO_CALLS -> "ui.mchjong.no_calls";
                case DISCARD -> "ui.mchjong.auto_discard";
            };
            boolean enabled = room.automation().enabled(option);
            toggles.add(new Toggle(key, enabled, () -> {
                var connection = Minecraft.getInstance().getConnection();
                if (connection != null) connection.send(PayloadPackets.serverbound(new MatchAutomationPayload(
                    pos, room.tableId(), room.incarnation(), decision, option, !enabled)));
            }));
        }
        return toggles;
    }

    int width(int screenWidth) { return expanded ? Math.min(124, Math.max(96, (screenWidth - 28) / 3)) : 24; }

    /** Right edge of the built frame, including the inset outside the buttons. */
    int immersiveRight() {
        return buttons.isEmpty() ? TableCanvas.toggleColumnRight()
            : Math.max(TableCanvas.toggleColumnRight(), buttons.getFirst().getRight() + TableCanvas.units(2, true));
    }

    int immersiveHandClearance(int canvasWidth) {
        return immersiveHandClearance(canvasWidth, 0);
    }

    int immersiveHandClearance(int canvasWidth, int extraTop) {
        if (expanded) {
            int count = options.get().size();
            float unit = TableCanvas.interfaceScale(true);
            int bottom = immersiveTop(unit, extraTop) + (count + 1) * Math.round(15 * unit) + 2 * Math.round(2 * unit);
            if (count > 0 && bottom > TableCanvas.card(0).bottom())
                return Math.round(4 * unit) + immersiveWidth(canvasWidth, unit);
        }
        return TableCanvas.toggleColumnRight();
    }

    private int immersiveWidth(int canvasWidth, float unit) {
        return Math.round((expanded ? Math.min(124, Math.max(96, (int) (canvasWidth / unit - 28) / 3)) : 20) * unit);
    }

    private static int immersiveTop(float unit, int extraTop) {
        if (TableSettings.get().show(TableSettings.Information.SEAT_CARDS))
            return TableCanvas.card(3).bottom() + Math.round(4 * unit) + extraTop;
        return Math.max(0, extraTop) + Math.round(4 * unit);
    }

    int focusedIndex(GuiEventListener focused) { return focused == null ? -1 : buttons.indexOf(focused); }

    void restoreFocus(int index) {
        if (index >= 0 && index < buttons.size()) parent.setFocused(buttons.get(index));
    }

    void receivedControlReply() {
        if (!pending) return;
        pending = false;
        rebuild.run();
    }

    boolean trigger(String key) {
        if (key == null || pending || !available()) return false;
        for (var choice : options.get()) {
            if (!choice.key().equals(key)) continue;
            if (!choice.local()) pending = true;
            choice.send().run();
            rebuild.run();
            return true;
        }
        return false;
    }

    /**
     * The toggles sit as one column of touching tiles in a grooved group; the strip at the group's foot expands or
     * collapses the captions. Seated, the group has the width reported by {@link #width} and ends at {@code bottom}.
     * Immersive, it stands on the left edge below the left seat, in interface units.
     */
    List<MahjongButton> build(int screenWidth, int bottom, boolean immersive) {
        return build(screenWidth, bottom, immersive, 0);
    }

    List<MahjongButton> build(int screenWidth, int bottom, boolean immersive, int extraTop) {
        buttons = new ArrayList<>();
        var choices = options.get();
        if (choices.isEmpty()) { pending = false; return buttons; }
        int count = choices.size();
        float unit = TableCanvas.interfaceScale(immersive);
        int inset = Math.round(2 * unit), buttonHeight = Math.round(15 * unit), strip = buttonHeight;
        int frameX = immersive ? Math.round(4 * unit) : 8;
        int frameWidth = immersive ? immersiveWidth(screenWidth, unit) : width(screenWidth);
        int width = frameWidth - 2 * inset;
        int height = count * buttonHeight;
        int frameHeight = height + strip + 2 * inset;
        int frameY = immersive ? immersiveTop(unit, extraTop) : bottom + inset - frameHeight;
        int origin = frameX + inset, top = frameY + inset;
        // Added first so the group is drawn beneath the toggles; its own bounds are only the arrow strip.
        buttons.add(new MahjongButton(origin, top + height, width, strip,
            Component.translatable(expanded ? "ui.mchjong.automation_hide" : "ui.mchjong.automation_show"),
            ignored -> { expanded = !expanded; rebuild.run(); }) {
                @Override protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
                    MahjongUi.groove(graphics, frameX, frameY, frameWidth, frameHeight);
                    // The arrow is one more cell of the column, lit like the toggles above it.
                    boolean lit = isHovered() || isFocused();
                    if (lit) graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), MahjongUi.HOVER);
                    int arrowWidth = Math.round(4 * unit), arrowHeight = Math.round(7 * unit);
                    MahjongUi.icon(graphics, expanded ? "arrow_left" : "arrow_right", getX() + (getWidth() - arrowWidth + 1) / 2,
                        getY() + (getHeight() - arrowHeight) / 2, arrowWidth, arrowHeight, MahjongUi.MUTED);
                }
            });
        for (int index = 0; index < choices.size(); index++) {
            var choice = choices.get(index);
            String key = choice.key();
            boolean enabled = choice.enabled();
            var label = Component.translatable("settings.mchjong.toggle", Component.translatable(key),
                Component.translatable(enabled ? "options.on" : "options.off"));
            var button = new MahjongButton(origin,
                top + index * buttonHeight, width, buttonHeight, label, ignored -> {
                if (pending || !available()) return;
                if (!choice.local()) pending = true;
                choice.send().run();
                rebuild.run();
            }) {
                @Override protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
                    var font = Minecraft.getInstance().font;
                    // Plain captions in the groove: on is bright green, off is muted, and the pointer lights the cell.
                    if (active && (isHovered() || isFocused())) graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), MahjongUi.HOVER);
                    int color = !active ? MahjongUi.DISABLED : enabled ? MahjongUi.POSITIVE : MahjongUi.MUTED;
                    boolean shadow = true;
                    var caption = Component.translatable(expanded ? key : key + ".short");
                    float scale = unit;
                    int captionWidth = (int) ((getWidth() - 6 * unit) / scale);
                    // Centered on the cell's middle; the font's trailing spacing column is left out of the width.
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(getX() + getWidth() / 2f, getY() + getHeight() / 2f);
                    graphics.pose().scale(scale, scale);
                    var lines = expanded ? font.split(caption, captionWidth) : List.of(caption.getVisualOrderText());
                    // Expanded cells show only the setting name with color for on/off, so the full toggle with its state stays in the tooltip.
                    int count = Math.min(2, lines.size());
                    for (int line = 0; line < count; line++) {
                        graphics.pose().pushMatrix();
                        graphics.pose().translate(-(font.width(lines.get(line)) - 1) / 2f, 0);
                        graphics.text(font, lines.get(line), 0, -count * font.lineHeight / 2 + line * font.lineHeight + 1, color, shadow);
                        graphics.pose().popMatrix();
                    }
                    graphics.pose().popMatrix();
                }
            }.selected(enabled);
            button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                TableKeyMappings.withShortcut(label, TableKeyMappings.automationMapping(key))));
            button.active = !pending;
            buttons.add(button);
        }
        return buttons;
    }
}
