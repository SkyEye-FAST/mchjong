package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

import static top.skyeyefast.mchjong.client.ImmersiveTable.*;

/** Native immersive public rails, rivers, deposits and presentation motion. */
final class TableImmersiveTable {
    static final int RIVER_WIDTH = 32;
    private static final double MIN_RIVER_START = 120;
    private static final double RIVER_CORNER_GAP = 6;
    // The console's text is inside this lane, and the turn lamp starts at 81 outside it.
    private static final double DEPOSIT_LANE = 74.75;
    private final ImmersiveTable mesh;
    private final TileDimensions dimensions;
    private final double ratio;
    private final double tileWidth;
    private final double riverStart;
    private final Map<Integer, ChineseTableLayout.PublicArea> publicAreas = new HashMap<>();
    private final Map<Integer, List<net.minecraft.world.phys.Vec3>> riverPositions = new HashMap<>();
    static final double WORLD_SCALE = 320;
    /**
     * The drawn table keeps its size while public tiles grow by this factor, so rivers, melds and opponents' hands stay
     * readable on the fixed canvas. Every immersive layout derives from {@link #dimensions} and {@link #layout}.
     */
    private static final double TILE_SCALE = 1.55;

    static TileDimensions dimensions(top.skyeyefast.mchjong.engine.MahjongVariant variant) {
        return scaled(TileDimensions.of(variant));
    }

    private static TileDimensions scaled(TileDimensions size) {
        return new TileDimensions((float) (size.width() * TILE_SCALE), (float) (size.height() * TILE_SCALE), (float) (size.depth() * TILE_SCALE));
    }

    private static List<MeldLayout> layouts(TableBoardState.Seat player, int seat, int viewer, int players) {
        return player.meldLayouts(seat, viewer, players).stream().map(layout -> layout.scaled(TILE_SCALE)).toList();
    }
    private double thickness(double width) { return mesh.thickness(width); }
    private final Map<Integer, TableBoard.Point> points = new HashMap<>();
    private final ScreenRectangle[] exposedHands = new ScreenRectangle[4];
    private final Map<Integer, Integer> widths = new HashMap<>();
    private record RiverPose(int side, double x, double z, boolean standing) {}
    private final Map<Integer, RiverPose> rivers = new HashMap<>();
    private final int viewer, players;
    private final int[] rows = new int[4];
    private boolean holeWall;
    private boolean tileBag;
    private int hovered = top.skyeyefast.mchjong.engine.Tile.ABSENT;

    TableImmersiveTable(TableBoardState view) {
        dimensions = dimensions(view.seats().getFirst().variant());
        ratio = dimensions.ratio();
        tileWidth = dimensions.width() * WORLD_SCALE;
        riverStart = riverStart(tileWidth);
        mesh = new ImmersiveTable(dimensions);
        viewer = view.viewerSeat();
        players = view.players();
        for (int seat = 0; seat < players; seat++) rows[side(seat)] = Math.max(2,
            ((int) view.seats().get(seat).river().stream().filter(d -> !d.called()).count() + 5) / 6);
    }

    /** Keeps adjacent six-tile rivers clear at every corner after scaling public tiles. */
    static double riverStart(double tileWidth) {
        return Math.max(MIN_RIVER_START, 3 * tileWidth + RIVER_CORNER_GAP);
    }

    void holeWall(boolean enabled) { holeWall = enabled; }
    void tileBag(boolean enabled) { tileBag = enabled; }
    void hovered(int tile) { hovered = tile; }
    private int side(int seat) { return TableBoard.side(seat, viewer, players); }
    TableBoard.Point point(int tile) { return points.get(tile); }
    ScreenRectangle exposedHand(int seat) { return exposedHands[seat]; }
    int width(int tile, int fallback) { return widths.getOrDefault(tile, fallback); }
    int riverWidth(int seat, int row) {
        var a = TableProjection.seat(side(seat), -tileWidth / 2, riverStart + row * tileWidth * ratio, thickness(tileWidth));
        var b = TableProjection.seat(side(seat), tileWidth / 2, riverStart + row * tileWidth * ratio, thickness(tileWidth));
        return (int) Math.round(Math.hypot(b.x() - a.x(), b.y() - a.y()));
    }

