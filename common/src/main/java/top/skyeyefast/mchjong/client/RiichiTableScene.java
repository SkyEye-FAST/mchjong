package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RiichiDiscard;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.WallLayout;
import top.skyeyefast.mchjong.world.TableGeometry;

/** One geometric description drives both the 3D meshes and the interaction anchors. */
public final class RiichiTableScene {
    public static final TileDimensions DIMENSIONS = TileDimensions.SMALL;
    public static final double HAND_Z = TableGeometry.FELT_HALF_WIDTH - DIMENSIONS.height() / 2.0 - .015;
    public static final double HAND_STEP = DIMENSIONS.width();
    public static final double DRAW_GAP = 0.035;
    public static final double MELD_RIGHT = TableGeometry.FELT_HALF_WIDTH - 1.0 / 16.0;
    public static final double HAND_MELD_GAP = 0.75 * DIMENSIONS.width();
    public static final double RIVER_STEP = DIMENSIONS.width();
    public static final double RIVER_ROW = DIMENSIONS.height();
    public static final double RIVER_Z = Math.max(TableIndicator.HALF_WIDTH, 2 * DIMENSIONS.width() + DIMENSIONS.height())
        + DIMENSIONS.height() / 2.0 + .01;
    public static final double WALL_STEP = RIVER_STEP;
    public static final double WALL_Z = Math.max(RIVER_Z + 3 * DIMENSIONS.height() + .02,
        9 * WALL_STEP + DIMENSIONS.height() / 2.0 + .015);
    public static final double HOLE_HALF = .105;
    public static final double HOLE_RIM = .015;
    public static final double HOLE_INDICATOR_Z = .22;
    /** The bag fits between the riichi deposits and leaves the indicators clear. */
    public static final double BAG_HALF = .12;
    static final double BAG_EMPTY_HEIGHT = .05;
    private static final double BAG_FULL_HEIGHT = .15;
    private static final double FLAT_CENTER = DIMENSIONS.depth() / 2.0;
    public enum Area { HAND, WALL, RIVER, MELD, NORTH, LOOSE }
    public record Piece(int tile, int seat, Area area, int index, Vec3 position, float yaw, boolean flat, boolean back) {}
    private RiichiTableScene() {}

    private static Piece piece(int tile, int seat, Area area, int index, double x, double y, double z,
            float additionalYaw, boolean flat, boolean back) {
        return new Piece(tile, seat, area, index, TableGeometry.orient(x, y, z, seat),
            seat * 90 + additionalYaw, flat, back);
    }

    private record Cell(double x, double z) {}

    public static List<Piece> build(RiichiView view) {
        return build(view, false);
    }

