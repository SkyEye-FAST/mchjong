package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** The recipient's own hand, using the same tile identities, artwork and decisions as the world. */
final class TableHand {
    record Point(int x, int y) {}
    private final List<Integer> tiles;
    private final int left, y, tileWidth, tileHeight, gap, span;
    private final List<top.skyeyefast.mchjong.engine.Meld> melds;
    private final int right, owner;
    private final boolean perspective;
    private final boolean chinesePublicArea;
    private final top.skyeyefast.mchjong.engine.MahjongVariant variant;

    TableHand(RiichiView.Seat player, int owner, int width, int height, int maxTileWidth) {
        this(player, owner, width, height, maxTileWidth, false);
    }

    TableHand(RiichiView.Seat player, int owner, int width, int height, int maxTileWidth, boolean perspective) {
        this(player.hand(), player.drawn(), player.melds(), 0, owner, width, height, maxTileWidth, perspective, top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI);
    }

    TableHand(List<Integer> tiles, int drawn, List<top.skyeyefast.mchjong.engine.Meld> melds, int flowers,
              int owner, int width, int height, int maxTileWidth, boolean perspective, top.skyeyefast.mchjong.engine.MahjongVariant variant) {
        this.owner = owner; this.variant = variant;
        this.melds = melds;
        this.perspective = perspective;
        right = width - (perspective ? 24 : 8);
        this.tiles = tiles;
        // Immersive, the hand stays centered as on the rail, never reaching the quick toggles on the left edge.
        int reserved = perspective ? TableCanvas.toggleColumnRight() + 12 : 0;
        var definition = ClientVariantDefinitions.get(variant);
        chinesePublicArea = definition.usesChinesePublicArea();
        int slots = Math.max(definition.concealedHandSize() + 1, tiles.size()) + (perspective ? 2 : 0);
        tileWidth = Math.max(1, Math.min(maxTileWidth, (perspective ? right - reserved : width - 36) / slots));
        tileHeight = Math.round(tileWidth * TileDimensions.of(variant).ratio());
        gap = drawn == Tile.ABSENT || tiles.isEmpty() || tiles.getLast() != drawn ? 0 : Math.max(18, tileWidth / 2);
        span = tiles.size() * tileWidth + gap;
        // Chinese public tiles occupy the board; the foreground hand stays centered.
        int railLeft = (width - Math.max(14, tiles.size()) * tileWidth - Math.max(18, tileWidth / 2)) / 2;
        y = height - (perspective ? 15 : 20) - tileHeight;
        int centered = Math.max(reserved, (width - span) / 2);
        if (perspective) railLeft = Math.max(reserved, railLeft);
        left = !chinesePublicArea ? railLeft
            : perspective ? TableImmersiveTable.foregroundLeft(melds, flowers, tiles.size(), gap > 0, owner,
                variant, centered, span, y - Math.max(12, tileWidth / 5) - 2) : centered;
    }

    int top() { return y - (perspective ? Math.max(12, tileWidth / 5) + 2 : 7); }
    int centerX() { return left + span / 2; }
    int tileWidth() { return tileWidth; }
    int span() { return span; }
    TileDimensions dimensions() { return TileDimensions.of(variant); }

    int centerX(int tile) {
        int index = tiles.indexOf(tile);
        return index < 0 ? -1 : x(index) + tileWidth / 2;
    }

    Point point(int tile) {
        return point(tile, Tile.ABSENT, Tile.ABSENT);
    }

    Point point(int tile, int selected, int hovered) {
        int index = tiles.indexOf(tile);
        if (index < 0) return null;
        return new Point(x(index) + tileWidth / 2, y(index, tile, selected, hovered) + tileHeight / 2);
    }

    private int x(int index) { return left + index * tileWidth + (gap > 0 && index == tiles.size() - 1 ? gap : 0); }
    private int y(int index, int tile, int selected, int hovered) {
        int lift = tile == selected ? Math.max(10, tileWidth / 5)
            : tile == hovered ? Math.max(5, tileWidth / 10) : 0;
        return y - lift;
    }

    boolean contains(double px, double py) {
        int depth = perspective ? Math.max(2, tileWidth / 8) : 0;
        return px >= left - 5 && px < left + span + 5 && py >= top()
            && py < y + tileHeight + depth + 5;
    }

