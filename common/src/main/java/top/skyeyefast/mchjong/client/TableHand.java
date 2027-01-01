package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** The recipient's own hand, using the same tile identities, artwork and decisions as the world. */
final class TableHand {
    static final int IMMERSIVE_TILE_WIDTH = 58;
    static final int LIVE_IMMERSIVE_BOTTOM = TableCanvas.HEIGHT - 60;
    private static final int PUBLIC_GAP = 8;
    private static final double NEAR_RAIL = TableImmersiveTable.outerRail(0);
    record Point(int x, int y) {}
    private final List<Integer> tiles;
    private final int left, y, tileWidth, tileHeight, gap, span;
    private final List<MeldLayout> melds;
    private final List<Integer> bonusTiles;
    private final int right, owner, concealedHandSize;
    private final int rowLeft, rowSpan, leftClearance;
    private final int publicHeight;
    private final boolean perspective;
    private final boolean chinesePublicArea;
    private final TileDimensions tileDimensions;

    TableHand(RiichiView.Seat player, int owner, int players, int width, int height, int maxTileWidth, boolean perspective, int leftClearance) {
        this(player.hand(), player.drawn(), player.melds(), player.norths(), owner, players, width, height, maxTileWidth,
            perspective, MahjongVariant.RIICHI, player.exposed(), leftClearance);
    }

    TableHand(List<Integer> tiles, int drawn, List<Meld> melds, List<Integer> bonusTiles,
              int owner, int players, int width, int height, int maxTileWidth, boolean perspective, MahjongVariant variant,
              boolean exposed, int leftClearance) {
        this(tiles, drawn, melds.stream().map(meld -> MeldLayout.onBoard(meld, owner, owner, players, variant, !perspective || exposed)).toList(),
            bonusTiles, owner, width, height, maxTileWidth, perspective,
            TileDimensions.of(variant), ClientVariantDefinitions.get(variant).concealedHandSize(),
            ClientVariantDefinitions.get(variant).usesChinesePublicArea(), leftClearance);
    }

    TableHand(List<Integer> tiles, int drawn, List<MeldLayout> melds, List<Integer> bonusTiles,
              int owner, int width, int height, int maxTileWidth, boolean perspective,
              TileDimensions tileDimensions, int concealedHandSize, boolean chinesePublicArea, int leftClearance) {
        this.owner = owner;
        this.concealedHandSize = concealedHandSize;
        this.tileDimensions = tileDimensions;
        this.melds = List.copyOf(melds);
        this.bonusTiles = bonusTiles;
        this.perspective = perspective;
        this.leftClearance = leftClearance;
        right = width - (perspective ? 24 : 8);
        this.tiles = tiles;
        this.chinesePublicArea = chinesePublicArea;
        int slots = concealedHandSize + 1;
        double publicDepth = perspective ? publicDepth() : 0;
        int faceWidth;
        if (perspective) {
            int reserved = leftClearance + 12;
            // A meld accounts for three concealed tiles, even when it is a quad.
            int capacity = Math.max(tiles.size(), slots - 3 * melds.size());
            int clearance = height - 15 - railTop(width);
            faceWidth = maxTileWidth;
            while (faceWidth > 1 && (rowWidth(capacity, faceWidth) > right - reserved
                || Math.round(faceWidth * dimensions().ratio()) > clearance
                || projectedPublicHeight(faceWidth, publicDepth) > clearance + standingDepth(faceWidth))) faceWidth--;
            rowSpan = rowWidth(capacity, faceWidth);
            rowLeft = Math.max(reserved, (width - rowSpan) / 2);
            left = rowLeft + (chinesePublicArea ? publicWidth(faceWidth) : 0);
        } else {
            faceWidth = Math.max(1, Math.min(maxTileWidth, (width - 36) / Math.max(slots, tiles.size())));
            int handSpan = tiles.size() * faceWidth + (hasDraw(drawn) ? drawGap(faceWidth) : 0);
            left = chinesePublicArea ? Math.max(0, (width - handSpan) / 2)
                : (width - Math.max(14, tiles.size()) * faceWidth - drawGap(faceWidth)) / 2;
            rowLeft = left;
            rowSpan = handSpan;
        }
        tileWidth = faceWidth;
        tileHeight = Math.round(tileWidth * tileDimensions.ratio());
        gap = hasDraw(drawn) ? drawGap(tileWidth) : 0;
        span = tiles.size() * tileWidth + gap;
        y = height - (perspective ? 15 : 20) - tileHeight;
        publicHeight = (int) Math.ceil(projectedPublicHeight(tileWidth, publicDepth));
    }

