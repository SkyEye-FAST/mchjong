package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.client.ReplayPresentation.*;
import static top.skyeyefast.mchjong.client.TableBoardState.wind;
import static top.skyeyefast.mchjong.engine.ZungJungDefinition.ZUNG_JUNG;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.ChineseTableModel.*;
import top.skyeyefast.mchjong.client.TableBoardState.*;
import top.skyeyefast.mchjong.client.TableResultState.Row;
import top.skyeyefast.mchjong.client.TableResultState.Win;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.text.CountedText;

/** Projects Zung Jung positions, receipts and replay frames onto the shared table. */
final class ZungJungTableAdapter {
    private static final int STACKS = ZungJungWallLayout.STACKS_PER_SIDE;

    private ZungJungTableAdapter() {}

    static ChineseTableModel model(ZungJungView view) {
        var wall = new Wall(view.wall(), IntStream.range(0, ZungJungWallLayout.SLOTS).mapToObj(slot ->
            new WallSlot(ZungJungWallLayout.side(slot), ZungJungWallLayout.column(slot), STACKS,
                ZungJungWallLayout.layer(slot) == ZungJungWallLayout.Layer.UPPER)).toList());
        return new ChineseTableModel(board(view, view.viewerSeat()), TileDimensions.LARGE, wall, handling(view),
            new LooseTiles(view.handNumber() * 71L, true),
            view.phase() == ZungJungGame.Phase.TURN || view.phase() == ZungJungGame.Phase.REACTION, true);
    }

    private static Handling handling(ZungJungView view) {
        var state = view.handling();
        List<Integer> sources = List.of();
        if (state != null && state.packetSize() > 0) {
            int source = state.sourceSlot();
            if (view.phase() == ZungJungGame.Phase.DEAL) {
                var plan = ZungJungWallLayout.initialDeal(view.opening());
                int offset = IntStream.range(0, plan.size()).filter(i -> plan.get(i).slot() == source).findFirst().orElseThrow();
                sources = plan.subList(offset, offset + state.packetSize()).stream().map(ZungJungWallLayout.Take::slot).toList();
            } else sources = List.of(source);
        }
        return new Handling(view.phase().name(), view.actions().stream().map(action -> action.type().name()).toList(),
            state, sources, ChineseTableLayout.wallZ(TileDimensions.LARGE, STACKS, STACKS / 2), 2);
    }

    /** Zung Jung has no prevailing wind, so the label counts hands without naming a round wind. */
    static Component handLabel(int handNumber) {
        return Component.translatable("zung_jung.mchjong.indicator_round", handNumber);
    }

    static List<Row> rows(ZungJungHandScore score) {
        var rows = score.awards().stream().map(award -> new Row(Component.translatable("zung_jung.mchjong.pattern." + award.id()),
            points(award.points()), null)).toList();
        return rows.isEmpty() ? List.of(new Row(Component.translatable("zung_jung.mchjong.chicken_hand"), points(score.points()), null)) : rows;
    }

    static Component points(int points) {
        return CountedText.of("zung_jung.mchjong.points", 0, points);
    }

    private static TableBoardState board(ZungJungView view, int viewer) {
        var seats = view.seats().stream().map(s -> new TableBoardState.Seat(s.points(), s.hand(), s.drawn(), s.melds(), s.river().stream()
            .map(d -> new Discard(d.tile(), d.called(), false, d.drawn())).toList(),
            List.of(), view.result() != null, ZUNG_JUNG)).toList();
        return new TableBoardState(viewer, 4, view.dealer(), view.handNumber() - 1, -1, -1, view.turn(), view.remaining(), seats,
            view.focus() == null ? null : new Focus(view.focus().tile()), false, false, view.result() != null,
            CountedText.of("zung_jung.mchjong.hand", 1, view.handNumber(), view.remaining()),
            new Indicator(handLabel(view.handNumber()), view.seats().stream().map(seat -> wind(seat.wind() - Tile.EAST)).toList()));
    }

