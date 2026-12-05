package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiHandAnalyzer;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** The waits and ready labels shared by the table reveal and the draw's hand page. */
final class RiichiDrawReveal {
    private RiichiDrawReveal() {}

    static List<Integer> waits(boolean ready, List<Integer> hand, List<Meld> melds, boolean sanma) {
        if (!ready || hand.stream().anyMatch(tile -> tile < 0)) return List.of();
        return RiichiHandAnalyzer.waits(hand, melds).stream().filter(kind -> !sanma || kind == 0 || kind >= 8)
            .map(kind -> Tile.id(kind, 0, false)).toList();
    }

    static MutableComponent status(boolean ready) {
        return Component.translatable(ready ? "ui.mchjong.tenpai" : "ui.mchjong.noten");
    }

    static int color(boolean ready) { return ready ? MahjongUi.POSITIVE : MahjongUi.MUTED; }

    static void render(GuiGraphics graphics, List<Integer> waits, int centerX, int handTop,
                       int width, int height, float scale, List<ScreenRectangle> occupied,
                       TileFacePreset preset, TileMaterial material, DyeColor dye, ResourceLocation backPreset) {
        var dimensions = TileDimensions.SMALL;
        int tile = 12, depth = 2, padding = 3;
        int rowWidth = Math.round((2 * padding + waits.size() * tile) * scale);
        int rowHeight = Math.round((2 * padding + Math.round(tile * dimensions.ratio()) + depth) * scale);
        int gap = Math.round(3 * scale);
        var bounds = place(centerX - rowWidth / 2, handTop - rowHeight - gap, rowWidth, rowHeight, width, height, gap, occupied);
        if (bounds == null) return;
        occupied.add(bounds);
        graphics.pose().pushPose();
        graphics.pose().translate(bounds.left(), bounds.top(), 0);
        graphics.pose().scale(scale, scale, 1);
        MahjongUi.groove(graphics, 0, 0, 2 * padding + waits.size() * tile, 2 * padding + Math.round(tile * dimensions.ratio()) + depth);
        for (int i = 0; i < waits.size(); i++)
            TileGui.tileArtwork(graphics, waits.get(i), padding + i * tile, padding, tile, false, false, false, false,
                depth, preset, material, dye, backPreset, TileMesh::face, dimensions);
        graphics.pose().popPose();
    }

    /** Move the centered row only as far as needed to clear nearby controls, cards and other hand rows. */
    private static ScreenRectangle place(int x, int y, int width, int height, int canvasWidth, int canvasHeight, int gap,
                                         List<ScreenRectangle> occupied) {
        int maxX = canvasWidth - gap - width, maxY = canvasHeight - gap - height;
        if (maxX < gap || maxY < gap) return null;
        var xs = new ArrayList<Integer>();
        var ys = new ArrayList<Integer>();
        xs.add(net.minecraft.util.Mth.clamp(x, gap, maxX));
        ys.add(net.minecraft.util.Mth.clamp(y, gap, maxY));
        for (var obstacle : occupied) {
            xs.add(net.minecraft.util.Mth.clamp(obstacle.left() - gap - width, gap, maxX));
            xs.add(net.minecraft.util.Mth.clamp(obstacle.right() + gap, gap, maxX));
            ys.add(net.minecraft.util.Mth.clamp(obstacle.top() - gap - height, gap, maxY));
            ys.add(net.minecraft.util.Mth.clamp(obstacle.bottom() + gap, gap, maxY));
        }
        ScreenRectangle best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (int top : ys) for (int left : xs) {
            double dx = (double) left - x, dy = (double) top - y;
            double cost = dx * dx + dy * dy;
            if (cost >= distance || occupied.stream().anyMatch(obstacle ->
                left < obstacle.right() + gap && left + width + gap > obstacle.left()
                    && top < obstacle.bottom() + gap && top + height + gap > obstacle.top())) continue;
            best = new ScreenRectangle(left, top, width, height);
            if (cost == 0) return best;
            distance = cost;
        }
        return best;
    }
}