    public static List<Piece> build(RiichiView view, boolean console) {
        List<Piece> result = new ArrayList<>(200);
        if (view.handling() != null && (view.phase() == RiichiView.Phase.SHUFFLE
            || view.phase() == RiichiView.Phase.BUILD_WALL)) {
            int size = view.rules().sanma() ? 108 : 136;
            boolean bag = bagTable(view);
            var cells = looseCells(console || bag);
            // The bag is filled face up; the order of the tiles is drawn only after that.
            var faces = bag ? Tile.set(false, view.rules().redFives()) : null;
            for (int index = 0; index < size; index++) {
                int side = WallLayout.side(index, view.wallBreak(), size, view.rules().players());
                if ((view.handling().builtWalls() & 1 << side) == 0) {
                    var piece = loosePiece(view, index, side, size, cells);
                    result.add(faces == null ? piece : new Piece(faces.get(index), side, Area.LOOSE, index,
                        piece.position(), piece.yaw(), true, false));
                }
            }
        }
        double top = TableGeometry.FELT_Y;
        boolean openHands = view.openHands() && !view.exhaustiveDraw();
        for (int seat = 0; seat < view.seats().size(); seat++) {
            RiichiView.Seat player = view.seats().get(seat);
            var melds = new ArrayList<MeldLayout>(player.melds().size());
            double meldLeft = MELD_RIGHT;
            for (Meld meld : player.melds()) {
                var layout = MeldLayout.of(meld, seat);
                melds.add(layout);
                meldLeft -= layout.width();
            }
            // Stay centered whenever possible; move only far enough to clear the actual meld bounds.
            // Include the actual drawn tile and gap, without reserving empty meld or draw slots.
            boolean separateDraw = player.drawn() != Tile.ABSENT && !player.hand().isEmpty()
                && player.hand().get(player.hand().size() - 1) == player.drawn();
            int concealed = player.hand().size() - (separateDraw ? 1 : 0);
            double left = -Math.max(0, concealed - 1) * HAND_STEP / 2;
            if (!melds.isEmpty() && !player.hand().isEmpty()) {
                double handRight = left + (player.hand().size() - 1) * HAND_STEP
                    + (separateDraw ? DRAW_GAP : 0) + RIVER_STEP / 2;
                left += Math.min(0, meldLeft - HAND_MELD_GAP - handRight);
            }
            for (int i = 0; i < player.hand().size(); i++) {
                boolean drawn = separateDraw && i == player.hand().size() - 1;
                boolean declaration = view.focus() != null && view.focus().declaration()
                    && view.focus().seat() == seat && view.focus().index() == i;
                boolean flat = player.exposed() || declaration || openHands;
                result.add(piece(declaration ? view.focus().tile() : player.hand().get(i), seat, Area.HAND, i,
                    left + i * HAND_STEP + (drawn ? DRAW_GAP : 0), top + (flat ? FLAT_CENTER : DIMENSIONS.height() / 2), HAND_Z, 0, flat, false));
            }
            int riverSlot = 0;
            double riverX = -2.5 * RIVER_STEP;
            for (int i = 0; i < player.river().size(); i++) {
                RiichiDiscard discard = player.river().get(i);
                if (discard.called()) continue;
                if (riverSlot % 6 == 0) riverX = -2.5 * RIVER_STEP;
                double extra = discard.riichi() ? ((double) DIMENSIONS.height() - DIMENSIONS.width()) : 0;
                result.add(piece(discard.tile(), seat, Area.RIVER, i, riverX + extra / 2,
                    top + FLAT_CENTER, RIVER_Z + riverSlot / 6 * RIVER_ROW - extra / 2, discard.riichi() ? 90 : 0, true, false));
                riverX += RIVER_STEP + extra;
                riverSlot++;
            }
            double meldRight = MELD_RIGHT;
            for (int meldIndex = 0; meldIndex < melds.size(); meldIndex++) {
                MeldLayout layout = melds.get(meldIndex);
                double start = meldRight - layout.width();
                for (int i = 0; i < layout.parts().size(); i++) {
                    var part = layout.parts().get(i);
                    result.add(piece(part.tile(), seat, Area.MELD, meldIndex * 4 + i, start + part.x(),
                        top + FLAT_CENTER, HAND_Z + part.z(),
                        part.sideways() ? 90 : 0, true, part.back()));
                }
                meldRight = start;
            }
            // The north run shares the hand rail, clear of the adjacent player's right-corner melds.
            double northLeft = -HAND_Z + RIVER_ROW / 2 + .035;
            for (int i = 0; i < player.norths().size(); i++)
                result.add(piece(player.norths().get(i), seat, Area.NORTH, i, northLeft + (i + .5) * RIVER_STEP,
                    top + FLAT_CENTER, HAND_Z, 0, true, false));
        }
        int size = view.wall().size();
        if (size > 0) {
            if (view.rules().holeWall()) {
                int facing = Math.max(0, view.viewerSeat());
                addHoleIndicators(result, view, facing, true, top);
                addHoleIndicators(result, view, facing, false, top);
                if (bagTable(view) && view.handling().sourceSlot() >= 0) {
                    int packet = view.handling().packetSize();
                    for (int i = 0; i < packet; i++) result.add(piece(Tile.HIDDEN, view.turn(), Area.WALL,
                        view.handling().sourceSlot() + i, (i - (packet - 1) / 2.0) * DIMENSIONS.width(),
                        top + (bagHeight(view) + FLAT_CENTER), 0, 0, true, true));
                }
            } else {
                for (int i = 0; i < size; i++) {
                    if (view.wall().get(i) != Tile.ABSENT) result.add(wallPiece(view, i, false));
                }
            }
        }
        if (view.handling() != null && (view.phase() == RiichiView.Phase.HAND_END
            || view.phase() == RiichiView.Phase.MATCH_END)) {
            int[] collected = new int[4];
            double first = bagTable(view) ? RIVER_Z : .15;
            for (int i = 0; i < result.size(); i++) {
                Piece old = result.get(i);
                if (old.area() == Area.WALL || !view.seats().get(old.seat()).ready()) continue;
                int index = collected[old.seat()]++;
                Vec3 position = TableGeometry.orient((index % 6 - 2.5) * (DIMENSIONS.width() + .004),
                    top + (FLAT_CENTER + index / 18 * DIMENSIONS.depth()),
                    first + index / 6 % 3 * (DIMENSIONS.height() + .01), old.seat());
                result.set(i, new Piece(old.tile(), old.seat(), old.area(), old.index(), position,
                    old.yaw(), true, true));
            }
        }
        return List.copyOf(result);
    }

    private static List<Cell> looseCells(boolean console) {
        // Around a console the grid reaches out to the straight walls, keeping the pile two layers high.
        int columns = console ? 11 : 10, rows = console ? 9 : 7;
        var cells = new ArrayList<Cell>(columns * rows);
        for (int row = 0; row < rows; row++) for (int column = 0; column < columns; column++) {
            double x = (column - (columns - 1) / 2.0) * .135, z = (row - (rows - 1) / 2.0) * .17;
            if (!console || !TableIndicator.overlapsConsole(x, z, DIMENSIONS, 25, .01, .005))
                cells.add(new Cell(x, z));
        }
        return cells;
    }

