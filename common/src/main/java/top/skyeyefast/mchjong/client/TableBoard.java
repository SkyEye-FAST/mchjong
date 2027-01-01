package top.skyeyefast.mchjong.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** Screen-space play surface. It consumes only the recipient's view, never world geometry or camera rays. */
final class TableBoard {
    record Rect(int x, int y, int width, int height) {
        int right() { return x + width; }
        int bottom() { return y + height; }
    }
    record Point(int x, int y) {}

    private static final String[] WINDS = {"east", "south", "west", "north"};
    private static final int RIVER_GAP = 4;
    private static final int CONSOLE_TEXT_SCALE = 3;
    private static final float CONSOLE_INNER_SPAN = 90f;
    static final int MIN_RIVER_WIDTH = 8;
    static final int MIN_MELD_WIDTH = 10;
    private final Rect bounds, center;
    private final int viewer, players, actionsTop, riverWidth;
    private final boolean perspective;
    private final TileDimensions dimensions;
    private final TableImmersiveTable immersive;
    private final int[] riverRows = new int[4];
    private final Map<Integer, Point> tiles = new HashMap<>();
    private final Map<Integer, Integer> tileWidths = new HashMap<>();
    private net.minecraft.core.BlockPos tablePos;
    private java.util.function.IntUnaryOperator artwork = TileMesh::face;
    private TileAppearance appearance = TileAppearance.DEFAULT;
    private boolean holeWall;

    TableBoard(TableBoardState view, int left, int right, int top, int bottom, int actionsTop) {
        this(view, left, right, top, bottom, actionsTop, false);
    }

    TableBoard(TableBoardState view, int left, int right, int top, int bottom, int actionsTop, boolean perspective) {
        dimensions = TileDimensions.of(view.seats().getFirst().variant());
        bounds = new Rect(left, top, Math.max(1, right - left), Math.max(1, bottom - top));
        viewer = view.viewerSeat();
        players = view.players();
        this.actionsTop = actionsTop;
        this.perspective = perspective;
        immersive = perspective ? new TableImmersiveTable(view) : null;
        for (int seat = 0; seat < players; seat++) riverRows[side(seat, viewer, players)] = Math.max(2,
            ((int) view.seats().get(seat).river().stream().filter(discard -> !discard.called()).count() + 5) / 6);
        if (perspective) {
            riverWidth = TableImmersiveTable.RIVER_WIDTH;
            double half = TableIndicator.HALF_WIDTH * 320;
            var farLeft = TableProjection.project(-half, -half, 8.5);
            var nearRight = TableProjection.project(half, half, 0);
            var nearLeft = TableProjection.project(-half, half, 0);
            center = new Rect((int) Math.floor(nearLeft.x()), (int) Math.floor(farLeft.y()),
                (int) Math.ceil(nearRight.x()) - (int) Math.floor(nearLeft.x()),
                (int) Math.ceil(nearRight.y()) - (int) Math.floor(farLeft.y()));
            return;
        }
        int centerHeight = bounds.height() >= 200 ? 64 : 54;
        int verticalRows = riverRows[0] + riverRows[2];
        // Compress the score panel before sacrificing the face's logical pixels.
        boolean compact = centerHeight + 2 * RIVER_GAP + verticalRows * tileHeight(12) > bottom - top - 22;
        if (compact) centerHeight = 40;
        int usableTop = top + (compact ? 20 : 22);
        int usableHeight = Math.max(1, bottom - usableTop);
        if (centerHeight + verticalSpace(MIN_RIVER_WIDTH, centerHeight) > usableHeight) centerHeight = 16;
        int width = 20;
        while (width > MIN_RIVER_WIDTH && (centerHeight + verticalSpace(width, centerHeight) > usableHeight
            || riverSpan(width) + (riverRows[1] + riverRows[3]) * tileHeight(width) + 160 > bounds.width())) width--;
        riverWidth = width;
        int centerWidth = Math.max(84, riverSpan(width));
        center = new Rect((left + right - centerWidth) / 2,
            usableTop + Math.max(riverRows[2] * tileHeight(width) + RIVER_GAP, (riverSpan(width) - centerHeight + 1) / 2)
                + Math.max(0, usableHeight - centerHeight - verticalSpace(width, centerHeight)) / 2,
            centerWidth, centerHeight);
    }

