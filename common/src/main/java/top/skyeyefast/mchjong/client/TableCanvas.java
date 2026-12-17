package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner;
import net.minecraft.network.chat.Component;

/** The single immersive layout and its reversible, uniformly letterboxed screen transform. */
public record TableCanvas(int screenWidth, int screenHeight, boolean immersive) {
    public static final int WIDTH = 1280;
    public static final int HEIGHT = 800;

    int width() { return immersive ? WIDTH : screenWidth; }
    int height() { return immersive ? HEIGHT : screenHeight; }
    double scale() { return immersive ? Math.min(screenWidth / (double) WIDTH, screenHeight / (double) HEIGHT) : 1; }
    double x() { return (screenWidth - width() * scale()) / 2; }
    double y() { return (screenHeight - height() * scale()) / 2; }
    double localX(double x) { return (x - x()) / scale(); }
    double localY(double y) { return (y - y()) / scale(); }
    boolean contains(double x, double y) {
        return scale() > 0 && x >= x() && x < x() + width() * scale()
            && y >= y() && y < y() + height() * scale();
    }

    void begin(GuiGraphics graphics) {
        if (!immersive) return;
        graphics.fill(0, 0, screenWidth, screenHeight, 0xff000000);
        graphics.pose().pushPose();
        graphics.pose().translate(x(), y(), 0);
        graphics.pose().scale((float) scale(), (float) scale(), 1);
    }

    void end(GuiGraphics graphics) { if (immersive) graphics.pose().popPose(); }