    TableBoard.Rect riverArea(int seat) {
        int side = side(seat);
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        double half = 3 * tileWidth + tileWidth * (ratio - 1);
        for (double x : new double[]{-half, half}) for (double z : new double[]{riverStart, riverStart + rows[side] * tileWidth * ratio})
            for (double h : new double[]{0, thickness(tileWidth)}) {
                var p = TableProjection.seat(side, x, z, h);
                minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
                minY = Math.min(minY, p.y()); maxY = Math.max(maxY, p.y());
            }
        return new TableBoard.Rect((int) minX, (int) minY, (int) Math.ceil(maxX - minX), (int) Math.ceil(maxY - minY));
    }

    void render(GuiGraphicsExtractor graphics, TableBoardState view, TileFacePreset preset, int suppressed,
                TileAppearance appearance, net.minecraft.world.item.DyeColor cloth, TableDeal deal, long now,
                java.util.function.IntUnaryOperator artwork, boolean foregroundHand) {
        mesh.begin(graphics, preset, appearance, artwork);
        points.clear(); widths.clear(); rivers.clear(); publicAreas.clear(); riverPositions.clear();
        java.util.Arrays.fill(exposedHands, null);
        if (ClientVariantDefinitions.get(view.seats().getFirst().variant()).usesChinesePublicArea()) {
            var occupied = new ArrayList<ChineseTableLayout.Bounds>();
            occupied.add(new ChineseTableLayout.Bounds(Vec3.ZERO, 0, .53, .53));
            var positions = ChineseTableLayout.rivers(view.seats().stream().map(player ->
                (int) player.river().stream().filter(d -> !d.called()).count()).toList(), dimensions);
            double w = dimensions.width(), h = dimensions.height();
            for (int seat = 0; seat < players; seat++) {
                int renderedSide = side(seat);
                var river = view.seats().get(seat).river().stream().filter(d -> !d.called()).toList();
                var grid = positions.get(seat);
                riverPositions.put(seat, grid);
                double rowLeft = 0;
                for (int i = 0; i < river.size(); i++) {
                    int start = (i / 6) * 6;
                    if (i == start) rowLeft = grid.get(start).x - w / 2.0;
                    var discard = river.get(i);
                    double tileW = discard.riichi() ? h : w;
                    double tileD = discard.riichi() ? w : h;
                    occupied.add(ChineseTableLayout.box(rowLeft + tileW / 2.0, grid.get(start).z - (h - tileD) / 2.0,
                        tileW, tileD, renderedSide));
                    rowLeft += tileW;
                }
            }
            for (int seat = 0; seat < players; seat++) {
                if (seat == viewer && foregroundHand) continue;
                var player = view.seats().get(seat);
                int renderedSide = side(seat);
                var layouts = layouts(player, seat, viewer, players);
                var area = player.customLayout()
                    ? ChineseTableLayout.freePlayPublicArea(layouts, player.norths().size(), player.hand().size(),
                        player.exposed() || view.layHandsOpen(), renderedSide, occupied, dimensions,
                        player.concealedHandSize())
                    : ChineseTableLayout.publicArea(layouts, player.norths().size(), player.hand().size(),
                        player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT, player.exposed() || view.layHandsOpen(),
                        renderedSide, occupied, dimensions, player.variant());
                publicAreas.put(seat, area);
            }
        }
        // The frame and cloth use exactly the same camera as the tile geometry.
        mesh.box(0, 0, 0, 1060, 890, -20, -5, 0xff0e252a, 0xff263f43);
        int felt = cloth == null ? 0xff20584f : 0xff000000 | cloth.getTextureDiffuseColor();
        mesh.flat(0, -510, -425, 510, 425, 0, felt);
        mesh.cloth(0, -510, -425, 510, 425, .05);
        mesh.flat(0, -508, -423, 508, -420, .1, shade(felt, .82));
        mesh.flat(0, -508, 420, 508, 423, .1, shade(felt, .82));
        mesh.paint(graphics);
        int half = (int) Math.round(TableIndicator.HALF_WIDTH * WORLD_SCALE);
        mesh.box(0, 0, 0, half * 2, half * 2, 0, 8, 0xff101d23, 0xff2b4045);
        mesh.texturedFlat(0, -half, -half, half, half, 8.1, TableIndicator.CONSOLE_TEXTURE, 0, 0, 48f / 64f, 48f / 64f);
        if (tileBag) {
            // Seen from above, the open mouth is inside the gathered cloth and its drawstring.
            octagon(51, 47, 8.3, 0xff7d5890);
            octagon(45, 41, 8.33, 0xffd8b365);
            octagon(43, 39, 8.35, 0xff241a2b);
        } else if (holeWall) {
            mesh.flat(0, -44, -40, 44, 40, 8.3, 0xff283b40);
            mesh.flat(0, -38, -34, 38, 34, 8.35, 0xff06090b);
        }
        mesh.paint(graphics);
        var settings = TableSettings.get();
        if (view.turn() >= 0 && settings.show(TableSettings.Information.TURN))
            mesh.flat(side(view.turn()), -57, 81, 57, 88, 8.5, MahjongUi.ACCENT);
        view.riichiDeposits().forEach((seat, presetId) -> mesh.deposit(side(seat), DEPOSIT_LANE, 8.55, presetId));
        for (int seat = 0; seat < players; seat++) {
            if (seat != viewer) outer(view.seats().get(seat), seat, view.layHandsOpen(), appearance, deal, now);
            else if (!foregroundHand) {
                norths(seat, view.seats().get(seat));
                melds(seat, view.seats().get(seat));
            }
            if (TableSettings.get().showRiver) river(view, seat, suppressed);
        }
        mesh.paint(graphics);
    }

