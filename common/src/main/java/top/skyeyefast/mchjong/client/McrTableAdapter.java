package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.client.ReplayPresentation.*;
import static top.skyeyefast.mchjong.client.TableResultState.ranks;
import static top.skyeyefast.mchjong.client.TableBoardState.wind;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.ChineseTableModel.*;
import top.skyeyefast.mchjong.client.TableBoardState.*;
import top.skyeyefast.mchjong.client.TableResultState.Row;
import top.skyeyefast.mchjong.client.TableResultState.Seat;
import top.skyeyefast.mchjong.client.TableResultState.Win;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.network.McrTablePayloads;
import top.skyeyefast.mchjong.text.CountedText;

/** Adapts MCR views and replay frames to shared table presentation. */
final class McrTableAdapter {
    private McrTableAdapter() {}

    static ChineseTableModel model(McrView view) {
        var wall = new Wall(view.wall(), IntStream.range(0, McrWallLayout.SLOTS).mapToObj(slot -> {
            int stack = McrWallLayout.stackOfSlot(slot);
            return new WallSlot(McrWallLayout.seat(stack), McrWallLayout.column(stack), McrWallLayout.STACKS_PER_SIDE,
                McrWallLayout.layer(slot) == McrWallLayout.Layer.UPPER);
        }).toList());
        return new ChineseTableModel(board(view), TileDimensions.LARGE, wall, handling(view),
            new LooseTiles(view.handNumber() * 71L, true),
            view.phase() == McrGame.Phase.TURN || view.phase() == McrGame.Phase.REACTION, true);
    }

    private static Handling handling(McrView view) {
        var handling = view.handling();
        var sources = new ArrayList<Integer>();
        if (handling != null && handling.packetSize() > 0) {
            int source = handling.sourceSlot();
            if (view.phase() == McrGame.Phase.DEAL) {
                var plan = McrWallLayout.initialDeal(view.opening());
                int offset = IntStream.range(0, plan.size()).filter(i -> plan.get(i).slot() == source).findFirst().orElseThrow();
                for (int i = offset; i < plan.size() && plan.get(i).seat() == view.turn(); i++) sources.add(plan.get(i).slot());
            } else sources.add(source);
        }
        return new Handling(view.phase().name(), view.actions().stream().map(action -> action.type().name()).toList(),
            handling, sources, ChineseTableLayout.wallZ(TileDimensions.LARGE, McrWallLayout.STACKS_PER_SIDE, 8), 2);
    }

    static TableBoardState board(McrView view) { return board(view, view.viewerSeat()); }
    static TableBoardState board(McrView view, int viewer) {
        var seats = view.seats().stream().map(s -> new TableBoardState.Seat(s.points(), s.hand(), s.drawn(), s.melds(), s.river().stream()
            .map(McrTableAdapter::discard).toList(), s.flowers(), view.result() != null, MahjongVariant.MCR)).toList();
        return new TableBoardState(viewer, 4, view.dealer(), view.handNumber() - 1, -1, -1, view.turn(), view.remaining(), seats,
            view.focus() == null ? null : new Focus(view.focus().tile()), false, false, view.result() != null,
            CountedText.of("mcr.mchjong.hand", 1, view.handNumber(), view.remaining()),
            new Indicator(McrTablePayloads.roundCaption(view),
                IntStream.range(0, 4).mapToObj(i -> wind(Math.floorMod(i - view.dealer(), 4))).toList()));
    }

    static Discard discard(McrDiscard discard) {
        return new Discard(discard.tile(), discard.called(), false, discard.tsumogiri());
    }

    private static Seat seat(TableBoardState.Seat seat, TableParticipant p, Component status) {
        var name = p.entityBot() ? RoomMembers.name(p.name()) : Component.literal(p.name());
        return new Seat(seat.points(), seat.hand(), seat.melds(), true, name, p.id() != null,
            p.bot(), p.entityBot(), status, seat.variant());
    }
    static TableResultState result(McrView game, List<TableParticipant> participants) { return result(game, participants, game.viewerSeat()); }
    static TableResultState result(McrView game, List<TableParticipant> participants, int viewer) {
        var board = board(game, viewer);
        var seats = IntStream.range(0, 4).mapToObj(i -> seat(board.seats().get(i), participants.get(i),
            Component.translatable("mcr.mchjong.flowers", game.seats().get(i).flowers().size()))).toList();
        var wins = new ArrayList<Win>();
        var transfers = new ArrayList<PointTransfer>();
        var deltas = new ArrayList<>(game.result().deltas());
        if (game.result() instanceof McrSettlement.Win w) {
            transfers.addAll(TableResultState.singleWinnerTransfers(w.winner(), w.deltas()));
            wins.add(new Win(w.winner(), w.tile(), w.fromSeat() < 0 ? Component.translatable("mcr.mchjong.action.self_drawn")
                : Component.translatable("mcr.mchjong.win_from", seats.get(w.fromSeat()).name()),
                total(w.score()), rows(w.score()), Component.empty(), null, List.of(), List.of()));
        }
        var handPenalties = game.penalties().stream().filter(p -> p.handNumber() == game.handNumber()).toList();
        for (var penalty : handPenalties) for (int seat = 0; seat < deltas.size(); seat++) {
            int delta = penalty.deltas().get(seat);
            deltas.set(seat, deltas.get(seat) + delta);
            if (delta > 0) transfers.add(new PointTransfer(penalty.offender(), seat, delta));
        }
        var penalties = handPenalties.stream().<Component>map(p ->
            Component.translatable("mcr.mchjong.penalty", participants.get(p.offender()).name(), p.deltas().get(p.offender()))).toList();
        return new TableResultState(Component.translatable(wins.isEmpty() ? "mcr.mchjong.draw_result" : "mcr.mchjong.results"),
            viewer, seats, wins, List.of(), deltas, ranks(seats), List.of(), List.of(), penalties, transfers, game.dealer(), 0, true);
    }

