package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import top.skyeyefast.mchjong.engine.VariantApi;

/**
 * A tile-shaped button with native focus, keyboard activation, sound, tooltip and narration. Buttons that belong to a
 * group of choices show the chosen one face up and lifted and the others face down; option buttons are rows of a list.
 * The tooltip is the one a caller sets; without one, the button offers its label only while the label is not fully
 * visible, so a readable caption is never repeated.
 */
@VariantApi
public class MahjongButton extends Button {
    static final int CAPTION_PADDING = 8;
    static final int CHECK_PAD = 2, CHECK_OVERHEAD = CHECK_PAD + 10 + 4 + CHECK_PAD;

    private boolean choice;
    private boolean selected;
    private boolean primary;
    private boolean danger;
    private boolean navigation;
    private boolean dropdown;
    private boolean dropdownOpen;
    private Component shortCaption;
    private Component optionLabel;
    private Component optionValue;
    private Component checkLabel;
    private Component narration;
    private Boolean checked;
    private float textScale = 1;
    private Tooltip labelTooltip, explicitTooltip;
    private boolean tooltipSet, captionFits;

    public MahjongButton(int x, int y, int width, int height, Component message, OnPress action) {
        super(x, y, width, height, message, action, DEFAULT_NARRATION);
        labelTooltip = Tooltip.create(message);
        // A rebuilt screen creates its buttons again; without this, a hovered tooltip skips its first frame and flickers.
        setTooltipDelay(java.time.Duration.ofMillis(-1));
        refreshTooltip();
    }

    /** Sets the tooltip shown instead of the label; {@code null} shows none. */
    @Override public void setTooltip(Tooltip tooltip) {
        tooltipSet = true;
        explicitTooltip = tooltip;
        refreshTooltip();
    }

    /** Restores the automatic tooltip shown only while the label or value is truncated. */
    void clearTooltip() {
        if (!tooltipSet) return;
        tooltipSet = false;
        explicitTooltip = null;
        refreshTooltip();
    }

    /**
     * Reports whether the whole label is visible. Buttons that draw their own caption call this from their rendering;
     * until then the label is assumed hidden, as on icon buttons.
     */
    protected final void captionFits(boolean fits) {
        if (captionFits == fits) return;
        captionFits = fits;
        refreshTooltip();
    }

    Tooltip activeTooltip() {
        return tooltipSet ? explicitTooltip : captionFits ? null : labelTooltip;
    }

    private void refreshTooltip() {
        super.setTooltip(activeTooltip());
    }

    /** Makes this button one of a group of choices; the chosen one is turned face up. */
    public MahjongButton selected(boolean value) { choice = true; selected = value; return this; }
    /** The one primary action of a screen, in lacquer red. */
    public MahjongButton primary() { primary = true; return this; }
    /** A destructive action such as dissolving a room: red ink on ivory. */
    public MahjongButton danger() { danger = true; return this; }
    /** Left-aligned caption, for entries of a list such as the rules of a lobby. */
    public MahjongButton navigation() { navigation = true; return this; }
    /** Marks a button that opens a list of choices with the dropdown triangle. */
    public MahjongButton dropdown() { dropdown = true; return this; }
    /** Turns the dropdown triangle upward while its menu is open. */
    void dropdownOpen(boolean value) { dropdownOpen = value; }
    /** Whether this is a row of a list with a label and a value rather than a tile. */
    boolean optionRow() { return optionLabel != null; }
    public MahjongButton shortCaption(Component value) { shortCaption = value; return this; }
    public MahjongButton option(Component label, Component value) { optionLabel = label; optionValue = value; return this; }
    public MahjongButton checked(boolean value) { checked = value; return this; }
    /**
     * Renders this button as a compact check item: a ten-pixel checkbox at the left followed four pixels later by
     * {@code label}, vertically centered, with no underline when idle and the option-row hover and focus chrome when
     * active. The button's message remains the narration text; when the item is narrower than
     * {@link #checkWidth(Font, Component)}, {@code label} is truncated and offered in full as the automatic tooltip.
     */
    MahjongButton check(Component label, boolean value) {
        checkLabel = label;
        checked = value;
        labelTooltip = Tooltip.create(label);
        refreshTooltip();
        return this;
    }
    /** Natural width in GUI pixels of a compact check item displaying {@code label}, including checkbox, gap and padding. */
    static int checkWidth(Font font, Component label) { return CHECK_OVERHEAD + font.width(label); }
    /** Sets the message narrated for this button instead of its visible caption without changing the caption or tooltip. */
    MahjongButton narration(Component value) { narration = value; return this; }
    public MahjongButton textScale(float value) { textScale = value; return this; }

    protected final MahjongUi.Style style() {
        if (choice) return selected ? (active ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED)
            : (active ? MahjongUi.Style.DOWN : MahjongUi.Style.DOWN_DISABLED);
        if (!active) return MahjongUi.Style.DISABLED;
        if (primary) return MahjongUi.Style.PRIMARY;
        return danger ? MahjongUi.Style.DANGER : MahjongUi.Style.TILE;
    }

    protected final boolean lifted() { return choice && selected; }

    @Override protected MutableComponent createNarrationMessage() {
        return narration != null ? wrapDefaultNarrationMessage(narration) : super.createNarrationMessage();
    }