    private void octagon(double x, double z, double h, int color) {
        mesh.flat(0, -x, -z + 9, x, z - 9, h, color);
        mesh.flat(0, -x + 9, -z, x - 9, -z + 9, h, color);
        mesh.flat(0, -x + 9, z - 9, x - 9, z, h, color);
    }

    private void outer(TableBoardState.Seat player, int seat, boolean layHandsOpen, TileAppearance appearance,
                       TableDeal deal, long now) {
        int side = side(seat);
        double w = tileWidth;
        double rail = publicAreas.containsKey(seat) ? ChineseTableLayout.handZ(dimensions) * WORLD_SCALE : outerRail(side);
        double handX = publicAreas.containsKey(seat) ? publicAreas.get(seat).handLeft() * WORLD_SCALE - w / 2.0 : handLeft(player, seat, viewer, players);
        double left = handX;
        // The side hands stand edge-on to the camera, so the face of each visible glass tile is also projected onto
        // the cloth in front of its slot. The row still clears a three-row river at the opposite hand.
        double revealZ = rail - thickness(w) / 2 - 2.5 - w * ratio / 2;
        for (int index = 0; index < player.hand().size(); index++) {
            int tile = player.hand().get(index);
            if (index == player.hand().size() - 1 && player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT)
                handX += RiichiTableScene.DRAW_GAP * WORLD_SCALE;
            double fraction = deal == null ? 1 : deal.dealProgress(seat, index, now);
            if (fraction > 0) {
                if (fraction < 1) dealTile(tile, side, handX + w / 2.0, rail, player.exposed() || layHandsOpen, fraction);
                else if (player.exposed() || layHandsOpen) tile(tile, side, handX + w / 2.0, rail, w, false, false, false, 0);
                else {
                    mesh.standing(tile, side, handX + w / 2.0, rail, w);
                    // Without an anchor, so hover and discard flights keep using the river and the standing hand.
                    if (appearance.glassThrough(tile)) mesh.face(tile, side, handX + w / 2.0, revealZ, w);
                }
            }
            handX += w;
        }
        if (player.exposed() && handX > left) {
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (double x : new double[]{left, handX}) for (double z : new double[]{rail - w * ratio / 2, rail + w * ratio / 2})
                for (double h : new double[]{0, thickness(w)}) {
                    var p = TableProjection.seat(side, x, z, h);
                    minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
                    minY = Math.min(minY, p.y()); maxY = Math.max(maxY, p.y());
                }
            int x = (int) Math.floor(minX), y = (int) Math.floor(minY);
            exposedHands[seat] = new ScreenRectangle(x, y, (int) Math.ceil(maxX) - x, (int) Math.ceil(maxY) - y);
        }
        melds(seat, player);
        norths(seat, player);
    }

