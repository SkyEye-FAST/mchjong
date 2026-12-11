package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Fixed-size public tiles use the space actually vacated by the physical wall. */
public final class ChineseTableLayout {
    static final double MELD_LEFT = -TableGeometry.FELT_HALF_WIDTH + .015;
    record Bounds(Vec3 center, float yaw, double width, double depth) {}
    record PublicArea(List<Vec3> melds, List<Vec3> flowers, double handLeft) {}
    private ChineseTableLayout() {}

    static double handZ(TileDimensions size) { return TableGeometry.FELT_HALF_WIDTH - size.height() / 2.0 - .015; }

    @VariantApi
    public static double wallZ(TileDimensions size, int stacks, int column) {
        return TiltedWallLayout.compact(stacks, size.width(), size.height()).position(column).z;
    }
    static Bounds bounds(Vec3 center, float yaw, boolean flat, TileDimensions size) {
        return new Bounds(center, yaw, size.width(), flat ? size.height() : size.depth());
    }

    static int handCapacity(MahjongVariant variant, int melds) {
        return ClientVariantDefinitions.get(variant).concealedHandSize() + 1 - 3 * melds;
    }

    /** Pack public tiles against the left rail, reserving room for a draw after the current melds. */
    static PublicArea publicArea(List<MeldLayout> layouts, int flowers, int handCount, boolean drawn, boolean flatHand,
                                 int seat, List<Bounds> occupied, TileDimensions size, MahjongVariant variant) {
        return publicArea(layouts, flowers, handCount, drawn, flatHand, seat, occupied, size,
            handCapacity(variant, layouts.size()), false);
    }

    /** Non-throwing variant for free play, where players may hold arbitrary numbers of melds and hand tiles. */
    static PublicArea freePlayPublicArea(List<MeldLayout> layouts, int flowers, int handCount, boolean flatHand,
                                         int seat, List<Bounds> occupied, TileDimensions size, int handSize) {
        int capacity = Math.max(handCount, Math.max(1, handSize + 1 - 3 * layouts.size()));
        return publicArea(layouts, flowers, handCount, false, flatHand, seat, occupied, size, capacity, true);
    }

    private static PublicArea publicArea(List<MeldLayout> layouts, int flowers, int handCount, boolean drawn, boolean flatHand,
                                         int seat, List<Bounds> occupied, TileDimensions size, int capacity, boolean allowOverflow) {
        double w = size.width(), h = size.height(), baseline = handZ(size);
        double handWidth = handCount * w + (drawn ? RiichiTableScene.DRAW_GAP : 0);
        double rackWidth = Math.max(0, capacity) * w + RiichiTableScene.DRAW_GAP;
        double rackLeft = -(rackWidth - w) / 2;
        double right = baseline - h / 2 - .025;
        double leftEdge = -right;
        double[] cursors = new double[5];
        Arrays.fill(cursors, leftEdge);
        int row = 0;
        var meldOrigins = new ArrayList<Vec3>();
        var flowerOrigins = new ArrayList<Vec3>();
        for (int group = 0; group < layouts.size() + flowers; group++) {
            if (group == layouts.size()) row = 0;
            boolean flower = group >= layouts.size();
            var layout = flower ? null : layouts.get(group);
            double width = flower ? w : layout.width();
            double minZ = flower ? -h / 2 : layout.parts().stream()
                .mapToDouble(part -> part.z() - (part.sideways() ? w : h) / 2).min().orElseThrow();
            double maxZ = h / 2;
            Vec3 origin = null;
            for (; row < cursors.length; row++) {
                double z = baseline - row * (h + .04);
                double end = row == 0 ? right - rackWidth - .04 : .45;
                for (double cursor = cursors[row]; cursor + width <= end + 1e-7; cursor += w / 4) {
                    var bound = box(cursor + width / 2, z + (minZ + maxZ) / 2, width, maxZ - minZ, seat);
                    if (!clear(bound, occupied)) continue;
                    origin = new Vec3(cursor, 0, z);
                    occupied.add(bound);
                    cursors[row] = cursor + width + (flower ? 0 : .02);
                    break;
                }
                if (origin != null) break;
            }
            if (origin == null) {
                if (!allowOverflow) throw new IllegalStateException("No public group fits for seat " + seat);
                int fallbackRow = Math.min(cursors.length - 1, Math.max(0, row));
                double cursor = cursors[fallbackRow];
                origin = new Vec3(cursor, 0, baseline - fallbackRow * (h + .04));
                cursors[fallbackRow] = cursor + width + (flower ? 0 : .02);
            }
            if (row == 0) rackLeft = Math.max(rackLeft, origin.x + width + .04 + w / 2);
            if (flower) flowerOrigins.add(origin.add(w / 2, 0, 0));
            else meldOrigins.add(origin);
        }
        if (handCount > 0)
            occupied.add(box(rackLeft + (rackWidth - w) / 2, baseline, rackWidth, flatHand ? h : size.depth(), seat));
        double handLeft = Math.max(-(handWidth - w) / 2, rackLeft);
        return new PublicArea(List.copyOf(meldOrigins), List.copyOf(flowerOrigins), handLeft);
    }