    int riverTileWidth() { return riverWidth; }
    TableBoard table(net.minecraft.core.BlockPos pos) { tablePos = pos; return this; }
    TableBoard holeWall(boolean enabled) {
        holeWall = enabled;
        if (immersive != null) immersive.holeWall(enabled);
        return this;
    }
    TableBoard tileBag(boolean enabled) {
        if (immersive != null) immersive.tileBag(enabled);
        return this;
    }
    /** The hand tile the viewer points at, or a negative value; the immersive table outlines public tiles of its kind. */
    TableBoard hovered(int tile) {
        if (immersive != null) immersive.hovered(tile);
        return this;
    }
    int riverTileWidth(int seat) {
        return immersive == null ? riverWidth : immersive.riverWidth(seat, 0);
    }
    boolean scoresOnCards() { return center.height() == 16; }
    boolean perspective() { return perspective; }

    private int verticalSpace(int width, int height) {
        int side = (riverSpan(width) - height + 1) / 2;
        return Math.max(riverRows[0] * tileHeight(width) + RIVER_GAP, side)
            + Math.max(riverRows[2] * tileHeight(width) + RIVER_GAP, side);
    }

    static int side(int seat, int viewer, int players) {
        int relative = Math.floorMod(seat - Math.max(0, viewer), players);
        return players == 3 && relative == 2 ? 3 : relative;
    }

    Rect card(int seat) {
        if (perspective) {
            var card = TableCanvas.card(side(seat, viewer, players));
            return new Rect(card.left(), card.top(), card.width(), card.height());
        }
        int width = Math.min(108, Math.max(48, (bounds.width() - center.width()) / 2
            - Math.max(riverRows[1], riverRows[3]) * tileHeight(riverWidth) - 66));
        int height = scoresOnCards() ? 32 : 20;
        return switch (side(seat, viewer, players)) {
            case 1 -> new Rect(bounds.right() - 58 - width, center.y() + center.height() / 2 - height / 2, width, height);
            case 3 -> new Rect(bounds.x() + 58, center.y() + center.height() / 2 - height / 2, width, height);
            case 2 -> new Rect(bounds.right() - 42 - width, bounds.y() + 28, width, height);
            default -> new Rect(bounds.x() + 42, bounds.bottom() - height - 2, width, height);
        };
    }

    Rect riverArea(int seat) {
        if (immersive != null) return immersive.riverArea(seat);
        int side = side(seat, viewer, players);
        int span = riverSpan(riverWidth);
        int depth = riverRows[side] * tileHeight(riverWidth);
        int gap = RIVER_GAP;
        int cx = center.x() + center.width() / 2, cy = center.y() + center.height() / 2;
        return switch (side) {
            case 1 -> new Rect(center.right() + gap, cy - span / 2, depth, span);
            case 3 -> new Rect(center.x() - gap - depth, cy - span / 2, depth, span);
            case 2 -> new Rect(cx - span / 2, center.y() - gap - depth, span, depth);
            default -> new Rect(cx - span / 2, center.bottom() + gap, span, depth);
        };
    }