    private void norths(int seat, TableBoardState.Seat player) {
        int side = side(seat);
        if (publicAreas.containsKey(seat)) {
            var positions = publicAreas.get(seat).flowers();
            for (int i = 0; i < positions.size(); i++) {
                var pos = positions.get(i);
                publicTile(player.norths().get(i), side, pos.x * WORLD_SCALE, pos.z * WORLD_SCALE, tileWidth, false, false, false);
            }
            return;
        }
        double x = -meldCorner(side) + tileWidth * ratio + 5;
        double z = outerRail(side);
        for (int tile : player.norths()) {
            publicTile(tile, side, x + tileWidth / 2, z, tileWidth, false, false, false);
            x += tileWidth;
        }
    }
    private void dealTile(int tile, int side, double x, double z, boolean open, double fraction) {
        int first = mesh.size();
        int shown = fraction < .45 ? -1 : tile;
        if (open) mesh.tile(shown, 0, 0, 0, tileWidth, fraction < .45, false, false, 0);
        else mesh.standing(shown, 0, 0, 0, tileWidth);
        double progress = ImmersiveMotion.smooth(fraction);
        double startX = holeWall ? 0 : 170;
        double startZ = holeWall ? 0 : z - 75;
        mesh.transformFrom(first, v -> {
            double sourceZ = open ? v.z() : tileWidth * ratio / 2 - v.h();
            double sourceH = open ? v.h() : thickness(tileWidth) / 2 + v.z();
            return vertex(side, startX + (x - startX) * progress + v.x(),
                startZ + sourceZ + (z - startZ + v.z() - sourceZ) * progress,
                sourceH + (v.h() - sourceH) * progress + Math.sin(Math.PI * fraction) * 24);
        });
    }

    private void melds(int seat, TableBoardState.Seat player) {
        int side = side(seat);
        double w = tileWidth;
        boolean left = ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea();
        double x = (left ? -1 : 1) * meldCorner(side);
        double z = outerRail(side);
        int group = 0;
        for (var meldLayout : layouts(player, seat, viewer, players)) {
            if (publicAreas.containsKey(seat)) {
                var origin = publicAreas.get(seat).melds().get(group++);
                x = origin.x * WORLD_SCALE;
                z = origin.z * WORLD_SCALE;
            }
            double span = meldLayout.width() * w / dimensions.width();
            if (!left) x -= span;
            for (var part : meldLayout.parts()) {
                double scale = publicAreas.containsKey(seat) ? WORLD_SCALE : w / (double) dimensions.width();
                publicTile(part.tile(), side, x + part.x() * scale, z + part.z() * scale, w, part.back(), part.sideways(), false);
            }
            x += left ? span + 5 : -5;
        }
    }

    static double meldCorner(int side) { return (side % 2 == 0 ? 510 : 425) - 3; }

