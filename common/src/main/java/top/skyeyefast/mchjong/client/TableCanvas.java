package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;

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

    void begin(GuiGraphicsExtractor graphics) {
        if (!immersive) return;
        graphics.fill(0, 0, screenWidth, screenHeight, 0xff000000);
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) x(), (float) y());
        graphics.pose().scale((float) scale(), (float) scale());
    }

    void end(GuiGraphicsExtractor graphics) { if (immersive) graphics.pose().popMatrix(); }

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

    /** Immersive seat size in interface units: a square portrait and a strip with the name. */
    static final int SEAT_WIDTH = 60, PORTRAIT = 16, NAME_STRIP = 10;

    /**
     * Where a seat's portrait and name stand on the canvas, by side relative to the viewpoint. Each keeps beside its
     * owner's hand on the zoomed table and clear of the corners where melds collect: the side seats outside their hands
     * with the name below the portrait, the viewer's above the left end of the own hand, and the opposite seat as
     * {@link #oppositeSeat}.
     */
    static ScreenRectangle card(int side) {
        float unit = interfaceScale(true);
        int width = Math.round(SEAT_WIDTH * unit), height = Math.round((PORTRAIT + 2 + NAME_STRIP) * unit);
        int margin = Math.round(4 * unit);
        return switch (side) {
            case 1 -> new ScreenRectangle(WIDTH - margin - width, Math.round(30 * unit), width, height);
            case 3 -> new ScreenRectangle(margin, 162, width, height);
            // Clear of the Riichi mahjong corner box with the indicators and deposits, and of the toolbar.
            case 2 -> oppositeSeat(Math.round(88 * unit), TableToolbar.left(WIDTH, true) - margin);
            default -> new ScreenRectangle(200, 632 - height, width, height);
        };
    }

    /**
     * The opposite seat as one row centered above the far wall, kept between {@code left} and {@code right} canvas
     * pixels: it shifts toward the left bound where it does not fit, and where it still does not, only the portrait
     * stands against the right bound and the seat's tooltip names the player.
     */
    static ScreenRectangle oppositeSeat(int left, int right) {
        float unit = interfaceScale(true);
        int margin = Math.round(4 * unit), size = Math.round(PORTRAIT * unit);
        int rowWidth = Math.round((PORTRAIT + 2 + SEAT_WIDTH) * unit);
        int x = Math.max(left, Math.min((WIDTH - rowWidth) / 2, right - rowWidth));
        if (x + rowWidth <= right) return new ScreenRectangle(x, margin, rowWidth, size);
        return new ScreenRectangle(Math.max(left, right - size), margin, size, size);
    }

    /** The right edge of the left column holding the quick toggles; the own hand starts past it. */
    static int toggleColumnRight() { return units(26, true); }
}
