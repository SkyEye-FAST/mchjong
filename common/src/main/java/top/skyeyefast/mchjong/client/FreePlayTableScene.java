package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.client.ChineseTableScene.Area;
import top.skyeyefast.mchjong.client.ChineseTableScene.Piece;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.FreePlayTablePayloads;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Shared 3D geometry, board projection and tile face helpers for free play tables. */
final class FreePlayTableScene {
    private record Cached(FreePlayView view, FreePlayProfile profile, List<Integer> order, boolean console, List<Piece> pieces) {}

    // Rendering, picking and the hand bounds all ask for the scene every frame; rebuild it only when it can differ.
    private static final Map<MahjongTableBlockEntity, Cached> SCENES = new WeakHashMap<>();

    private FreePlayTableScene() {}

    /** The pieces of the table's current view, shared by the renderer, the animation and world picking. */
    static List<Piece> pieces(MahjongTableBlockEntity table, FreePlaySession.View view, FreePlayProfile profile) {
        boolean console = table.hasElectronicScorer();
        var handOrder = FreePlayHandOrder.of(table);
        var order = handOrder.ordered(view.table(), view.tableId(), view.incarnation()).stream()
            .map(FreePlayView.HandTile::index).toList();
        var cached = SCENES.get(table);
        if (cached != null && cached.view() == view.table() && cached.profile() == profile && cached.console() == console
            && cached.order().equals(order)) return cached.pieces();
        var pieces = build(view.table(), profile, handOrder, view.tableId(), view.incarnation(), console);
        SCENES.put(table, new Cached(view.table(), profile, order, console, pieces));
        return pieces;
    }

    static TileDimensions dimensions(FreePlayProfile profile) {
        return ClientVariantDefinitions.get(profile.variant()).tileDimensions();
    }

    static TileData tileData(int physicalId, TileMaterial material) {
        if (Tile.isFlower(physicalId)) {
            return new TileData(TileData.FIRST_FLOWER + FlowerTile.of(physicalId).ordinal(), material, false);
        }
        return new TileData(Tile.kind(physicalId), material, Tile.red(physicalId));
    }

    static int artwork(int physicalId) {
        if (Tile.isFlower(physicalId)) return 37 + FlowerTile.of(physicalId).ordinal();
        return TileMesh.face(physicalId);
    }

    static Component tileLabel(int physicalId, TileFacePreset preset) {
        if (physicalId < 0) return Component.empty();
        return tileData(physicalId, TileMaterial.BONE)
            .label(TableSettings.get().tileLabels == TableSettings.TileLabels.MPSZ, preset);
    }

    static int wallRemaining(FreePlayView view) {
        int remaining = 0;
        for (int tile : view.wall()) if (tile != Tile.ABSENT) remaining++;
        return remaining;
    }

    static long seatScore(FreePlayView view, FreePlayProfile profile, int seat) {
        long raw = view.holdings().isEmpty() ? profile.startingBalance() : view.holdings().get(seat);
        return profile.medium().displayScore(raw);
    }