    private boolean hasDraw(int drawn) {
        return drawn != Tile.ABSENT && !tiles.isEmpty() && tiles.getLast() == drawn;
    }

    private int rowWidth(int capacity, int width) {
        return capacity * width + drawGap(width) + publicWidth(width);
    }

    private int publicWidth(int width) {
        return meldWidth(width) + melds.size() * PUBLIC_GAP
            + (bonusTiles.isEmpty() ? 0 : bonusTiles.size() * width + PUBLIC_GAP);
    }

    private double publicDepth() {
        double depth = bonusTiles.isEmpty() ? 0 : dimensions().ratio();
        for (var meld : melds) for (var part : meld.parts()) {
            var size = meld.dimensions();
            // Both tile orientations share the front edge; the added tile reaches farther back.
            double rear = size.height() / 2.0 - part.z() + (part.sideways() ? size.width() : size.height()) / 2.0;
            depth = Math.max(depth, rear / size.width());
        }
        return depth;
    }

    private double projectedPublicHeight(int width, double depth) {
        if (depth == 0) return 0;
        var size = dimensions();
        return -TableProjection.railY(NEAR_RAIL, -width * depth, width * (double) size.depth() / size.width() + .2);
    }

    /** Upper limit for the immersive foreground rail, including a tile stacked on an added kong. */
    static int railTop(int width) { return TableCanvas.card(0).bottom() * width / TableCanvas.WIDTH + 2; }

    private static int drawGap(int tileWidth) { return Math.max(18, tileWidth / 2); }
    private static int standingDepth(int tileWidth) { return Math.max(2, tileWidth / 8); }
    private static int immersiveLift(int tileWidth) { return Math.max(12, tileWidth / 5) + 2; }

    private int baseline() { return y + tileHeight + standingDepth(tileWidth); }
    int standingTop() { return y - (perspective ? immersiveLift(tileWidth) : 7); }
    int top() { return Math.min(standingTop(), baseline() - publicHeight); }
    int centerX() { return left + span / 2; }
    int tileWidth() { return tileWidth; }
    int leftClearance() { return leftClearance; }
    int concealedHandSize() { return concealedHandSize; }
    TileDimensions dimensions() { return tileDimensions; }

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
    private int y(int index, int tile, java.util.function.IntPredicate isSelected, int hovered) {
        int lift = isSelected.test(tile) ? Math.max(10, tileWidth / 5)
            : tile == hovered ? Math.max(5, tileWidth / 10) : 0;
        return y - lift;
    }

    private int y(int index, int tile, int selected, int hovered) {
        return y(index, tile, value -> value == selected, hovered);
    }

    boolean contains(double px, double py) {
        int depth = perspective ? standingDepth(tileWidth) : 0;
        return px >= left - 5 && px < left + span + 5 && py >= standingTop()
            && py < y + tileHeight + depth + 5;
    }

    int pick(double px, double py, int selected) {
        return pick(px, py, value -> value == selected);
    }

    int pick(double px, double py, java.util.function.IntPredicate isSelected) {
        int depth = perspective ? standingDepth(tileWidth) : 0;
        for (int i = tiles.size() - 1; i >= 0; i--) {
            int tile = tiles.get(i), x = x(i), top = y(i, tile, isSelected, Tile.ABSENT);
            if (tile >= 0 && px >= x && px < x + tileWidth && py >= top && py < top + tileHeight + depth) return tile;
        }
        return Tile.ABSENT;
    }

