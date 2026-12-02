package top.skyeyefast.mchjong.hongkong.client;

import static top.skyeyefast.mchjong.hongkong.engine.HongKongDefinition.HONG_KONG;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.ChineseTableLayout;
import top.skyeyefast.mchjong.client.ChineseTableModel;
import top.skyeyefast.mchjong.client.ChineseTableModel.Handling;
import top.skyeyefast.mchjong.client.ChineseTableModel.LooseTiles;
import top.skyeyefast.mchjong.client.ChineseTableModel.Wall;
import top.skyeyefast.mchjong.client.ChineseTableModel.WallSlot;
import top.skyeyefast.mchjong.client.ReplayPresentation;
import top.skyeyefast.mchjong.client.RoomMembers;
import top.skyeyefast.mchjong.client.TableAudio;
import top.skyeyefast.mchjong.client.TableBoardState;
import top.skyeyefast.mchjong.client.TableResultState;
import top.skyeyefast.mchjong.client.TileDimensions;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableParticipant;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.hongkong.engine.HongKongGame;
import top.skyeyefast.mchjong.hongkong.engine.HongKongReplay;
import top.skyeyefast.mchjong.hongkong.engine.HongKongReplayPlayback;
import top.skyeyefast.mchjong.hongkong.engine.HongKongView;
import top.skyeyefast.mchjong.hongkong.engine.HongKongWallLayout;
import top.skyeyefast.mchjong.hongkong.engine.HongKongWinContext;
import top.skyeyefast.mchjong.text.CountedText;

/** Projects Hong Kong positions, receipts and replay frames onto the shared Chinese table. */
final class HongKongTableAdapter {
    private HongKongTableAdapter() {}

    static ChineseTableModel model(HongKongView view) {
        int size = view.wall().size();
        int stacks = HongKongWallLayout.stacks(size);
        var wall = new Wall(view.wall(), IntStream.range(0, size).mapToObj(slot ->
            new WallSlot(HongKongWallLayout.side(size, slot), HongKongWallLayout.column(size, slot), stacks,
                HongKongWallLayout.layer(slot) == HongKongWallLayout.Layer.UPPER)).toList());
        return new ChineseTableModel(board(view, view.viewerSeat()), TileDimensions.LARGE, wall, handling(view, size, stacks),
            new LooseTiles(view.handNumber() * 71L, true),
            view.phase() == HongKongGame.Phase.TURN || view.phase() == HongKongGame.Phase.REACTION, true);
    }

    private static Handling handling(HongKongView view, int size, int stacks) {
        var state = view.handling();
        List<Integer> sources = List.of();
        if (state != null && state.packetSize() > 0) {
            int source = state.sourceSlot();
            if (view.phase() == HongKongGame.Phase.DEAL) {
                var plan = HongKongWallLayout.initialDeal(size, view.opening());
                int offset = IntStream.range(0, plan.size()).filter(i -> plan.get(i).slot() == source).findFirst().orElseThrow();
                sources = plan.subList(offset, offset + state.packetSize()).stream().map(HongKongWallLayout.Take::slot).toList();
            } else sources = List.of(source);
        }
        return new Handling(view.phase().name(), view.actions().stream().map(action -> action.type().name()).toList(),
            state, sources, ChineseTableLayout.wallZ(TileDimensions.LARGE, stacks, stacks / 2), 3);
    }

    static Component round(int hand) {
        String wind = List.of("east", "south", "west", "north").get((hand - 1) / 4);
        return Component.translatable("hong_kong.mchjong.round", Component.translatable("wind.mchjong." + wind), (hand - 1) % 4 + 1);
    }

    static Component pattern(String id) { return Component.translatable("hong_kong.mchjong.pattern." + id); }
    static Component faan(int faan) { return Component.translatable("hong_kong.mchjong.faan", faan); }

    private static TableBoardState board(HongKongView view, int viewer) {
        var seats = view.seats().stream().map(seat -> new TableBoardState.Seat(seat.points(), seat.hand(), seat.drawn(),
            seat.melds(), seat.river().stream().map(d -> new TableBoardState.Discard(d.tile(), d.called(), false, d.drawn())).toList(),
            seat.flowers().stream().map(FlowerTile::id).toList(), view.result() != null, HONG_KONG)).toList();
        int hand = view.handNumber();
        var label = round(hand);
        var indicator = new TableBoardState.Indicator(label,
            view.seats().stream().map(seat -> TableBoardState.wind(seat.wind() - Tile.EAST)).toList());
        return new TableBoardState(viewer, 4, view.dealer(), hand - 1, -1, -1, view.turn(), view.remaining(), seats,
            view.focus() == null ? null : new TableBoardState.Focus(view.focus().tile()), false, false, view.result() != null,
            label, indicator);
    }