    private static List<Piece> build(FreePlayView view, FreePlayProfile profile, FreePlayHandOrder handOrder,
                             UUID tableId, UUID incarnation, boolean console) {
        var dimensions = dimensions(profile);
        double width = dimensions.width(), height = dimensions.height(), depth = dimensions.depth();
        int seatCount = view.seatCount();
        int tileCount = view.wall().size();

        var riverPieces = new ArrayList<Piece>();
        var riverBounds = new ArrayList<ChineseTableLayout.Bounds>();
        double riverLeft = -Math.max(TableIndicator.HALF_WIDTH - width / 2.0, 2.5 * width);
        double riverNear = Math.max(TableIndicator.HALF_WIDTH, 2 * width + height) + height / 2.0 + .005;
        for (int seat = 0; seat < seatCount; seat++) {
            var river = view.seats().get(seat).river();
            double riverX = riverLeft;
            for (int i = 0; i < river.size(); i++) {
                if (i % 6 == 0) riverX = riverLeft;
                int row = i / 6;
                var discard = river.get(i);
                double extra = discard.sideways() ? height - width : 0;
                double x = riverX + extra / 2.0;
                double z = riverNear + row * height - extra / 2.0;
                riverPieces.add(piece(dimensions, discard.tile(), seat, Area.RIVER, discard.index(),
                    x, depth / 2.0, z, discard.sideways() ? 90 : 0, true, false));
                riverBounds.add(ChineseTableLayout.box(x, z, discard.sideways() ? height : width,
                    discard.sideways() ? width : height, seat));
                riverX += width + extra;
            }
        }

        var result = new ArrayList<Piece>(tileCount);
        var rails = new TiltedWallLayout[seatCount];
        for (int slot = 0; slot < tileCount; slot++) {
            int tile = view.wall().get(slot);
            if (tile == Tile.ABSENT) continue;
            int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, slot);
            int column = FreePlayWallLayout.stackOfSlot(seatCount, tileCount, slot);
            boolean upper = FreePlayWallLayout.layerOfSlot(slot) == FreePlayWallLayout.UPPER;
            var rail = rails[side];
            if (rail == null) {
                int stacks = FreePlayWallLayout.stacks(seatCount, tileCount, side);
                rails[side] = rail = TiltedWallLayout.compact(stacks, width, height);
            }
            var pos = rail.position(column);
            boolean faceDown = tile == Tile.HIDDEN;
            var base = piece(dimensions, tile, side, Area.WALL, slot,
                pos.x, (upper ? 1.5 : .5) * depth, pos.z, rail.yaw(), true, faceDown);
            result.add(new Piece(tile, side, Area.WALL, slot,
                ChineseTableLayout.clearOfRivers(base.position(), base.yaw(), riverBounds, dimensions),
                base.yaw(), true, faceDown, dimensions));
        }

        var occupied = new ArrayList<ChineseTableLayout.Bounds>();
        for (var wallPiece : result) {
            occupied.add(ChineseTableLayout.bounds(wallPiece.position(), wallPiece.yaw(), wallPiece.flat(), dimensions));
        }
        occupied.add(new ChineseTableLayout.Bounds(Vec3.ZERO, 0, 2 * TableIndicator.HALF_WIDTH, 2 * TableIndicator.HALF_WIDTH));
        occupied.addAll(riverBounds);