    @Override public void setMessage(Component message) {
        super.setMessage(message);
        labelTooltip = Tooltip.create(checkLabel != null ? checkLabel : message);
        refreshTooltip();
    }

    @Override protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (alpha <= 0.03f) return;
        renderSurface(g);
        var font = Minecraft.getInstance().font;
        if (checkLabel != null) {
            int color = active ? MahjongUi.TEXT : MahjongUi.DISABLED;
            int available = Math.max(0, width - CHECK_OVERHEAD);
            captionFits(font.width(checkLabel) <= available);
            checkbox(g, getX() + CHECK_PAD, getY() + (height - 10) / 2, Boolean.TRUE.equals(checked), active);
            MahjongUi.text(g, font, checkLabel, getX() + CHECK_PAD + 14, getY() + (height - 8) / 2, available, color, false, true);
            return;
        }
        if (optionLabel != null) {
            int color = active ? MahjongUi.TEXT : MahjongUi.DISABLED;
            int mark = dropdown ? 14 : 0;
            int valueWidth = checked != null ? 12 : Math.min(width / 2, font.width(optionValue));
            captionFits(font.width(optionLabel) <= width - valueWidth - 24 - mark
                && (checked != null || font.width(optionValue) <= valueWidth));
            MahjongUi.text(g, font, optionLabel, getX() + 8, getY() + (height - 8) / 2, width - valueWidth - 24 - mark, color, false, true);
            if (checked != null) {
                int cx = getX() + width - 18, cy = getY() + (height - 10) / 2;
                checkbox(g, cx, cy, checked, active);
            } else {
                int valueColor = active ? (isHovered() || isFocused() || dropdownOpen ? MahjongUi.TEXT : MahjongUi.MUTED) : MahjongUi.DISABLED;
                MahjongUi.text(g, font, optionValue, getX() + width - valueWidth - 8 - mark, getY() + (height - 8) / 2,
                    valueWidth, valueColor, false, true);
                if (dropdown) MahjongUi.dropdown(g, getX() + width - 17, getY() + (height - 5) / 2, valueColor, dropdownOpen);
            }
            return;
        }
        var style = style();
        int captionY = MahjongUi.faceCenter(getY(), height, lifted());
        int mark = dropdown ? 16 : 0;
        if (dropdown) MahjongUi.dropdown(g, getX() + width - 17, captionY + 2, MahjongUi.fade(style.caption(), alpha), dropdownOpen);
        if (navigation) {
            int available = width - 16 - mark;
            captionFits(font.width(getMessage()) <= available);
            MahjongUi.text(g, font, caption(available), getX() + 8, captionY, available, MahjongUi.fade(style.caption(), alpha), false, style.shadow());
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(getX() + (width - mark) / 2f, captionY + 4);
        g.pose().scale(textScale, textScale);
        int captionWidth = (int) ((width - CAPTION_PADDING - mark) / textScale);
        captionFits(font.width(getMessage()) <= captionWidth);
        MahjongUi.text(g, font, caption(captionWidth), -captionWidth / 2, -4, captionWidth, MahjongUi.fade(style.caption(), alpha), true, style.shadow());
        g.pose().popMatrix();
    }

    /** A ten-pixel box: a groove when off, a bone square with an ink check when on. */
    static void checkbox(GuiGraphicsExtractor g, int x, int y, boolean on, boolean active) {
        if (!on) {
            MahjongUi.groove(g, x, y, 10, 10);
            return;
        }
        MahjongUi.face(g, x, y, 10, 10, active ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED);
        MahjongUi.icon(g, "check", x + 1, y + 2, 7, 6, active ? MahjongUi.INK : MahjongUi.DISABLED);
    }

    private Component caption(int available) {
        return shortCaption != null && Minecraft.getInstance().font.width(getMessage()) > available ? shortCaption : getMessage();
    }

    protected final void renderSurface(GuiGraphicsExtractor g) {
        if (optionLabel != null || checkLabel != null) {
            boolean lit = active && (isHovered() || isFocused());
            if (lit) {
                g.fill(getX(), getY(), getX() + width, getY() + height, MahjongUi.HOVER);
                g.outline(getX(), getY(), width, height,
                    isFocused() ? MahjongUi.BRASS : MahjongUi.mix(MahjongUi.HOVER, 0xffffffff, 0.14f));
            } else if (optionLabel != null) {
                g.fill(getX() + 4, getY() + height - 1, getX() + width - 4, getY() + height, MahjongUi.INPUT);
            }
            return;
        }
        MahjongUi.tile(g, getX(), getY(), width, height, style(), lifted(), active && isHovered(), active && isFocused(), alpha);
    }

    public static Factory create(Component message, OnPress action) { return new Factory(message, action); }

    public static final class Factory {
        private final Component message;
        private final OnPress action;
        private int x, y, width = 150, height = 20;
        private Tooltip tooltip;
        private Factory(Component message, OnPress action) { this.message = message; this.action = action; }
        public Factory bounds(int x, int y, int width, int height) {
            this.x = x; this.y = y; this.width = width; this.height = height;
            return this;
        }
        public Factory tooltip(Tooltip tooltip) { this.tooltip = tooltip; return this; }
        public MahjongButton build() {
            var button = new MahjongButton(x, y, width, height, message, action);
            if (tooltip != null) button.setTooltip(tooltip);
            return button;
        }
    }
}