    int pickMeld(double px, double py) {
        if (!perspective || melds.isEmpty()) return -1;
        int x = chinesePublicArea ? rowLeft : rowLeft + rowSpan;
        double z = -tileWidth * (double) tileDimensions.ratio() / 2;
        double ratio = tileDimensions.ratio();
        double thickness = tileWidth * (double) tileDimensions.depth() / tileDimensions.width();
        int baseline = baseline();
        for (int index = 0; index < melds.size(); index++) {
            var meld = melds.get(index);
            int width = TileGui.meldWidth(meld, tileWidth);
            if (!chinesePublicArea) x -= width;
            double scale = tileWidth / (double) meld.dimensions().width();
            for (var part : meld.parts()) {
                double cx = x + part.x() * scale;
                double cz = z + part.z() * scale;
                double w = part.sideways() ? tileWidth * ratio : tileWidth;
                double d = part.sideways() ? tileWidth : tileWidth * ratio;
                double top = baseline + TableProjection.railY(NEAR_RAIL, cz - d / 2, thickness);
                double bottom = baseline + TableProjection.railY(NEAR_RAIL, cz + d / 2, 0);
                if (px >= cx - w / 2 && px < cx + w / 2 && py >= top && py < bottom) return index;
            }
            x += chinesePublicArea ? width + PUBLIC_GAP : -PUBLIC_GAP;
        }
        return -1;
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
        render(graphics, value -> value == selected, hovered, highlight, suppressedTile,
            preset, material, dye, backPreset, deal, source, now, artwork);
    }

    void render(GuiGraphicsExtractor graphics, int selected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileAppearance appearance, TableDeal deal, TableBoard.Point source, long now) {
        render(graphics, value -> value == selected, hovered, highlight, suppressedTile,
            preset, appearance, deal, source, now, TileMesh::face);
    }

    void render(GuiGraphicsExtractor graphics, int selected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileAppearance appearance, TableDeal deal, TableBoard.Point source, long now,
                IntUnaryOperator artwork) {
        render(graphics, value -> value == selected, hovered, highlight, suppressedTile,
            preset, appearance, deal, source, now, artwork);
    }

    void render(GuiGraphicsExtractor graphics, java.util.function.IntPredicate isSelected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileMaterial material, net.minecraft.world.item.DyeColor dye,
                net.minecraft.resources.Identifier backPreset, TableDeal deal, TableBoard.Point source, long now,
                IntUnaryOperator artwork) {
        render(graphics, isSelected, hovered, highlight, suppressedTile, preset,
            TileAppearance.uniform(material, dye, backPreset), deal, source, now, artwork);
    }