    static List<Row> rows(McrHandScore score) {
        return score.fans().stream().map(f -> new Row(Component.translatable("mcr.mchjong.fan." + (f.mixedKongPair() ? "mixed_kong_pair" : f.id().toLowerCase(Locale.ROOT)))
            .append(" ×" + f.count()), Component.literal(Integer.toString(f.points())), null)).toList();
    }

    static Component total(McrHandScore score) { return total(score.totalFan()); }
    static Component total(int fan) { return Component.translatable("mcr.mchjong.total_fan", fan); }

    static List<String> between(McrView before, McrView after) {
        if (before == null || after == null || after.revision() <= before.revision()
            || before.viewerSeat() != after.viewerSeat() || before.handNumber() != after.handNumber()) return List.of();
        var effects = new ArrayList<String>();
        for (int seat = 0; seat < 4; seat++) {
            var old = before.seats().get(seat); var next = after.seats().get(seat);
            TableAudio.tiles(effects, old.river().size(), next.river().size(), old.drawn(), next.drawn(),
                old.hand().size(), next.hand().size(), old.melds(), next.melds());
            if (next.flowers().size() > old.flowers().size()) effects.add("tile_call");
        }
        if (before.result() == null && after.result() != null) {
            if (after.result() instanceof McrSettlement.Win w) effects.add(w.fromSeat() < 0 ? "tsumo" : "ron");
            else effects.add("draw_end");
            effects.add("score_reveal");
        }
        return List.copyOf(effects);
    }

    static ReplayPresentation replay(ReplayMatch match, int index) {
        var h = match.payload(McrReplay.class).hands().get(index); var timeline = McrReplayPlayback.timeline(match, index);
        var frames = timeline.frames().stream().map(f -> {
            var e = f.event(); String key = e == null ? "replay.mchjong.initial" : switch (e.kind()) {
                case DRAW -> "mcr.mchjong.action.draw";
                case FLOWER_REPLACEMENT -> "mcr.mchjong.action.replace_flower";
                case DISCARD -> "mcr.mchjong.action.discard";
                case RESPONSE -> "mcr.mchjong.responded";
                case CHOW -> "mcr.mchjong.action.chow";
                case PUNG -> "mcr.mchjong.action.pung";
                case KONG -> "mcr.mchjong.action.melded_kong";
                case WIN -> "mcr.mchjong.action.win";
                case PASS -> "mcr.mchjong.action.pass";
                case WRONG_WIN -> "mcr.mchjong.win_forbidden";
                case SETTLEMENT -> "mcr.mchjong.results";
            };
            return new Frame(board(f.view(), 0).replay(0), caption(match, e == null ? -1 : e.seat(), key),
                f.view().result() != null, List.of(), e == null ? 0 : e.actionCursor(), 0);
        }).toList();
        var cursors = frames.stream().map(Frame::rawCursor).toList(); var decisions = new ArrayList<Decision>();
        for (int i = 0; i < h.decisions().size(); i++) { var d = h.decisions().get(i);
            if (d.options().size() > 1 || switch (d.options().get(d.selected()).type()) { case DRAW, DISCARD, REPLACE_FLOWER, PASS -> false; default -> true; }) decisions.add(new Decision(beforeAction(cursors, i + 1), d.seat())); }
        var sides = new ArrayList<List<Integer>>();
        for (int seat = 0; seat < 4; seat++) { var side = new ArrayList<Integer>();
            for (var layer : McrWallLayout.Layer.values()) for (int stack = 0; stack < 18; stack++) side.add(McrWallLayout.slot(McrWallLayout.stack(seat, stack), layer));
            sides.add(List.copyOf(side)); }
        return new ReplayPresentation(frames, List.copyOf(decisions), result(timeline.frames().get(timeline.frames().size() - 1).view(), participants(match), 0),
            h.wall(), List.copyOf(sides), h.wall().size(), List.of(), List.of(),
            IntStream.range(0, h.wall().size()).mapToObj(i -> McrWallLayout.drawSlot(h.opening(), i)).toList());
    }
}