        double handZ = ChineseTableLayout.handZ(dimensions);
        for (int seat = 0; seat < seatCount; seat++) {
            var player = view.seats().get(seat);
            boolean revealed = player.revealed();
            var melds = new ArrayList<MeldLayout>(player.melds().size());
            for (var meld : player.melds()) {
                melds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions));
            }
            var orderedHand = seat == view.viewerSeat() && handOrder != null
                ? handOrder.ordered(view, tableId, incarnation)
                : player.hand();
            int handCount = player.handCount();
            var publicArea = ChineseTableLayout.freePlayPublicArea(melds, player.flowers().size(), handCount, revealed,
                seat, occupied, dimensions, view.handSize());

            if (seat == view.viewerSeat() || revealed) {
                for (int i = 0; i < orderedHand.size(); i++) {
                    var handTile = orderedHand.get(i);
                    result.add(piece(dimensions, handTile.tile(), seat, Area.HAND, handTile.index(),
                        publicArea.handLeft() + i * width, (revealed ? depth : height) / 2.0, handZ, 0, revealed, false));
                }
            } else {
                for (int i = 0; i < handCount; i++) {
                    result.add(piece(dimensions, Tile.HIDDEN, seat, Area.HAND, i,
                        publicArea.handLeft() + i * width, height / 2.0, handZ, 0, false, false));
                }
            }

            for (int group = 0; group < melds.size(); group++) {
                var layout = melds.get(group);
                var origin = publicArea.melds().get(group);
                for (int index = 0; index < layout.parts().size(); index++) {
                    var part = layout.parts().get(index);
                    result.add(piece(dimensions, part.tile(), seat, Area.MELD, group * 4 + index,
                        origin.x + part.x(), depth / 2.0, origin.z + part.z(), part.sideways() ? 90 : 0, true, part.back()));
                }
            }
            for (int index = 0; index < player.flowers().size(); index++) {
                var origin = publicArea.flowers().get(index);
                var flower = player.flowers().get(index);
                result.add(piece(dimensions, flower.tile(), seat, Area.FLOWER, flower.index(),
                    origin.x, depth / 2.0, origin.z, 0, true, false));
            }
        }
        result.addAll(riverPieces);
        result.addAll(looseTiles(view, dimensions, console));
        return List.copyOf(result);
    }

    private static List<Piece> looseTiles(FreePlayView view, TileDimensions dimensions, boolean console) {
        if (view.looseCount() <= 0) return List.of();
        int tileCount = view.wall().size();
        int seatCount = view.seatCount();
        double depth = dimensions.depth();
        var cells = new ArrayList<Vec3>(72);
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 12; column++) {
                double x = (column - 5.5) * .12, z = (row - 2.5) * .19;
                if (!console || !TableIndicator.overlapsConsole(x, z, dimensions, 25, 0, .005)) {
                    cells.add(new Vec3(x, 0, z));
                }
            }
        }
        var result = new ArrayList<Piece>(view.looseCount());
        long seed = view.shuffled() ? 3109L : 0L;
        int stride = looseStride(tileCount);
        int placed = 0;
        for (int index = 0; index < tileCount && placed < view.looseCount(); index++) {
            int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, index);
            if ((view.builtSides() & (1 << side)) != 0) continue;
            int slot = (int) ((long) index * stride % tileCount);
            var cell = cells.get(slot % cells.size());
            int layer = slot / cells.size();
            var random = new Random(index * 193L + seed);
            result.add(new Piece(Tile.HIDDEN, side, Area.LOOSE, index,
                new Vec3(cell.x, TableGeometry.FELT_Y + depth / 2.0 + layer * depth, cell.z),
                (random.nextFloat() - .5f) * 50, true, true, dimensions));
            placed++;
        }
        return result;
    }

    private static int looseStride(int tileCount) {
        if (tileCount <= 1) return 1;
        // Keep 53 for built-in sizes while ensuring every index lands on a distinct slot for multiples of 53.
        int stride = 53;
        while (gcd(stride, tileCount) != 1) stride++;
        return stride;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int next = a % b;
            a = b;
            b = next;
        }
        return a;
    }

    static TableBoardState boardState(FreePlayView view, FreePlayProfile profile, FreePlayHandOrder handOrder,
                                      UUID tableId, UUID incarnation) {
        var dimensions = dimensions(profile);
        int seatCount = view.seatCount();
        var seats = new ArrayList<TableBoardState.Seat>(seatCount);
        for (int seat = 0; seat < seatCount; seat++) {
            var player = view.seats().get(seat);
            boolean revealed = player.revealed();
            List<Integer> hand;
            if (seat == view.viewerSeat() && handOrder != null) {
                hand = handOrder.ordered(view, tableId, incarnation).stream().map(FreePlayView.HandTile::tile).toList();
            } else if (seat == view.viewerSeat() || revealed) {
                hand = player.hand().stream().map(FreePlayView.HandTile::tile).toList();
            } else {
                hand = Collections.nCopies(player.handCount(), Tile.HIDDEN);
            }
            var customMelds = new ArrayList<MeldLayout>(player.melds().size());
            var boardMelds = new ArrayList<MeldLayout>(player.melds().size());
            for (var meld : player.melds()) {
                customMelds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions));
                boardMelds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions,
                    source -> TableBoard.side(source, view.viewerSeat(), seatCount)));
            }
            var river = new ArrayList<TableBoardState.Discard>(player.river().size());
            for (var discard : player.river()) {
                river.add(new TableBoardState.Discard(discard.tile(), false, discard.sideways(), false));
            }
            var flowers = player.flowers().stream().map(FreePlayView.Flower::tile).toList();
            seats.add(new TableBoardState.Seat(seatScore(view, profile, seat), hand, Tile.ABSENT, List.of(),
                river, flowers, revealed, profile.variant(), customMelds, boardMelds, view.handSize()));
        }
        boolean riichi = profile.variant() == MahjongVariant.RIICHI;
        var markers = view.markers();
        return new TableBoardState(view.viewerSeat(), seatCount, markers.dealer(), markers.roundWind() * seatCount,
            riichi ? markers.repeatCount() : -1, riichi ? view.centreSticks() : 0, -1, wallRemaining(view),
            // Free play has no claim window, so no discard waits for a response.
            seats, null,
            false, false, false, FreePlayTablePayloads.roundCaption(profile.variant(), markers), null);
    }

    private static Piece piece(TileDimensions dimensions, int tile, int seat, Area area, int index,
                               double x, double height, double z, float yaw, boolean flat, boolean back) {
        return new Piece(tile, seat, area, index, TableGeometry.orient(x, TableGeometry.FELT_Y + height, z, seat),
            seat * 90 + yaw, flat, back, dimensions);
    }
}