    static TableResultState result(HongKongView game, List<TableParticipant> participants, int viewer) {
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var seat = game.seats().get(i);
            var player = participants.get(i);
            var flowers = game.rules().flowers()
                ? Component.translatable("hong_kong.mchjong.flowers", seat.flowers().size()) : Component.empty();
            return new TableResultState.Seat(seat.points(), seat.hand(), seat.melds(),
                seat.hand().stream().anyMatch(tile -> tile >= 0), RoomMembers.name(player.name()),
                player.id() != null, player.bot(), player.entityBot(), flowers, HONG_KONG);
        }).toList();
        var result = game.result();
        var deltas = result.deltas();
        List<TableResultState.Win> wins = List.of();
        var payments = new ArrayList<Component>();
        var win = result.win();
        if (win != null) {
            var score = win.score();
            var method = win.context().method();
            var rows = score.awards().stream()
                .map(award -> new TableResultState.Row(pattern(award.id()), faan(award.faan()), null)).toList();
            var source = switch (method) {
                case SELF_DRAW -> Component.translatable(score.shape() == null
                    ? "hong_kong.mchjong.action.flower_win" : "hong_kong.mchjong.action.self_drawn");
                case DISCARD -> Component.translatable("hong_kong.mchjong.win_from_discard", seats.get(win.fromSeat()).name());
                case ROB_ADDED_KONG, ROB_CONCEALED_KONG -> Component.translatable("hong_kong.mchjong.win_from_kong", seats.get(win.fromSeat()).name());
            };
            wins = List.of(new TableResultState.Win(win.winner(), win.tile(), source, faan(score.faan()), rows,
                Component.empty(), null, List.of(), List.of()));
            for (int seat = 0; seat < deltas.size(); seat++) {
                int delta = deltas.get(seat);
                if (delta >= 0) continue;
                String key = method == HongKongWinContext.Method.SELF_DRAW && seat == win.responsibleSeat()
                    ? "hong_kong.mchjong.liability_payment" : "hong_kong.mchjong.payment";
                payments.add(Component.translatable(key, seats.get(seat).name(), seats.get(win.winner()).name(),
                    CountedText.of("hong_kong.mchjong.points", 0, -delta)));
            }
        }
        return new TableResultState(Component.translatable(wins.isEmpty() ? "result.mchjong.exhaustive" : "hong_kong.mchjong.results"),
            viewer, seats, wins, deltas, TableResultState.ranks(seats), List.of(), List.of(), List.copyOf(payments));
    }

    static List<String> between(HongKongView before, HongKongView after) {
        if (after.revision() <= before.revision() || before.viewerSeat() != after.viewerSeat()
            || before.handNumber() != after.handNumber()) return List.of();
        var effects = new ArrayList<String>();
        for (int seat = 0; seat < 4; seat++) {
            var old = before.seats().get(seat);
            var next = after.seats().get(seat);
            TableAudio.tiles(effects, old.river().size(), next.river().size(), old.drawn(), next.drawn(),
                old.hand().size(), next.hand().size(), old.melds(), next.melds());
            if (next.flowers().size() > old.flowers().size()) effects.add("tile_call");
        }
        if (before.result() == null && after.result() != null) effects.add("score_reveal");
        return List.copyOf(effects);
    }

    static ReplayPresentation replay(ReplayMatch match, int index) {
        var deal = match.payload(HongKongReplay.class).hands().get(index).deal();
        var timeline = HongKongReplayPlayback.timeline(match, index);
        var frames = new ArrayList<ReplayPresentation.Frame>(timeline.size());
        var decisions = new ArrayList<ReplayPresentation.Decision>();
        for (int cursor = 0; cursor < timeline.size(); cursor++) {
            var frame = timeline.get(cursor);
            var view = frame.view();
            var move = frame.move();
            Component caption = Component.translatable("replay.mchjong.initial");
            if (move != null) {
                var type = move.action().type();
                caption = ReplayPresentation.caption(match, move.seat(),
                    HongKongTableControls.actionKey(type, timeline.get(cursor - 1).view()));
                switch (type) {
                    case CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG, WIN, FLOWER_WIN, PASS ->
                        decisions.add(new ReplayPresentation.Decision(cursor - 1, move.seat()));
                    default -> {}
                }
            }
            frames.add(new ReplayPresentation.Frame(board(view, 0).replay(0), caption, view.result() != null,
                List.of(), cursor, view.replacementsTaken()));
        }
        int size = deal.wall().size();
        int stacks = HongKongWallLayout.stacks(size);
        var drawOrder = IntStream.range(0, size).boxed().toList();
        var offsets = new int[size];
        var wall = drawOrder.stream().map(offset -> {
            int slot = HongKongWallLayout.drawSlot(size, deal.opening(), offset);
            offsets[slot] = offset;
            return deal.wall().get(slot);
        }).toList();
        var sides = IntStream.range(0, 4).mapToObj(seat -> IntStream.range(0, stacks * 2).mapToObj(i ->
            offsets[HongKongWallLayout.slot(size, seat, i % stacks, HongKongWallLayout.Layer.values()[i / stacks])]).toList()).toList();
        return new ReplayPresentation(List.copyOf(frames), List.copyOf(decisions),
            result(timeline.get(timeline.size() - 1).view(), ReplayPresentation.participants(match), 0), wall, sides, size,
            List.of(), List.of(), drawOrder);
    }
}