    /**
     * Places each seat's river on a fixed grid: the first column starts at the indicator's left edge and every
     * six tiles open a row toward the owner. Rivers never move aside; other pieces yield to them instead.
     * Positions are seat-local.
     */
    static List<List<Vec3>> rivers(List<Integer> counts, TileDimensions size) {
        double left = -TableIndicator.HALF_WIDTH + size.width() / 2.0;
        double near = TableIndicator.HALF_WIDTH + size.height() / 2.0 + .005;
        var result = new ArrayList<List<Vec3>>();
        for (int count : counts) {
            var seat = new ArrayList<Vec3>();
            for (int index = 0; index < count; index++)
                seat.add(new Vec3(left + ChineseRiverLayout.column(index) * size.width(), 0,
                    near + ChineseRiverLayout.row(index) * size.height()));
            result.add(List.copyOf(seat));
        }
        return List.copyOf(result);
    }

    static List<Bounds> riverBounds(List<List<Vec3>> rivers, TileDimensions size) {
        var result = new ArrayList<Bounds>();
        for (int seat = 0; seat < rivers.size(); seat++) for (var position : rivers.get(seat))
            result.add(box(position.x, position.z, size.width(), size.height(), seat));
        return result;
    }

    /**
     * Pushes a flat wall stack straight back toward its owner until it clears every river tile, as players move
     * stacks aside. Moving across the rail keeps the stack beside its neighbors.
     */
    static Vec3 clearOfRivers(Vec3 center, float yaw, List<Bounds> rivers, TileDimensions size) {
        var step = tangent(yaw - 90).scale(.005);
        while (true) {
            var bound = bounds(center, yaw, true, size);
            if (rivers.stream().noneMatch(river -> intersects(bound, river))) return center;
            center = center.add(step);
        }
    }

    static Bounds box(double x, double z, double width, double depth, int seat) {
        return new Bounds(TableGeometry.orient(x, 0, z, seat), seat * 90, width, depth);
    }

    private static boolean clear(Bounds candidate, List<Bounds> occupied) {
        double angle = Math.toRadians(candidate.yaw());
        double halfX = (candidate.width() * Math.abs(Math.cos(angle)) + candidate.depth() * Math.abs(Math.sin(angle))) / 2;
        double halfZ = (candidate.width() * Math.abs(Math.sin(angle)) + candidate.depth() * Math.abs(Math.cos(angle))) / 2;
        if (Math.abs(candidate.center().x) + halfX > TableGeometry.FELT_HALF_WIDTH - .005
            || Math.abs(candidate.center().z) + halfZ > TableGeometry.FELT_HALF_WIDTH - .005) return false;
        for (var obstacle : occupied) if (intersects(candidate, obstacle)) return false;
        return true;
    }

    private static boolean intersects(Bounds first, Bounds second) {
        var a = tangent(first.yaw()); var b = tangent(first.yaw() - 90);
        var c = tangent(second.yaw()); var d = tangent(second.yaw() - 90);
        var delta = second.center().subtract(first.center());
        for (var axis : List.of(a, b, c, d)) {
            double radius = (first.width() * Math.abs(a.dot(axis)) + first.depth() * Math.abs(b.dot(axis))
                + second.width() * Math.abs(c.dot(axis)) + second.depth() * Math.abs(d.dot(axis))) / 2;
            if (Math.abs(delta.dot(axis)) >= radius - 1e-7) return false;
        }
        return true;
    }

    private static Vec3 tangent(float yaw) {
        double angle = Math.toRadians(yaw);
        return new Vec3(Math.cos(angle), 0, -Math.sin(angle));
    }
}