    static TableResultState result(ZungJungView game, List<TableParticipant> participants, int viewer) {
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var seat = game.seats().get(i);
            var player = participants.get(i);
            return new TableResultState.Seat(seat.points(), seat.hand(), seat.melds(),
                seat.hand().stream().anyMatch(tile -> tile >= 0), RoomMembers.name(player.name()),
                player.id() != null, player.bot(), player.entityBot(), Component.empty(), ZUNG_JUNG);
        }).toList();
        List<Win> wins = List.of();
        List<Component> payments = List.of();
        var win = game.result().win();
        if (win != null) {
            var score = win.score();
            var rows = rows(score);
            var source = switch (win.context().method()) {
                case SELF_DRAW -> Component.translatable("zung_jung.mchjong.action.self_drawn");
                case DISCARD -> Component.translatable("zung_jung.mchjong.win_from_discard", seats.get(win.fromSeat()).name());
                case ROBBING_KONG -> Component.translatable("zung_jung.mchjong.win_from_kong", seats.get(win.fromSeat()).name());
            };
            wins = List.of(new Win(win.winner(), win.tile(), source, points(score.points()), rows,
                Component.empty(), null, List.of(), List.of()));
            if (win.fromSeat() >= 0 && score.points() > 25) {
                int responsible = win.responsibleSeat();
                payments = List.of(responsible < 0
                    ? Component.translatable("zung_jung.mchjong.split_payment", points(score.points()))
                    : Component.translatable("zung_jung.mchjong.responsible_payment", seats.get(responsible).name(),
                        points(-game.result().deltas().get(responsible))));
            }
        }
        return new TableResultState(Component.translatable(wins.isEmpty() ? "result.mchjong.exhaustive" : "zung_jung.mchjong.results"),
            viewer, seats, wins, List.of(), game.result().deltas(), TableResultState.ranks(seats), List.of(), List.of(), payments,
            win == null ? List.of() : TableResultState.singleWinnerTransfers(win.winner(), game.result().deltas()), game.dealer(), 0, true);
    }

    static List<String> between(ZungJungView before, ZungJungView after) {
        if (after.revision() <= before.revision() || before.viewerSeat() != after.viewerSeat()
            || before.handNumber() != after.handNumber()) return List.of();
        var effects = new ArrayList<String>();
        for (int seat = 0; seat < 4; seat++) {
            var old = before.seats().get(seat);
            var next = after.seats().get(seat);
            TableAudio.tiles(effects, old.river().size(), next.river().size(), old.drawn(), next.drawn(),
                old.hand().size(), next.hand().size(), old.melds(), next.melds());
        }
        if (before.result() == null && after.result() != null) {
            var win = after.result().win();
            effects.add(win == null ? "draw_end" : win.fromSeat() < 0 ? "tsumo" : "ron");
            effects.add("score_reveal");
        }
        return List.copyOf(effects);
    }

    static ReplayPresentation replay(ReplayMatch match, int index) {
        var hand = match.payload(ZungJungReplay.class).hands().get(index);
        var timeline = ZungJungReplayPlayback.timeline(match, index);
        var frames = new ArrayList<Frame>(timeline.size());
        var decisions = new ArrayList<Decision>();
        for (int cursor = 0; cursor < timeline.size(); cursor++) {
            var frame = timeline.get(cursor);
            var view = frame.view();
            var move = frame.move();
            Component caption = Component.translatable("replay.mchjong.initial");
            if (move != null) {
                var type = move.action().type();
                boolean onTurn = timeline.get(cursor - 1).view().phase() == ZungJungGame.Phase.TURN;
                caption = caption(match, move.seat(), ZungJungTableControls.actionKey(type, onTurn));
                switch (type) {
                    case CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG, WIN, PASS -> decisions.add(new Decision(cursor - 1, move.seat()));
                    default -> {}
                }
            }
            frames.add(new Frame(board(view, 0).replay(0), caption, view.result() != null, List.of(), cursor, view.replacementsTaken()));
        }
        var drawOrder = IntStream.range(0, ZungJungWallLayout.SLOTS).boxed().toList();
        var offsets = new int[ZungJungWallLayout.SLOTS];
        var wall = drawOrder.stream().map(offset -> {
            int slot = ZungJungWallLayout.drawSlot(hand.deal().opening(), offset);
            offsets[slot] = offset;
            return hand.deal().wall().get(slot);
        }).toList();
        var sides = IntStream.range(0, 4).mapToObj(seat -> IntStream.range(0, STACKS * 2).mapToObj(i ->
            offsets[ZungJungWallLayout.slot(seat, i % STACKS, ZungJungWallLayout.Layer.values()[i / STACKS])]).toList()).toList();
        return new ReplayPresentation(List.copyOf(frames), List.copyOf(decisions), result(timeline.get(timeline.size() - 1).view(), participants(match), 0),
            wall, sides, wall.size() - ZungJungWallLayout.DEAD_WALL, List.of(), List.of(), drawOrder);
    }
}