    static double outerRail(int side) {
        return (side % 2 == 0 ? 425 : 510) - 3 - scaled(TileDimensions.SMALL).height() * WORLD_SCALE / 2;
    }

    /** The canvas y of the back top edge of the opposite player's standing Riichi mahjong hand. */
    static float oppositeHandTop() {
        var tile = dimensions(top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI);
        return TableProjection.seat(2, 0, outerRail(2) + tile.depth() * WORLD_SCALE / 2, tile.height() * WORLD_SCALE).y();
    }

    static double handLeft(TableBoardState.Seat player, int seat, int viewer, int players) {
        int side = TableBoard.side(seat, viewer, players);
        double w = dimensions(player.variant()).width() * WORLD_SCALE;
        double handWidth = player.hand().size() * w + (player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT ? RiichiTableScene.DRAW_GAP * WORLD_SCALE : 0);
        if (ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea()) {
            var layouts = layouts(player, seat, viewer, players);
            return (player.customLayout()
                ? ChineseTableLayout.freePlayPublicArea(layouts, player.norths().size(), player.hand().size(),
                    player.exposed(), side, new ArrayList<>(), dimensions(player.variant()),
                    player.concealedHandSize())
                : ChineseTableLayout.publicArea(layouts, player.norths().size(), player.hand().size(),
                    player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT, player.exposed(), side, new ArrayList<>(),
                    dimensions(player.variant()), player.variant())).handLeft() * WORLD_SCALE - w / 2;
        }
        double meldLeft = meldCorner(side);
        for (var meldLayout : layouts(player, seat, viewer, players)) meldLeft -= meldLayout.width() * WORLD_SCALE + 5;
        return Math.min(-handWidth / 2.0, meldLeft - 18 - handWidth);
    }

    static double discardSourceX(TableBoardState.Seat player, int seat, int viewer, int players, int tile, boolean tsumogiri) {
        int index = player.hand().indexOf(tile);
        // Hidden identities remain unknown; a draw still has a public end-of-hand position.
        boolean drawnEnd = tsumogiri && player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT;
        if (index < 0 && (drawnEnd || player.hand().stream().anyMatch(id -> id >= 0)))
            index = RiichiTableScene.hiddenDiscardSlot(player.hand(), player.drawn(), tsumogiri);
        double slot = index >= 0 ? index + .5 : player.hand().size() / 2.0;
        return handLeft(player, seat, viewer, players) + slot * dimensions(player.variant()).width() * WORLD_SCALE
            + (drawnEnd ? RiichiTableScene.DRAW_GAP * WORLD_SCALE : 0);
    }

    private void river(TableBoardState view, int seat, int suppressed) {
        var river = view.seats().get(seat).river().stream().filter(d -> !d.called()).toList();
        var grid = riverPositions.get(seat);
        boolean standing = !view.seats().get(seat).exposed() && !view.layHandsOpen();
        for (int i = 0; i < river.size(); i++) {
            int row = i / 6, start = row * 6;
            var discard = river.get(i);
            double width = discard.riichi() ? tileWidth * ratio : tileWidth;
            double depth = discard.riichi() ? tileWidth : tileWidth * ratio;
            double x = grid != null ? grid.get(start).x * WORLD_SCALE - tileWidth / 2 : -3 * tileWidth;
            for (int j = start; j < i; j++) x += river.get(j).riichi() ? tileWidth * ratio : tileWidth;
            double z = grid != null
                ? grid.get(start).z * WORLD_SCALE - (tileWidth * ratio - depth) / 2
                : riverStart + row * tileWidth * ratio + depth / 2;
            rivers.put(discard.tile(), new RiverPose(side(seat), x + width / 2, z, standing));
            anchor(discard.tile(), side(seat), x + width / 2, z, thickness(tileWidth), tileWidth);
            if (discard.tile() == suppressed) continue;
            boolean focus = view.focus() != null && view.focus().tile() == discard.tile();
            if (focus || view.markTedashi() && !discard.tsumogiri())
                mesh.flat(side(seat), x - 2, z - depth / 2 - 2, x + width + 2, z + depth / 2 + 2, .2, MahjongUi.ACCENT);
            publicTile(discard.tile(), side(seat), x + width / 2, z, tileWidth, false, discard.riichi(),
                view.dimTsumogiri() && discard.tsumogiri());
        }
    }