    int pick(double px, double py, int selected) {
        int depth = perspective ? Math.max(2, tileWidth / 8) : 0;
        for (int i = tiles.size() - 1; i >= 0; i--) {
            int tile = tiles.get(i), x = x(i), top = y(i, tile, selected, Tile.ABSENT);
            if (tile >= 0 && px >= x && px < x + tileWidth && py >= top && py < top + tileHeight + depth) return tile;
        }
        return Tile.ABSENT;
    }

    void render(GuiGraphicsExtractor graphics, int selected, int hovered, IntUnaryOperator highlight, TileFacePreset preset) {
        render(graphics, selected, hovered, highlight, Tile.ABSENT, preset, TileMaterial.BONE, null, TileBackPresets.DEFAULT, null, null, 0);
    }

    void render(GuiGraphicsExtractor graphics, int selected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileMaterial material, net.minecraft.world.item.DyeColor dye,
                net.minecraft.resources.Identifier backPreset, TableDeal deal, TableBoard.Point source, long now) {
        render(graphics, selected, hovered, highlight, suppressedTile, preset, material, dye, backPreset, deal, source, now, TileMesh::face);
    }
    void render(GuiGraphicsExtractor graphics, int selected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileMaterial material, net.minecraft.world.item.DyeColor dye,
                net.minecraft.resources.Identifier backPreset, TableDeal deal, TableBoard.Point source, long now,
                IntUnaryOperator artwork) {
        if (perspective) {
            int railLeft = Math.max(8, left - 24), railRight = Math.min(right + 8, left + span + 26);
            graphics.fill(railLeft + 8, y + tileHeight + 5, railRight + 10, y + tileHeight + 20, 0x66000000);
            graphics.fill(railLeft, y + tileHeight - 1, railRight, y + tileHeight + 12, 0xff081d20);
            graphics.fill(railLeft + 3, y + tileHeight - 1, railRight - 3, y + tileHeight + 3, 0xff31575a);
            graphics.fill(railLeft + 4, y + tileHeight - 2, railRight - 4, y + tileHeight - 1, 0xff638083);
        }
        for (int i = 0; i < tiles.size(); i++) {
            int tile = tiles.get(i), top = y(i, tile, selected, hovered), color = highlight.applyAsInt(tile);
            double fraction = deal == null ? 1 : deal.dealProgress(owner, i, now);
            if (fraction < 1 && source != null) {
                if (fraction <= 0) continue;
                double progress = ImmersiveMotion.smooth(fraction);
                int movingWidth = (int) Math.round(20 + (tileWidth - 20) * progress);
                int movingHeight = Math.round(movingWidth * TileDimensions.of(variant).ratio());
                int movingX = (int) Math.round(source.x() + (x(i) + tileWidth / 2.0 - source.x()) * progress);
                int movingY = (int) Math.round(source.y() + (top + tileHeight / 2.0 - source.y()) * progress
                    - Math.sin(Math.PI * fraction) * 22);
                TileGui.tileArtwork(graphics, tile, movingX - movingWidth / 2, movingY - movingHeight / 2, movingWidth,
                    fraction < .45, false, false, false, Math.max(2, movingWidth / 8), preset, material, dye, backPreset, artwork, TileDimensions.of(variant));
                continue;
            }
            if (tile != suppressedTile) {
                TileGui.tileArtwork(graphics, tile, x(i), top, tileWidth, tile < 0, false, false, false,
                    perspective ? Math.max(2, tileWidth / 8) : 0, preset, material, dye, backPreset, artwork, TileDimensions.of(variant));
                if (color != 0) graphics.outline(x(i), top, tileWidth, tileHeight, color);
            }
        }
        if (perspective || chinesePublicArea) return;
        int meldTileWidth = tileWidth;
        int meldAvailable = right - left - span - 8;
        while (meldTileWidth > 2 && meldWidth(meldTileWidth) > meldAvailable) meldTileWidth--;
        int meldX = right;
        int meldHeight = Math.round(meldTileWidth * TileDimensions.of(variant).ratio());
        int meldY = y + tileHeight - meldHeight;
        for (var meld : melds) {
            meldX -= TileGui.meldWidth(MeldLayout.of(meld, owner, variant, true), meldTileWidth);
            TileGui.meldArtwork(graphics, MeldLayout.of(meld, owner, variant, true), meldX, meldY, meldTileWidth, 0, preset, material, dye, backPreset, artwork);
        }
    }

    private int meldWidth(int width) { return melds.stream().mapToInt(meld -> TileGui.meldWidth(MeldLayout.of(meld, owner, variant, true), width)).sum(); }
}
