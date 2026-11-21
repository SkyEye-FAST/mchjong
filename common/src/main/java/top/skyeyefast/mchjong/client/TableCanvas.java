package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphics;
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

    void begin(GuiGraphics graphics) {
        if (!immersive) return;
        graphics.fill(0, 0, screenWidth, screenHeight, 0xff000000);
        graphics.pose().pushPose();
        graphics.pose().translate(x(), y(), 0);
        graphics.pose().scale((float) scale(), (float) scale(), 1);
    }

    void end(GuiGraphics graphics) { if (immersive) graphics.pose().popPose(); }

    /**
     * Interface units per canvas pixel: about one GUI pixel each, as in the seated view, so buttons, plates and the
     * settlement keep their size across views. Seated it is 1.
     */
    static int interfaceScale(boolean immersive) {
        if (!immersive) return 1;
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        // Without a window, as in layout tests, keep the reference scale of 2.
        if (minecraft == null) return 2;
        var window = minecraft.getWindow();
        double scale = Math.min(window.getGuiScaledWidth() / (double) WIDTH, window.getGuiScaledHeight() / (double) HEIGHT);
        return scale <= 0 ? 2 : Math.max(1, (int) Math.round(1 / scale));
    }

    /** Immersive seat size in interface units: a square portrait above a strip with the name. */
    static final int SEAT_WIDTH = 52, PORTRAIT = 26, NAME_STRIP = 9;

    /**
     * Where a seat's portrait and name stand on the canvas, by side relative to the viewpoint. Each keeps beside its
     * owner's hand on the zoomed table and clear of the corners where melds collect: the opposite seat, narrower,
     * between the opposite hand and the top-right corner, the side seats outside their hands, and the viewer's above
     * the left end of the own hand.
     */
    static ScreenRectangle card(int side) {
        int unit = interfaceScale(true);
        int width = SEAT_WIDTH * unit, height = (PORTRAIT + 2 + NAME_STRIP) * unit;
        return switch (side) {
            case 1 -> new ScreenRectangle(WIDTH - 4 * unit - width, 30 * unit, width, height);
            case 3 -> new ScreenRectangle(4 * unit, 162, width, height);
            case 2 -> new ScreenRectangle(856, 4 * unit, 36 * unit, height);
            default -> new ScreenRectangle(200, 632 - height, width, height);
        };
    }

    /** The right edge of the left column holding the quick toggles; the own hand starts past it. */
    static int toggleColumnRight() { return 26 * interfaceScale(true); }
}