    /** Maps a rectangle in scaled canvas space to real GUI screen coordinates for deferred tooltips. */
    ScreenRectangle screenRectangle(ScreenRectangle local, double extraScale) {
        if (!immersive) return local;
        double factor = scale() * extraScale;
        int left = (int) Math.round(x() + local.left() * factor);
        int top = (int) Math.round(y() + local.top() * factor);
        int right = (int) Math.round(x() + local.right() * factor);
        int bottom = (int) Math.round(y() + local.bottom() * factor);
        return new ScreenRectangle(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    /** Rebuilds widget-anchored tooltip positioners with screen-space bounds so tooltips stay beside their controls. */
    ClientTooltipPositioner tooltipPositioner(ClientTooltipPositioner positioner, Screen screen,
                                              double localMouseX, double localMouseY, double extraScale, boolean focused) {
        if (!immersive) return positioner;
        if (positioner instanceof BelowOrAboveWidgetTooltipPositioner) {
            var widget = focusedWidget(screen);
            return widget == null ? positioner : new BelowOrAboveWidgetTooltipPositioner(anchor(screenRectangle(widget.getRectangle(), extraScale)));
        }
        if (positioner instanceof MenuTooltipPositioner) {
            var widget = hoveredWidget(screen, localMouseX, localMouseY, focused);
            return widget == null ? positioner : new MenuTooltipPositioner(anchor(screenRectangle(widget.getRectangle(), extraScale)));
        }
        return positioner;
    }

    private static AbstractWidget anchor(ScreenRectangle bounds) {
        return new AbstractWidget(bounds.left(), bounds.top(), bounds.width(), bounds.height(), Component.empty()) {
            @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
            @Override protected void updateWidgetNarration(NarrationElementOutput narration) {}
        };
    }

    private static AbstractWidget focusedWidget(ContainerEventHandler container) {
        var child = container.getFocused();
        while (child instanceof ContainerEventHandler nested && nested.getFocused() != null) child = nested.getFocused();
        return child instanceof AbstractWidget widget ? widget : null;
    }

    private static AbstractWidget hoveredWidget(ContainerEventHandler container, double mouseX, double mouseY, boolean preferFocused) {
        if (preferFocused) {
            var focused = focusedWidget(container);
            if (focused != null && isUnderPointer(focused, mouseX, mouseY)) return focused;
        }
        return findHoveredWidget(container, mouseX, mouseY);
    }

    private static AbstractWidget findHoveredWidget(ContainerEventHandler container, double mouseX, double mouseY) {
        for (var child : container.children()) {
            if (child instanceof AbstractWidget widget && isUnderPointer(widget, mouseX, mouseY)) return widget;
            if (child instanceof ContainerEventHandler nested) {
                var found = findHoveredWidget(nested, mouseX, mouseY);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isUnderPointer(AbstractWidget widget, double mouseX, double mouseY) {
        return widget.visible && widget.isHovered()
            && mouseX >= widget.getX() && mouseX < widget.getX() + widget.getWidth()
            && mouseY >= widget.getY() && mouseY < widget.getY() + widget.getHeight();
    }

    /**
     * Canvas pixels per interface unit. Immersive, one unit is exactly one GUI pixel, as in the seated view, so
     * buttons, seats and the settlement keep the seated size at every window size instead of jumping between whole
     * canvas pixels. Seated it is 1.
     */
    static float interfaceScale(boolean immersive) {
        if (!immersive) return 1;
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        // Without a window, as in layout tests, keep the reference GUI size of a 1080p screen.
        if (minecraft == null) return WIDTH / 480f;
        var window = minecraft.getWindow();
        double scale = Math.min(window.getGuiScaledWidth() / (double) WIDTH, window.getGuiScaledHeight() / (double) HEIGHT);
        return scale <= 0 ? WIDTH / 480f : (float) (1 / scale);
    }

    /** {@code units} interface units in whole canvas pixels. */
    static int units(float units, boolean immersive) { return Math.round(units * interfaceScale(immersive)); }

    /** Immersive seat size in interface units: a square portrait and a text strip. */
    static final int SEAT_WIDTH = 60, PORTRAIT = 16, NAME_STRIP = 10;
    private static final int VIEWER_SEAT_WIDTH = 104;

    /**
     * Where the portrait and text stand, by side relative to the viewpoint. The side cards stand outside the hands,
     * the viewer's card above the left end of the foreground hand, and the opposite card above the far wall.
     */
    static ScreenRectangle card(int side) {
        float unit = interfaceScale(true);
        int margin = Math.round(4 * unit);
        int portrait = Math.round(PORTRAIT * unit);
        return switch (side) {
            case 1 -> sideSeat(true, Math.round((labelsOnCards() ? 28 : 30) * unit));
            // At the smallest GUI size, the corner box reaches below the usual top of the left portrait.
            case 3 -> sideSeat(false, labelsOnCards() ? Math.max(142, Math.round(44 * unit)) : 162);
            // Clear of the Riichi mahjong corner box with the indicators and deposits, and of the toolbar.
            case 2 -> oppositeSeat(Math.round(88 * unit), TableToolbar.left(WIDTH, true, false) - margin);
            default -> new ScreenRectangle(200, 626 - portrait, rowWidth(), portrait);
        };
    }

    static boolean labelsOnCards() {
        return TableSettings.get().panelText == TableSettings.PanelText.VIEWER;
    }

    static int sideStripHeight() { return (labelsOnCards() ? 2 : 1) * NAME_STRIP; }

    private static int rowWidth() {
        return units(PORTRAIT + 2 + (labelsOnCards() ? VIEWER_SEAT_WIDTH : 90), true);
    }

    /** A side card below the corner controls with the strip kept outside the projected tile rail. */
    static ScreenRectangle sideSeat(boolean right, int top) {
        float unit = interfaceScale(true);
        int margin = Math.round((labelsOnCards() ? 2 : 4) * unit);
        int height = Math.round((PORTRAIT + 2 + sideStripHeight()) * unit);
        int width = labelsOnCards() ? sideSeatWidth(top, height, VIEWER_SEAT_WIDTH, margin) : Math.round(SEAT_WIDTH * unit);
        return new ScreenRectangle(right ? WIDTH - margin - width : margin, top, width, height);
    }

    /** Side card width clamped to the projected clearance outside the side tile rails. */
    static int sideSeatWidth(int top, int height, int maxUnits, int margin) {
        float unit = interfaceScale(true);
        int width = Math.round(maxUnits * unit);
        // Project a clearance line outside the side rails.
        double edgeX = -TableImmersiveTable.meldCorner(0);
        double tileHeight = TileDimensions.LARGE.height() * TableImmersiveTable.WORLD_SCALE;
        var far = TableProjection.project(edgeX, -425, tileHeight);
        var near = TableProjection.project(edgeX, 425, tileHeight);
        float edge = far.x() + (near.x() - far.x()) * (top + height - far.y()) / (near.y() - far.y());
        return net.minecraft.util.Mth.clamp((int) edge - margin - Math.round(unit), Math.round(PORTRAIT * unit), width);
    }

    /**
     * The opposite seat as one row centered above the far wall, kept between {@code left} and {@code right} canvas
     * pixels. The strip in Facing You can use the available width when the full row does not fit.
     */
    static ScreenRectangle oppositeSeat(int left, int right) {
        float unit = interfaceScale(true);
        int margin = Math.round(4 * unit), size = Math.round(PORTRAIT * unit);
        int rowWidth = rowWidth();
        if (labelsOnCards()) rowWidth = Math.min(rowWidth, Math.max(size, right - left));
        int x = Math.max(left, Math.min((WIDTH - rowWidth) / 2, right - rowWidth));
        if (x + rowWidth <= right) return new ScreenRectangle(x, margin, rowWidth, size);
        return new ScreenRectangle(Math.max(left, right - size), margin, size, size);
    }

    /** The right edge of the left column holding the quick toggles; the own hand starts past it. */
    static int toggleColumnRight() { return units(26, true); }
}
