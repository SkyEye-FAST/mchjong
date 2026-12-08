package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Client-local auto-sort toggle and manual tile ordering per Chinese mahjong table. */
final class ChineseHandOrder {
    private static final Map<MahjongTableBlockEntity, ChineseHandOrder> ORDERS = new WeakHashMap<>();

    private boolean autoSort = true;
    private UUID tableId;
    private UUID incarnation;
    private int handNumber = -1;
    private final List<Integer> order = new ArrayList<>();
    private int version;

    private ChineseTableModel cachedInput;
    private boolean cachedAutoSort = true;
    private int cachedVersion = -1;
    private ChineseTableModel cachedOutput;

    private ChineseHandOrder() {}

    static ChineseHandOrder of(MahjongTableBlockEntity table) {
        return ORDERS.computeIfAbsent(table, ignored -> new ChineseHandOrder());
    }

    boolean autoSort() {
        return autoSort;
    }

    void toggleAutoSort(ChineseTableModel current, UUID id, UUID inc, int hand) {
        if (autoSort && current != null && current.board() != null) {
            seedFromBoard(current.board(), id, inc, hand);
        }
        autoSort = !autoSort;
        version++;
        cachedInput = null;
        cachedOutput = null;
    }

    boolean move(int source, int target, boolean after) {
        if (autoSort || source == target) return false;
        int targetIndex = order.indexOf(target);
        if (targetIndex < 0 || !order.remove(Integer.valueOf(source))) return false;
        int insertAt = order.indexOf(target) + (after ? 1 : 0);
        order.add(insertAt, source);
        version++;
        cachedInput = null;
        cachedOutput = null;
        return true;
    }

    ChineseTableModel apply(ChineseTableModel model, UUID id, UUID inc, int hand) {
        if (model == null || model.board() == null) return model;
        if (model == cachedInput && cachedAutoSort == autoSort && cachedVersion == version && cachedOutput != null) {
            return cachedOutput;
        }
        var board = model.board();
        int viewerSeat = board.viewerSeat();
        if (viewerSeat < 0 || viewerSeat >= board.seats().size()) {
            return cache(model, model);
        }
        resetIfNewHand(id, inc, hand);
        var player = board.seats().get(viewerSeat);
        var serverHand = player.hand();
        if (autoSort || serverHand.stream().anyMatch(t -> t < 0)) {
            seedOrder(serverHand, player.drawn());
            return cache(model, model);
        }

        reconcileOrder(serverHand, player.drawn());
        int drawn = !order.isEmpty() && order.get(order.size() - 1) == player.drawn() ? player.drawn() : Tile.ABSENT;
        var reorderedSeat = new TableBoardState.Seat(player.points(), List.copyOf(order), drawn,
            player.melds(), player.river(), player.norths(), player.exposed(), player.variant());
        var updatedSeats = new ArrayList<>(board.seats());
        updatedSeats.set(viewerSeat, reorderedSeat);
        var reorderedBoard = new TableBoardState(board.viewerSeat(), board.players(), board.dealer(), board.round(),
            board.honba(), board.riichiSticks(), board.turn(), board.remaining(), updatedSeats, board.focus(),
            board.markTedashi(), board.dimTsumogiri(), board.layHandsOpen(), board.roundLabel(), board.indicator());
        var output = new ChineseTableModel(reorderedBoard, model.dimensions(), model.wall(), model.handling(),
            model.looseTiles(), model.turnLamp(), model.seatWinds());
        return cache(model, output);
    }

    private void resetIfNewHand(UUID id, UUID inc, int hand) {
        if (!Objects.equals(tableId, id) || !Objects.equals(incarnation, inc) || handNumber != hand) {
            tableId = id;
            incarnation = inc;
            handNumber = hand;
            order.clear();
            version++;
            cachedInput = null;
            cachedOutput = null;
        }
    }

    private void seedFromBoard(TableBoardState board, UUID id, UUID inc, int hand) {
        int viewerSeat = board.viewerSeat();
        if (viewerSeat < 0 || viewerSeat >= board.seats().size()) return;
        resetIfNewHand(id, inc, hand);
        var player = board.seats().get(viewerSeat);
        if (player.hand().stream().noneMatch(t -> t < 0)) {
            seedOrder(player.hand(), player.drawn());
        }
    }

    private void seedOrder(List<Integer> hand, int drawn) {
        order.clear();
        for (int tile : hand) {
            if (tile != drawn) order.add(tile);
        }
        if (drawn >= 0 && hand.contains(drawn)) order.add(drawn);
    }

    private void reconcileOrder(List<Integer> serverHand, int drawn) {
        var present = new HashSet<>(serverHand);
        order.removeIf(tile -> !present.contains(tile));
        var tracked = new HashSet<>(order);
        boolean appendDrawn = false;
        for (int tile : serverHand) {
            if (tracked.contains(tile)) continue;
            if (tile == drawn) {
                appendDrawn = true;
            } else {
                order.add(tile);
                tracked.add(tile);
            }
        }
        if (appendDrawn && drawn >= 0 && !tracked.contains(drawn)) {
            order.add(drawn);
        }
    }

    private ChineseTableModel cache(ChineseTableModel input, ChineseTableModel output) {
        cachedInput = input;
        cachedAutoSort = autoSort;
        cachedVersion = version;
        cachedOutput = output;
        return output;
    }
}