    net.minecraft.client.gui.navigation.ScreenRectangle centerBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(center.x(), center.y(), center.width(), center.height());
    }

    Point point(int tile) { return immersive == null ? tiles.get(tile) : immersive.point(tile); }
    net.minecraft.client.gui.navigation.ScreenRectangle exposedHand(int seat) {
        return immersive == null ? null : immersive.exposedHand(seat);
    }
    void discard(GuiGraphicsExtractor graphics, int tile, TableHand.Point source, int sourceWidth, double opponentX,
                 boolean tsumogiri, boolean riichi, double fraction) {
        if (immersive != null) immersive.discard(graphics, tile, source, sourceWidth, opponentX, tsumogiri, riichi, fraction);
    }
    int tileWidth(int tile, int fallback) { return immersive == null ? tileWidths.getOrDefault(tile, fallback) : immersive.width(tile, fallback); }
    Point drawSource() {
        if (immersive != null) {
            var p = holeWall ? TableProjection.project(0, 0, 8) : TableProjection.seat(0, 170, 350, 20);
            return new Point(Math.round(p.x()), Math.round(p.y()));
        }
        if (holeWall) return new Point(center.x() + center.width() / 2, center.y() + center.height() / 2);
        int offset = Math.min(240, Math.max(108, bounds.width() / 5));
        return new Point(bounds.x() + bounds.width() / 2 + offset, bounds.bottom() - Math.max(84, bounds.height() / 6));
    }

    void render(GuiGraphicsExtractor graphics, TableBoardState view, TileFacePreset preset) {
        render(graphics, view, preset, Tile.ABSENT, TileMaterial.BONE, null, TileBackPresets.DEFAULT, null, null, 0);
    }

    void render(GuiGraphicsExtractor graphics, TableBoardState view, TileFacePreset preset, int suppressedTile,
                TileMaterial material, net.minecraft.world.item.DyeColor back,
                net.minecraft.resources.Identifier backPreset, net.minecraft.world.item.DyeColor cloth,
                TableDeal deal, long now) {
        render(graphics, view, preset, suppressedTile, material, back, backPreset, cloth, deal, now, TileMesh::face, false);
    }

    void render(GuiGraphicsExtractor graphics, TableBoardState view, TileFacePreset preset, int suppressedTile,
                TileMaterial material, net.minecraft.world.item.DyeColor back,
                net.minecraft.resources.Identifier backPreset, net.minecraft.world.item.DyeColor cloth,
                TableDeal deal, long now, java.util.function.IntUnaryOperator artwork, boolean foregroundHand) {
        render(graphics, view, preset, suppressedTile, TileAppearance.uniform(material, back, backPreset), cloth, deal, now, artwork,
            foregroundHand);
    }

    void render(GuiGraphicsExtractor graphics, TableBoardState view, TileFacePreset preset, int suppressedTile,
                TileAppearance appearance, net.minecraft.world.item.DyeColor cloth,
                TableDeal deal, long now, java.util.function.IntUnaryOperator artwork, boolean foregroundHand) {
        this.artwork = artwork;
        this.appearance = appearance;
        tiles.clear();
        tileWidths.clear();
        if (immersive != null) {
            immersive.render(graphics, view, preset, suppressedTile, appearance, cloth, deal, now, artwork, foregroundHand);
            immersiveCenter(graphics, view);
            return;
        }
        for (int seat = 0; seat < players; seat++) {
            outerTiles(graphics, view, seat, preset);
            if (TableSettings.get().showRiver) river(graphics, view, seat, preset, suppressedTile);
        }
        center(graphics, view);
    }

    private void outerTiles(GuiGraphicsExtractor graphics, TableBoardState view, int seat, TileFacePreset preset) {
        var player = view.seats().get(seat);
        int side = side(seat, viewer, players);
        if (ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea()) {
            chineseOuter(graphics, player, seat, side, preset);
            return;
        }
        if (seat == viewer) {
            int x = card(seat).right() + 12;
            int width = Math.min(10, Math.max(2, (riverArea(seat).x() - x - 4) / 4));
            int y = bounds.bottom() - tileHeight(width) - 8;
            for (int tile : player.norths()) {
                TileGui.tileArtwork(graphics, tile, x, y, width, false, false, false, false, 0, preset, appearance, artwork, dimensions);
                remember(tile, x + width / 2, y + tileHeight(width) / 2);
                x += width;
            }
            return;
        }
        boolean vertical = side % 2 == 1;
        double scale = 1;
        int bottom = side == 1 ? Math.min(bounds.bottom(), actionsTop) : bounds.bottom();
        int length = (int) Math.floor((vertical ? bottom - bounds.y() - 8 : bounds.width() - 84) / scale);
        int maximum = center.height() <= 40 && !vertical ? 12 : 14;
        int width = Math.min(maximum, outerTileWidth(player, seat, viewer, players, length, maximum));
        var rails = meldRails(player, seat, viewer, players, width, length);
        boolean addedKan = player.melds().stream().anyMatch(meld -> meld.type() == Meld.Type.ADDED_QUAD);
        int railDepth = tileHeight(width) + (addedKan ? width : 0);
        int thickness = railDepth * rails.size();
        int cx = side == 3 ? bounds.x() + thickness / 2 : side == 1 ? bounds.right() - thickness / 2
            : bounds.x() + bounds.width() / 2;
        int cy = vertical ? (bounds.y() + bottom) / 2 : bounds.y() + thickness / 2;
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().rotate((float) Math.toRadians(-90 * side));
        graphics.pose().scale((float) scale, (float) scale);
        int y = thickness / 2 - tileHeight(width);
        int meldSpan = 0;
        for (var meld : rails.getFirst()) meldSpan += TileGui.meldWidth(player.layout(meld, seat, viewer, players), width);
        // The meld corner belongs to the owner's right, independently of the concealed hand.
        int corner = length / 2 - meldSpan;
        int handWidth = Math.min(width, Math.max(6, (length - meldSpan - player.norths().size() * width - 16)
            / Math.max(1, player.hand().size())));
        int handSpan = player.hand().size() * handWidth;
        int x = Math.max(-length / 2 + player.norths().size() * width + 4,
            Math.min(-handSpan / 2, corner - 4 - handSpan));
        for (int tile : player.hand()) {
            tile(graphics, tile, x, y, handWidth, tile < 0, false, false, false, preset);
            rememberRotated(tile, cx, cy, x + handWidth / 2, y + tileHeight(handWidth) / 2, side, scale);
            x += handWidth;
        }
        for (int row = 0; row < rails.size(); row++) {
            int span = 0;
            for (var meld : rails.get(row)) span += TileGui.meldWidth(player.layout(meld, seat, viewer, players), width);
            x = length / 2 - span;
            int railY = y - row * railDepth;
            for (var meld : rails.get(row)) {
                var layout = player.layout(meld, seat, viewer, players);
                TileGui.meldArtwork(graphics, layout, x, railY, width, 0, preset, appearance, artwork);
                int occupied = TileGui.meldWidth(layout, width);
                for (int tile : meld.tiles()) rememberRotated(tile, cx, cy, x + occupied / 2, railY + tileHeight(width) / 2, side, scale);
                x += occupied;
            }
        }
        x = -length / 2;
        for (int tile : player.norths()) {
            tile(graphics, tile, x, y, width, false, false, false, false, preset);
            rememberRotated(tile, cx, cy, x + width / 2, y + tileHeight(width) / 2, side, scale);
            x += width;
        }
        graphics.pose().popMatrix();
    }

    private void chineseOuter(GuiGraphicsExtractor graphics, TableBoardState.Seat player, int seat, int side, TileFacePreset preset) {
        boolean vertical = side % 2 == 1;
        int length = vertical ? Math.min(bounds.bottom(), actionsTop) - bounds.y() - 8 : bounds.width() - 84;
        int width = Math.max(2, Math.min(14, (int) (length * dimensions.width() / (2 * top.skyeyefast.mchjong.world.TableGeometry.FELT_HALF_WIDTH))));
        double scale = width / (double) dimensions.width();
        var layouts = player.meldLayouts(seat, viewer, players);
        var area = ChineseTableLayout.publicArea(layouts, player.norths().size(), player.hand().size(),
            player.drawn() != Tile.ABSENT, true, side, new java.util.ArrayList<>(), dimensions, player.variant());
        double rail = ChineseTableLayout.handZ(dimensions);
        int cx = vertical ? side == 1 ? bounds.right() : bounds.x() : (bounds.x() + bounds.right()) / 2;
        int cy = vertical ? (bounds.y() + Math.min(bounds.bottom(), actionsTop)) / 2 : side == 2 ? bounds.y() : bounds.bottom();
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().rotate((float) Math.toRadians(-90 * side));
        int baseline = -tileHeight(width) / 2 - 3;
        if (seat != viewer) for (int index = 0; index < player.hand().size(); index++) {
            int value = player.hand().get(index);
            double drawGap = index == player.hand().size() - 1 && player.drawn() != Tile.ABSENT ? RiichiTableScene.DRAW_GAP : 0;
            int x = (int) Math.round((area.handLeft() + index * dimensions.width() + drawGap) * scale) - width / 2;
            int y = baseline - tileHeight(width) / 2;
            tile(graphics, value, x, y, width, value < 0, false, false, false, preset);
            rememberRotated(value, cx, cy, x + width / 2, baseline, side);
        }
        for (int group = 0; group < layouts.size(); group++) {
            var origin = area.melds().get(group);
            int x = (int) Math.round(origin.x * scale);
            int y = baseline + (int) Math.round((origin.z - rail) * scale) - tileHeight(width) / 2;
            TileGui.meldArtwork(graphics, layouts.get(group), x, y, width, 0, preset, appearance, artwork);
            for (var part : layouts.get(group).parts()) rememberRotated(part.tile(), cx, cy,
                x + (int) Math.round(part.x() * scale), y + tileHeight(width) / 2 + (int) Math.round(part.z() * scale), side);
        }
        for (int index = 0; index < player.norths().size(); index++) {
            var origin = area.flowers().get(index);
            int x = (int) Math.round(origin.x * scale) - width / 2;
            int y = baseline + (int) Math.round((origin.z - rail) * scale) - tileHeight(width) / 2;
            tile(graphics, player.norths().get(index), x, y, width, false, false, false, false, preset);
            rememberRotated(player.norths().get(index), cx, cy, x + width / 2, y + tileHeight(width) / 2, side);
        }
        graphics.pose().popMatrix();
    }

    private static int stripWidth(TableBoardState.Seat player, int seat, int viewer, int players, int width) {
        return player.hand().size() * width + 8
            + player.melds().stream().mapToInt(meld -> TileGui.meldWidth(player.layout(meld, seat, viewer, players), width)).sum()
            + player.norths().size() * width;
    }

    private static int outerTileWidth(TableBoardState.Seat player, int seat, int viewer, int players, int length, int maximum) {
        int width = maximum;
        while (width > MIN_MELD_WIDTH && stripWidth(player, seat, viewer, players, width) > length) width--;
        return width;
    }

    private static java.util.List<java.util.List<Meld>> meldRails(TableBoardState.Seat player, int seat, int viewer, int players, int width, int length) {
        var rails = new java.util.ArrayList<java.util.List<Meld>>();
        java.util.List<Meld> row = new java.util.ArrayList<>();
        rails.add(row);
        int occupied = player.hand().size() * Math.max(6, Math.min(width, 12)) + player.norths().size() * width + 8;
        for (var meld : player.melds()) {
            int span = TileGui.meldWidth(player.layout(meld, seat, viewer, players), width);
            if (!row.isEmpty() && occupied + span > length) {
                row = new java.util.ArrayList<>();
                rails.add(row);
                occupied = 0;
            }
            row.add(meld);
            occupied += span;
        }
        return rails;
    }

    private void river(GuiGraphicsExtractor graphics, TableBoardState view, int seat, TileFacePreset preset, int suppressedTile) {
        var river = view.seats().get(seat).river().stream().filter(discard -> !discard.called()).toList();
        if (river.isEmpty()) return;
        int side = side(seat, viewer, players);
        Rect area = riverArea(seat);
        int depth = 0;
        for (int row = 0, start = 0; start < river.size(); row++, start += 6) {
            int end = Math.min(start + 6, river.size());
            int rowWidth = riverWidth;
            int rowHeight = tileHeight(rowWidth);
            int rowSpan = 0;
            for (int index = start; index < end; index++) rowSpan += river.get(index).riichi() ? rowHeight : rowWidth;
            int cx = area.x() + area.width() / 2;
            int cy = area.y() + area.height() / 2;
            switch (side) {
                case 0 -> cy = area.y() + depth;
                case 1 -> cx = area.x() + depth;
                case 2 -> cy = area.bottom() - depth;
                case 3 -> cx = area.right() - depth;
            }
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().rotate((float) Math.toRadians(-90 * side));
            int x = -rowSpan / 2;
            int shadow = Math.max(3, rowWidth / 8) + row;
            graphics.fill(x - 5, 3, x + rowSpan + shadow + 5, rowHeight + shadow + 4,
                0x22000000 + Math.min(0x22000000, row * 0x05000000));
            graphics.fill(x - 3, -2, x + rowSpan + 4, -1, row == 0 ? 0x553f7168 : 0x332e5a53);
            for (int index = start; index < end; index++) {
                var discard = river.get(index);
                int occupiedWidth = discard.riichi() ? rowHeight : rowWidth;
                int occupiedHeight = discard.riichi() ? rowWidth : rowHeight;
                boolean focused = view.focus() != null && view.focus().tile() == discard.tile();
                int drawY = focused ? -Math.max(4, rowWidth / 8) : 0;
                if (discard.tile() != suppressedTile) {
                    tile(graphics, discard.tile(), x, drawY, rowWidth, false, discard.riichi(),
                        focused || view.markTedashi() && !discard.tsumogiri(), view.dimTsumogiri() && discard.tsumogiri(), preset);
                    if (focused) graphics.outline(x, drawY, occupiedWidth, occupiedHeight, MahjongUi.ACCENT);
                }
                rememberRotated(discard.tile(), cx, cy, x + occupiedWidth / 2, drawY + occupiedHeight / 2, side);
                if (discard.tile() >= 0) tileWidths.put(discard.tile(), rowWidth);
                x += occupiedWidth;
            }
            graphics.pose().popMatrix();
            depth += rowHeight;
        }
    }

    private void immersiveCenter(GuiGraphicsExtractor graphics, TableBoardState view) {
        var settings = TableSettings.get();
        if (settings.panelText == TableSettings.PanelText.VIEWER) { viewerPanel(graphics, view); return; }
        if (view.indicator() != null) { variantIndicator(graphics, view); return; }
        var font = Minecraft.getInstance().font;
        var round = settings.show(TableSettings.Information.ROUND) ? view.roundLabel() : Component.empty();
        var remaining = settings.show(TableSettings.Information.REMAINING) && view.remaining() >= 0
            ? Component.translatable("ui.mchjong.remaining.short", view.remaining()) : Component.empty();
        int roundWidth = font.width(round), remainingWidth = font.width(remaining);
        if (roundWidth > 0 || remainingWidth > 0) {
            float scale = Math.min(CONSOLE_TEXT_SCALE, CONSOLE_INNER_SPAN / Math.max(1, Math.max(roundWidth, remainingWidth)));
            graphics.pose().pushMatrix();
            graphics.pose().mul(TableProjection.surface(0, 0, 0, 8.5));
            graphics.pose().scale(scale, scale);
            if (roundWidth > 0) MahjongUi.text(graphics, font, round, -roundWidth / 2, -9, roundWidth, MahjongUi.ACCENT, true);
            if (remainingWidth > 0) MahjongUi.text(graphics, font, remaining, -remainingWidth / 2, 1, remainingWidth, MahjongUi.TEXT, true);
            graphics.pose().popMatrix();
        }
        consoleSides(graphics, view);
    }

    /** Each seat's wind and points along its own side of the console, facing that seat. */
    private void consoleSides(GuiGraphicsExtractor graphics, TableBoardState view) {
        var settings = TableSettings.get();
        var font = Minecraft.getInstance().font;
        boolean differences = TablePointDisplay.active(tablePos);
        for (int seat = 0; seat < players; seat++) {
            Component label = panelSeatLabel(view, settings, seat, differences);
            int width = font.width(label);
            if (width == 0) continue;
            int side = side(seat, viewer, players);
            float scale = Math.min(2f, 96f / width);
            graphics.pose().pushMatrix();
            graphics.pose().mul(TableProjection.surface(side, 0, 58, 8.5));
            graphics.pose().scale(scale, scale);
            MahjongUi.text(graphics, font, label, -width / 2, -4, width, panelSeatColor(view, settings, seat), true);
            graphics.pose().popMatrix();
        }
    }

    private void viewerPanel(GuiGraphicsExtractor graphics, TableBoardState view) {
        var settings = TableSettings.get();
        var font = Minecraft.getInstance().font;
        var caption = settings.show(TableSettings.Information.ROUND)
            ? view.indicator() == null ? view.roundLabel() : view.indicator().title() : Component.empty();
        var remaining = settings.show(TableSettings.Information.REMAINING) && view.remaining() >= 0
            ? Component.translatable("ui.mchjong.remaining.short", view.remaining()) : Component.empty();

        int captionWidth = font.width(caption), remainingWidth = font.width(remaining);
        if (captionWidth == 0 && remainingWidth == 0) return;
        int lineStep = font.lineHeight + 3;
        boolean twoLines = captionWidth > 0 && remainingWidth > 0;
        // Leave a margin inside the inset face at x = ±72 and z = ±69.
        float maxDepthScale = 128f / (font.lineHeight + (twoLines ? lineStep : 0));
        float scale = Math.min(134f / Math.max(captionWidth, remainingWidth), maxDepthScale);
        // Compensate for the camera's foreshortening along the depth of the face.
        float depthScale = Math.min(scale / .72f, maxDepthScale);
        float offset = twoLines ? lineStep * depthScale / 2 : 0;
        panelLine(graphics, font, caption, -offset, scale, depthScale, view.indicator() == null ? MahjongUi.ACCENT : MahjongUi.MUTED);
        panelLine(graphics, font, remaining, offset, scale, depthScale, MahjongUi.TEXT);
    }

    private static void panelLine(GuiGraphicsExtractor graphics, Font font, Component label, float z, float scale, float depthScale, int color) {
        int width = font.width(label);
        if (width == 0) return;
        graphics.pose().pushMatrix();
        graphics.pose().mul(TableProjection.surface(0, 0, z, 8.5));
        graphics.pose().scale(scale, depthScale);
        graphics.pose().translate(-width / 2f, -font.lineHeight / 2f);
        MahjongUi.text(graphics, font, label, 0, 0, width, color, true);
        graphics.pose().popMatrix();
    }

    private static Component panelWind(TableBoardState view, TableSettings settings, int seat) {
        if (!settings.show(ClientVariantDefinitions.get(view.seats().get(seat).variant()).seatBadge())) return Component.empty();
        return view.indicator() == null ? Component.translatable("wind.mchjong."
            + WINDS[Math.floorMod(seat - view.dealer(), view.players())] + ".short") : view.indicator().seats().get(seat);
    }

    private static Component panelPoints(TableBoardState view, TableSettings settings, int seat, boolean differences) {
        return settings.show(TableSettings.Information.POINTS)
            ? TablePointDisplay.component(view, seat, differences) : Component.empty();
    }

    static Component panelSeatLabel(TableBoardState view, TableSettings settings, int seat) {
        return panelSeatLabel(view, settings, seat, false);
    }

    static Component panelSeatLabel(TableBoardState view, TableSettings settings, int seat, boolean differences) {
        Component wind = panelWind(view, settings, seat), points = panelPoints(view, settings, seat, differences);
        if (wind.getString().isEmpty()) return points;
        return points.getString().isEmpty() ? wind : wind.copy().append(" ").append(points);
    }

    private static int panelSeatColor(TableBoardState view, TableSettings settings, int seat) {
        return seat == view.turn() && settings.show(TableSettings.Information.TURN) ? MahjongUi.ACCENT : MahjongUi.TEXT;
    }

    private void variantIndicator(GuiGraphicsExtractor graphics, TableBoardState view) {
        var settings = TableSettings.get();
        var font = Minecraft.getInstance().font;
        var indicator = view.indicator();
        if (settings.show(TableSettings.Information.ROUND)) {
            var caption = indicator.title();
            int width = font.width(caption);
            float scale = Math.min(CONSOLE_TEXT_SCALE, CONSOLE_INNER_SPAN / Math.max(1, width));
            graphics.pose().pushMatrix();
            graphics.pose().mul(TableProjection.surface(0, 0, -14, 8.5));
            graphics.pose().scale(scale, scale);
            graphics.text(font, caption, -width / 2, -5, MahjongUi.MUTED, false);
            graphics.pose().popMatrix();
        }
        if (settings.show(TableSettings.Information.REMAINING) && view.remaining() >= 0) {
            var remaining = Component.translatable("ui.mchjong.remaining.short", view.remaining());
            int width = font.width(remaining);
            float scale = Math.min(2f, CONSOLE_INNER_SPAN / Math.max(1, width));
            graphics.pose().pushMatrix(); graphics.pose().mul(TableProjection.surface(0, 0, 14, 8.5)); graphics.pose().scale(scale, scale);
            MahjongUi.text(graphics, font, remaining, -width / 2, -5, width, MahjongUi.TEXT, true);
            graphics.pose().popMatrix();
        }
        consoleSides(graphics, view);
    }

    private void center(GuiGraphicsExtractor graphics, TableBoardState view) {
        var settings = TableSettings.get();
        var font = Minecraft.getInstance().font;
        Component caption = view.indicator() == null ? view.roundLabel() : view.indicator().title();
        int cx = center.x() + center.width() / 2, cy = center.y() + center.height() / 2;
        MahjongUi.groove(graphics, center.x(), center.y(), center.width(), center.height());
        for (int seat = 0; !scoresOnCards() && seat < players; seat++) {
            int side = side(seat, viewer, players);
            int length = side % 2 == 0 ? center.width() : center.height();
            int depth = side % 2 == 0 ? center.height() : center.width();
            Component label = Component.empty();
            boolean labels = settings.show(ClientVariantDefinitions.get(view.seats().get(seat).variant()).seatBadge());
            if (labels) label = view.indicator() == null ? Component.translatable("wind.mchjong."
                + WINDS[Math.floorMod(seat - view.dealer(), players)] + ".short") : view.indicator().seats().get(seat);
            if (settings.show(TableSettings.Information.POINTS))
                label = label.copy().append(" ").append(TablePointDisplay.component(view, seat, TablePointDisplay.active(tablePos)));
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().rotate((float) Math.toRadians(-90 * side));
            boolean turn = seat == view.turn() && settings.show(TableSettings.Information.TURN);
            if (turn) graphics.fill(-length / 2 + 3, depth / 2 - 2, length / 2 - 3, depth / 2, MahjongUi.ACCENT);
            MahjongUi.text(graphics, font, label, -length / 2 + 3, depth / 2 - 12, length - 6,
                turn ? MahjongUi.ACCENT : MahjongUi.MUTED, true);
            graphics.pose().popMatrix();
        }
        if (center.height() <= 40) {
            var summary = Component.empty();
            if (settings.show(TableSettings.Information.ROUND)) summary.append(caption);
            if (settings.show(TableSettings.Information.REMAINING) && view.remaining() >= 0) {
                if (!summary.getString().isEmpty()) summary.append("  ");
                summary.append(Integer.toString(view.remaining()));
            }
            MahjongUi.text(graphics, font, summary, center.x() + 12, cy - 4, center.width() - 24, MahjongUi.TEXT, true);
            return;
        }
        if (settings.show(TableSettings.Information.ROUND)) MahjongUi.text(graphics, font,
            caption,
            center.x() + 14, cy - 10, center.width() - 28, MahjongUi.ACCENT, true);
        if (settings.show(TableSettings.Information.REMAINING) && view.remaining() >= 0) MahjongUi.text(graphics, font,
            Component.translatable("ui.mchjong.remaining.short", view.remaining()), center.x() + 14, cy + 2,
            center.width() - 28, MahjongUi.TEXT, true);
    }

    private int riverSpan(int width) { return 5 * width + tileHeight(width); }
    private int tileHeight(int width) { return Math.round(width * dimensions.ratio()); }
    private void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                      boolean marked, boolean dimmed, TileFacePreset preset) {
        TileGui.tileArtwork(graphics, tile, x, y, width, back, sideways, marked, dimmed, 0, preset, appearance, artwork, dimensions);
    }
    private void rememberRotated(int tile, int cx, int cy, int x, int y, int side) {
        rememberRotated(tile, cx, cy, x, y, side, 1);
    }
    private void rememberRotated(int tile, int cx, int cy, int x, int y, int side, double scale) {
        int sx = (int) Math.round(x * scale), sy = (int) Math.round(y * scale);
        switch (side) {
            case 1 -> remember(tile, cx + sy, cy - sx);
            case 2 -> remember(tile, cx - sx, cy - sy);
            case 3 -> remember(tile, cx - sy, cy + sx);
            default -> remember(tile, cx + sx, cy + sy);
        }
    }
    private void remember(int tile, int x, int y) { if (tile >= 0) tiles.put(tile, new Point(x, y)); }
}
