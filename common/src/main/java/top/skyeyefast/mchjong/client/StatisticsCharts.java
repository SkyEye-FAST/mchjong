package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;

/** Pixel charts for the profile, drawn with fills so they stay crisp at every interface scale. */
final class StatisticsCharts {
    private StatisticsCharts() {}

    /** A two-pixel line between two points, stepped pixel by pixel. */
    static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, error = dx + dy;
        while (true) {
            g.fill(x0, y0, x0 + 2, y0 + 2, color);
            if (x0 == x1 && y0 == y1) return;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x0 += sx; }
            if (twice <= dx) { error += dx; y0 += sy; }
        }
    }

    /**
     * Placement history from oldest (left) to newest (right); first place is the top row. Each match is a dot in its
     * rank color; {@code reveal} from 0 to 1 draws the line progressively.
     */
    static void trend(GuiGraphics g, List<PlayerStatistics.Placement> placements, int players, int x, int y, int width,
                      int height, float reveal) {
        for (int rank = 1; rank <= players; rank++) {
            int rowY = y + rowY(rank, players, height);
            g.fill(x, rowY, x + width, rowY + 1, MahjongUi.fade(MahjongUi.EDGE, 0.6f));
        }
        if (placements.isEmpty()) return;
        int count = placements.size(), shown = Math.max(1, Math.round(count * net.minecraft.util.Mth.clamp(reveal, 0f, 1f)));
        int step = count == 1 ? 0 : (width - 6) / (count - 1);
        int previousX = -1, previousY = -1;
        for (int i = 0; i < shown; i++) {
            var placement = placements.get(i);
            int px = x + 2 + i * step, py = y + rowY(net.minecraft.util.Mth.clamp(placement.rank(), 1, players), players, height) - 1;
            if (previousX >= 0) line(g, previousX, previousY, px, py, MahjongUi.fade(MahjongUi.ACCENT, 0.8f));
            previousX = px; previousY = py;
        }
        for (int i = 0; i < shown; i++) {
            var placement = placements.get(i);
            int px = x + 2 + i * step, py = y + rowY(net.minecraft.util.Mth.clamp(placement.rank(), 1, players), players, height) - 1;
            g.fill(px - 1, py - 1, px + 3, py + 3, MahjongUi.INPUT);
            g.fill(px, py, px + 2, py + 2, MahjongUi.rankColor(placement.rank()));
        }
    }

    private static int rowY(int rank, int players, int height) {
        return players <= 1 ? height / 2 : 3 + (rank - 1) * (height - 6) / (players - 1);
    }

    /**
     * A ring split into two parts: {@code share} of it, clockwise from the top, in {@code first}; the rest in
     * {@code second}. The ring is drawn one pixel row at a time.
     */
    static void donut(GuiGraphics g, int cx, int cy, int radius, int thickness, double share, int first, int second, float reveal) {
        double split = net.minecraft.util.Mth.clamp(share, 0.0, 1.0) * Math.PI * 2, end = Math.PI * 2 * net.minecraft.util.Mth.clamp(reveal, 0f, 1f);
        int inner = radius - thickness;
        for (int dy = -radius; dy < radius; dy++) {
            int runStart = 0, runColor = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int color = 0;
                if (dx < radius) {
                    double px = dx + 0.5, py = dy + 0.5, distance = Math.sqrt(px * px + py * py);
                    double angle = Math.atan2(px, -py);
                    if (angle < 0) angle += Math.PI * 2;
                    if (distance <= radius && distance >= inner && angle <= end) color = angle < split ? first : second;
                }
                if (color != runColor) {
                    if (runColor != 0) g.fill(cx + runStart, cy + dy, cx + dx, cy + dy + 1, runColor);
                    runStart = dx; runColor = color;
                }
            }
        }
    }
}