    private void anchor(int tile, int side, double x, double z, double h, double width) {
        if (tile < 0) return;
        var p = TableProjection.seat(side, x, z, h);
        points.put(tile, new TableBoard.Point(Math.round(p.x()), Math.round(p.y())));
        var world = vertex(side, x, z, h);
        widths.put(tile, (int) Math.round(width * TableProjection.ZOOM * TableProjection.scale(world.z(), h)));
    }

    /** The moving tile lands using exactly the river's solid, camera and material. */
    void discard(GuiGraphicsExtractor graphics, int tile, TableHand.Point source, int sourceWidth,
                 double opponentX, boolean tsumogiri, boolean riichi, double fraction) {
        var target = rivers.get(tile);
        if (target == null) return;
        tile(tile, 0, 0, 0, tileWidth, false, riichi, false, 0);
        mesh.transformFrom(0, java.util.function.UnaryOperator.identity());
        anchor(tile, target.side(), target.x(), target.z(), thickness(tileWidth), tileWidth);
        double progress = ImmersiveMotion.smooth(fraction);
        double angle = riichi ? Math.PI / 2 * ImmersiveMotion.smooth((fraction - .65) / .35) : 0;
        mesh.paint(graphics, v -> {
            double localX = riichi ? v.z() : v.x(), localZ = riichi ? -v.x() : v.z();
            double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
            double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
            if (source == null) {
                double handZ = publicAreas.isEmpty() ? outerRail(target.side()) : ChineseTableLayout.handZ(dimensions) * WORLD_SCALE;
                double startH = target.standing() ? tileWidth * ratio * .55 : 0;
                double cx = opponentX + (target.x() - opponentX) * progress;
                double cz = handZ + (target.z() - handZ) * progress;
                double ch = startH * (1 - progress) + Math.sin(Math.PI * Math.clamp(fraction, 0, 1)) * (tsumogiri ? 20 : 42);
                return TableProjection.seat(target.side(), cx + x, cz + z, ch + v.h());
            }
            var end = TableProjection.seat(target.side(), target.x() + x, target.z() + z, v.h());
            double scale = sourceWidth / (double) tileWidth;
            var start = new TableProjection.Point((float) (source.x() + localX * scale),
                (float) (source.y() + localZ * scale + (thickness(tileWidth) - v.h())
                    / thickness(tileWidth) * Math.max(2, sourceWidth / 8)));
            return ImmersiveMotion.interpolate(start, end, progress, fraction, tsumogiri);
        }, face -> {
            double depth = 0;
            for (var v : face.vertices()) {
                double localX = riichi ? v.z() : v.x(), localZ = riichi ? -v.x() : v.z();
                double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
                double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
                var world = vertex(target.side(), target.x() + x, target.z() + z, v.h());
                depth += .694 * world.z() + .72 * world.h();
            }
            return depth / 4;
        }, false);
    }

    /** A river tile, a meld tile or an extracted tile, outlined while the viewer points at its kind in the hand. */
    private void publicTile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim) {
        tile(tile, side, x, z, width, back, sideways, dim, 0);
        if (!back && TableSettings.get().matches(tile, hovered)) mesh.outline(side, x, z, width, sideways, MahjongUi.POSITIVE);
    }

    private void tile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim, double h) {
        mesh.tile(tile, side, x, z, width, back, sideways, dim, h);
        anchor(tile, side, x, z, h + thickness(width), width);
    }
}