    void render(GuiGraphicsExtractor graphics, java.util.function.IntPredicate isSelected, int hovered, IntUnaryOperator highlight, int suppressedTile,
                TileFacePreset preset, TileAppearance appearance, TableDeal deal, TableBoard.Point source, long now,
                IntUnaryOperator artwork) {
        if (perspective) {
            boolean empty = tiles.isEmpty() && melds.isEmpty() && bonusTiles.isEmpty();
            int railStart = empty ? rowLeft + rowSpan / 2 : rowLeft;
            int railEnd = empty ? railStart : rowLeft + rowSpan;
            int railLeft = Math.max(leftClearance, railStart - 24);
            int railRight = Math.min(right + 8, railEnd + 26);
            graphics.fill(railLeft + 8, y + tileHeight + 5, railRight + 10, y + tileHeight + 20, 0x66000000);
            graphics.fill(railLeft, y + tileHeight - 1, railRight, y + tileHeight + 12, 0xff081d20);
            graphics.fill(railLeft + 3, y + tileHeight - 1, railRight - 3, y + tileHeight + 3, 0xff31575a);
            graphics.fill(railLeft + 4, y + tileHeight - 2, railRight - 4, y + tileHeight - 1, 0xff638083);
        }
        for (int i = 0; i < tiles.size(); i++) {
            int tile = tiles.get(i), top = y(i, tile, isSelected, hovered), color = highlight.applyAsInt(tile);
            double fraction = deal == null ? 1 : deal.dealProgress(owner, i, now);
            if (fraction < 1 && source != null) {
                if (fraction <= 0) continue;
                double progress = ImmersiveMotion.smooth(fraction);
                int movingWidth = (int) Math.round(20 + (tileWidth - 20) * progress);
                int movingHeight = Math.round(movingWidth * tileDimensions.ratio());
                int movingX = (int) Math.round(source.x() + (x(i) + tileWidth / 2.0 - source.x()) * progress);
                int movingY = (int) Math.round(source.y() + (top + tileHeight / 2.0 - source.y()) * progress
                    - Math.sin(Math.PI * fraction) * 22);
                int shown = fraction < .45 ? Tile.HIDDEN : tile;
                TileGui.tileArtwork(graphics, shown, movingX - movingWidth / 2, movingY - movingHeight / 2, movingWidth,
                    fraction < .45, false, false, false, Math.max(2, movingWidth / 8), preset, appearance, artwork, tileDimensions);
                continue;
            }
            if (tile != suppressedTile) {
                TileGui.tileArtwork(graphics, tile, x(i), top, tileWidth, tile < 0, false, false, false,
                    perspective ? standingDepth(tileWidth) : 0, preset, appearance, artwork, tileDimensions);
                if (color != 0) graphics.outline(x(i), top, tileWidth, tileHeight, color);
            }
        }
        if (perspective) {
            renderPublicTiles(graphics, hovered, preset, appearance, artwork);
            return;
        }
        if (chinesePublicArea) return;
        int meldTileWidth = tileWidth;
        int meldAvailable = right - left - span - 8;
        while (meldTileWidth > 2 && meldWidth(meldTileWidth) > meldAvailable) meldTileWidth--;
        int meldX = right;
        int meldHeight = Math.round(meldTileWidth * tileDimensions.ratio());
        int meldY = y + tileHeight - meldHeight;
        for (var meld : melds) {
            meldX -= TileGui.meldWidth(meld, meldTileWidth);
            TileGui.meldArtwork(graphics, meld, meldX, meldY, meldTileWidth, 0, preset, appearance, artwork);
        }
    }

    private void renderPublicTiles(GuiGraphicsExtractor graphics, int hovered, TileFacePreset preset, TileAppearance appearance,
                                   IntUnaryOperator artwork) {
        if (melds.isEmpty() && bonusTiles.isEmpty()) return;
        var mesh = new ImmersiveTable(dimensions());
        mesh.begin(graphics, preset, appearance, artwork);
        var settings = TableSettings.get();
        int x = chinesePublicArea ? rowLeft : rowLeft + rowSpan;
        double z = -tileWidth * (double) dimensions().ratio() / 2;
        for (var meld : melds) {
            int width = TileGui.meldWidth(meld, tileWidth);
            if (!chinesePublicArea) x -= width;
            double scale = tileWidth / (double) meld.dimensions().width();
            for (var part : meld.parts()) {
                mesh.tile(part.tile(), 0, x + part.x() * scale, z + part.z() * scale, tileWidth,
                    part.back(), part.sideways(), false, 0);
                if (!part.back() && settings.matches(part.tile(), hovered)) mesh.outline(0, x + part.x() * scale,
                    z + part.z() * scale, tileWidth, part.sideways(), MahjongUi.POSITIVE);
            }
            x += chinesePublicArea ? width + PUBLIC_GAP : -PUBLIC_GAP;
        }
        if (!chinesePublicArea) x -= bonusTiles.size() * tileWidth;
        for (int tile : bonusTiles) {
            mesh.tile(tile, 0, x + tileWidth / 2.0, z, tileWidth, false, false, false, 0);
            if (settings.matches(tile, hovered)) mesh.outline(0, x + tileWidth / 2.0, z, tileWidth, false, MahjongUi.POSITIVE);
            x += tileWidth;
        }
        int baseline = baseline();
        // Keep the near camera's vertical projection and a constant horizontal scale across the foreground row.
        mesh.paint(graphics, v -> new TableProjection.Point((float) v.x(),
            (float) (baseline + TableProjection.railY(NEAR_RAIL, v.z(), v.h()))),
            ImmersiveTable.Face::depth, !appearance.hasGlass());
    }

    private int meldWidth(int width) { return melds.stream().mapToInt(meld -> TileGui.meldWidth(meld, width)).sum(); }
}
