package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Physical poses shared by rendering, animation and picking on Chinese mahjong tables. */
public final class ChineseTableScene {
    public enum Area { WALL, HAND, RIVER, MELD, FLOWER, LOOSE }

    public record Piece(int tile, int seat, Area area, int index, Vec3 position, float yaw,
                        boolean flat, boolean back, TileDimensions dimensions) {
        float pitch() { return flat ? back ? 90 : -90 : 0; }
    }

    private ChineseTableScene() {}

    private static Piece piece(TileDimensions dimensions, int tile, int seat, Area area, int index,
                               double x, double height, double z, float yaw, boolean flat, boolean back) {
        return new Piece(tile, seat, area, index, TableGeometry.orient(x, TableGeometry.FELT_Y + height, z, seat),
            seat * 90 + yaw, flat, back, dimensions);
    }

    static List<Piece> build(ChineseTableModel model) {
        return build(model, false);
    }

    static List<Piece> build(ChineseTableModel model, boolean console) {
        var dimensions = model.dimensions();
        double width = dimensions.width(), height = dimensions.height(), depth = dimensions.depth();
        var seats = model.board().seats();
        var rivers = seats.stream().map(player -> ChineseRiverLayout.of(player.river())).toList();
        var positions = ChineseTableLayout.rivers(rivers.stream().map(List::size).toList(), dimensions);
        var riverBounds = ChineseTableLayout.riverBounds(positions, dimensions);
        var result = new ArrayList<Piece>();
        var wall = model.wall();
        var rails = new TiltedWallLayout[seats.size()];
        for (int index = 0; index < wall.tiles().size(); index++) {
            int tile = wall.tiles().get(index);
            if (tile == Tile.ABSENT) continue;
            var slot = wall.slots().get(index);
            var rail = rails[slot.seat()];
            if (rail == null) rails[slot.seat()] = rail = TiltedWallLayout.compact(slot.stacks(), width, height);
            var position = rail.position(slot.column());
            var piece = piece(dimensions, tile, slot.seat(), Area.WALL, index,
                position.x, (slot.upper() ? 1.5 : .5) * depth, position.z, rail.yaw(), true, true);
            result.add(new Piece(tile, slot.seat(), Area.WALL, index,
                ChineseTableLayout.clearOfRivers(piece.position(), piece.yaw(), riverBounds, dimensions),
                piece.yaw(), true, true, dimensions));
        }

        var loose = looseTiles(model, console);
        // Some openings place the unbuilt tiles over space used by public groups.
        boolean looseBlocks = model.looseTiles().blocksPublicArea();
        if (looseBlocks) result.addAll(loose);
        var occupied = new ArrayList<ChineseTableLayout.Bounds>();
        for (var piece : result) occupied.add(ChineseTableLayout.bounds(piece.position(), piece.yaw(), piece.flat(), dimensions));
        occupied.add(new ChineseTableLayout.Bounds(Vec3.ZERO, 0, 2 * TableIndicator.HALF_WIDTH, 2 * TableIndicator.HALF_WIDTH));
        occupied.addAll(riverBounds);
        double handZ = ChineseTableLayout.handZ(dimensions);
        boolean reveal = model.board().layHandsOpen();
        for (int seat = 0; seat < seats.size(); seat++) {
            var player = seats.get(seat);
            var hand = player.hand();
            var indices = new ArrayList<>(IntStream.range(0, hand.size()).boxed().toList());
            boolean drawn = player.drawn() != Tile.ABSENT && !hand.isEmpty();
            int drawnIndex = drawn && player.drawn() >= 0 ? hand.indexOf(player.drawn()) : -1;
            if (drawnIndex >= 0) {
                indices.remove(Integer.valueOf(drawnIndex));
                indices.add(drawnIndex);
            }
            var melds = new ArrayList<MeldLayout>();
            for (var meld : player.melds()) melds.add(MeldLayout.of(meld, seat, player.variant(), reveal));
            var publicArea = ChineseTableLayout.publicArea(melds, player.norths().size(), hand.size(), drawn, reveal,
                seat, occupied, dimensions, player.variant());
            for (int index = 0; index < indices.size(); index++) {
                int original = indices.get(index);
                double gap = drawn && index == hand.size() - 1 ? RiichiTableScene.DRAW_GAP : 0;
                result.add(piece(dimensions, hand.get(original), seat, Area.HAND, original,
                    publicArea.handLeft() + (index * width + gap), (reveal ? depth : height) / 2, handZ, 0, reveal,
                    reveal && hand.get(original) < 0));
            }
            for (int group = 0; group < melds.size(); group++) {
                var layout = melds.get(group);
                var origin = publicArea.melds().get(group);
                for (int index = 0; index < layout.parts().size(); index++) {
                    var part = layout.parts().get(index);
                    result.add(piece(dimensions, part.tile(), seat, Area.MELD, group * 4 + index,
                        origin.x + part.x(), depth / 2, origin.z + part.z(), part.sideways() ? 90 : 0, true, part.back()));
                }
            }
            for (int index = 0; index < player.norths().size(); index++) {
                var position = publicArea.flowers().get(index);
                result.add(piece(dimensions, player.norths().get(index), seat, Area.FLOWER, index,
                    position.x, depth / 2, position.z, 0, true, false));
            }
        }
        for (int seat = 0; seat < seats.size(); seat++) for (int index = 0; index < rivers.get(seat).size(); index++) {
            var part = rivers.get(seat).get(index);
            var position = positions.get(seat).get(index);
            result.add(piece(dimensions, part.tile(), seat, Area.RIVER, part.historyIndex(),
                position.x, depth / 2, position.z, 0, true, false));
        }
        if (!looseBlocks) result.addAll(loose);
        return List.copyOf(result);
    }

    private static List<Piece> looseTiles(ChineseTableModel model, boolean console) {
        if (!model.handling().hasLooseTiles()) return List.of();
        var result = new ArrayList<Piece>();
        int size = model.wall().slots().size();
        int built = model.handling().state().builtWalls();
        double depth = model.dimensions().depth();
        var cells = new ArrayList<Vec3>(72);
        for (int row = 0; row < 6; row++) for (int column = 0; column < 12; column++) {
            double x = (column - 5.5) * .12, z = (row - 2.5) * .19;
            if (!console || !TableIndicator.overlapsConsole(x, z, model.dimensions(), 25, 0, .005))
                cells.add(new Vec3(x, 0, z));
        }
        for (int index = 0; index < size; index++) {
            int seat = model.wall().slots().get(index).seat();
            if ((built & 1 << seat) != 0) continue;
            int slot = index * 53 % size;
            var cell = cells.get(slot % cells.size());
            int layer = slot / cells.size();
            var random = new Random(index * 193L + model.looseTiles().seed());
            result.add(new Piece(Tile.HIDDEN, seat, Area.LOOSE, index,
                new Vec3(cell.x, TableGeometry.FELT_Y + depth / 2 + layer * depth, cell.z),
                (random.nextFloat() - .5f) * 50, true, true, model.dimensions()));
        }
        return result;
    }

    static List<Piece> immersive(ChineseTableModel model) {
        return build(model).stream().filter(piece -> piece.area() != Area.WALL).toList();
    }
}