    /** Scatter a complete set in shallow layers with hidden faces. */
    private static Piece loosePiece(RiichiView view, int index, int side, int size, List<Cell> cells) {
        // A stable permutation distributes each wall's share over the pile without exposing its order.
        int slot = index * 53 % size;
        Cell cell = cells.get(slot % cells.size());
        int layer = slot / cells.size();
        java.util.Random random = new java.util.Random(index * 193L + view.handNumber() * 71L
            + (view.phase() == RiichiView.Phase.SHUFFLE ? 0 : 3109));
        return new Piece(Tile.HIDDEN, side, Area.LOOSE, index,
            new Vec3(cell.x() + (random.nextDouble() - .5) * .02,
                TableGeometry.FELT_Y + (FLAT_CENTER + layer * DIMENSIONS.depth()),
                cell.z() + (random.nextDouble() - .5) * .02),
            (random.nextFloat() - .5f) * 50, true, true);
    }

    private static void addHoleIndicators(List<Piece> result, RiichiView view, int facing, boolean dora, double top) {
        int size = view.wall().size();
        var slots = new ArrayList<Integer>(5);
        for (int i = 0; i < 5; i++) {
            int slot = size - (dora ? 5 : 6) - 2 * i;
            if (slot >= 0 && view.wall().get(slot) >= 0) slots.add(slot);
        }
        // The bag and the tiles on its mouth hide the far side, so the dora indicators lie in front of them.
        double z = dora == bagTable(view) ? HOLE_INDICATOR_Z : -HOLE_INDICATOR_Z;
        for (int i = 0; i < slots.size(); i++) {
            int slot = slots.get(i);
            result.add(piece(view.wall().get(slot), facing, Area.WALL, slot,
                (i - (slots.size() - 1) / 2.0) * WALL_STEP, top + FLAT_CENTER, z, 0, true, false));
        }
    }

    /** Whether the tiles come from a bag that the players fill and draw from by hand, instead of the central hole. */
    static boolean bagTable(RiichiView view) { return view.rules().holeWall() && view.handling() != null; }

    /** The bag sinks as its tiles are drawn. */
    static double bagHeight(RiichiView view) {
        if (view.phase() == RiichiView.Phase.SHUFFLE || view.wall().isEmpty()) return BAG_EMPTY_HEIGHT;
        long tiles = view.wall().stream().filter(tile -> tile == Tile.HIDDEN).count();
        return BAG_EMPTY_HEIGHT + (BAG_FULL_HEIGHT - BAG_EMPTY_HEIGHT) * tiles / view.wall().size();
    }

    /** Hidden face-down source in the central hole or the bag mouth for Washizu mahjong deal and draw animations. */
    public static Piece holePiece(RiichiView view, int seat, int index) {
        return new Piece(Tile.HIDDEN, seat, Area.WALL, index,
            new Vec3(0, TableGeometry.FELT_Y + (bagTable(view) ? bagHeight(view) : -.08), 0), seat * 90, true, true);
    }

    /** Opaque tedashi comes from the middle hidden slot, never from a visible glass tile or the separate draw. */
    static int hiddenDiscardSlot(List<Integer> hand, int drawn, boolean tsumogiri) {
        if (tsumogiri && drawn != Tile.ABSENT) return hand.size() - 1;
        int limit = drawn != Tile.ABSENT ? hand.size() - 1 : hand.size();
        var hidden = new ArrayList<Integer>();
        for (int i = 0; i < limit; i++) if (hand.get(i) < 0) hidden.add(i);
        return hidden.isEmpty() ? Math.max(0, (hand.size() - 1) / 2) : hidden.get((hidden.size() - 1) / 2);
    }

    /** A complete wall is reconstructed with hidden sentinels, never guessed tile identities. */
    public static Piece wallPiece(RiichiView view, int index, boolean complete) {
        int size = view.wall().size();
        int stacksPerSide = size / (view.rules().sanma() ? 6 : 8);
        int stack = WallLayout.stack(index, view.wallBreak(), size);
        int seat = stack / stacksPerSide;
        int column = stack % stacksPerSide;
        int tile = view.wall().get(index);
        int mate = view.wall().get(index ^ 1);
        if (complete) {
            if (tile == Tile.ABSENT) tile = Tile.HIDDEN;
            if (mate == Tile.ABSENT) mate = Tile.HIDDEN;
        }
        // Live draws advance from the front; replacements and indicators count from the back.
        // Visibility must not change layers (in particular when both dora and ura are shown).
        boolean upper = mate != Tile.ABSENT && index % 2 == (index < size - 14 ? 0 : 1);
        return piece(tile, seat, Area.WALL, index, (column - (stacksPerSide - 1) / 2.0) * WALL_STEP,
            TableGeometry.FELT_Y + (FLAT_CENTER + (upper ? DIMENSIONS.depth() : 0)), WALL_Z, 0, true, tile < 0);
    }
}
