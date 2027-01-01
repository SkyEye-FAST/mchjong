package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.client.ReplayPresentation.*;
import static top.skyeyefast.mchjong.client.TableResultState.ranks;
import static top.skyeyefast.mchjong.client.TableBoardState.wind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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
import top.skyeyefast.mchjong.network.TaiwanTablePayloads;

/** Adapts Taiwan views and replay frames to shared table presentation. */
final class TaiwanTableAdapter {
    private TaiwanTableAdapter() {}

    static ChineseTableModel model(TaiwanSession.View view) {
        var game = view.game();
        int size = game.wall().size();
        int stacks = TaiwanWallLayout.stacks(size);
        var wall = new Wall(game.wall(), IntStream.range(0, size).mapToObj(slot ->
            new WallSlot(TaiwanWallLayout.side(size, slot), TaiwanWallLayout.stack(size, slot), stacks,
                TaiwanWallLayout.layer(slot) == TaiwanWallLayout.Layer.UPPER)).toList());
        return new ChineseTableModel(board(view), TileDimensions.TAIWAN, wall, handling(game),
            new LooseTiles(game.roundWind() * 71L + game.dealer() * 17L + game.continuation(), true),
            game.result() == null, true);
    }

    private static Handling handling(TaiwanView view) {
        var handling = view.handling();
        int size = view.wall().size();
        int stacks = TaiwanWallLayout.stacks(size);
        var sources = new ArrayList<Integer>();
        // Front packets run on through the dealer's opening, so a packet may wrap past the last slot.
        if (handling != null) for (int i = 0; i < handling.packetSize(); i++) {
            int slot = (handling.sourceSlot() + i) % size;
            sources.add(slot);
            // Replacements take a lower tile first; its stack is grabbed through the upper tile that covers it.
            if (TaiwanWallLayout.layer(slot) == TaiwanWallLayout.Layer.LOWER
                && view.wall().get(slot - 1) != Tile.ABSENT && !sources.contains(slot - 1)) sources.add(slot - 1);
        }
        return new Handling(view.phase().name(), view.actions().stream().map(action -> action.type().name()).toList(),
            handling, sources, ChineseTableLayout.wallZ(TileDimensions.TAIWAN, stacks, stacks / 2), 3);
    }

    static TableBoardState board(TaiwanSession.View view) {
        var game = view.game();
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var player = game.seats().get(i);
            var hand = i == game.recipient() ? player.concealed() : Collections.nCopies(player.concealedCount(), Tile.HIDDEN);
            return new TableBoardState.Seat(view.scores().get(i), hand, player.drawn(), player.melds(), player.river().stream()
                .map(t -> new Discard(t, false, false, false)).toList(), player.flowers().stream().map(FlowerTile::id).toList(), false, MahjongVariant.TAIWAN);
        }).toList();
        int dealer = game.dealer();
        int round = (game.roundWind() - Tile.EAST) * 4 + dealer;
        var caption = TaiwanTablePayloads.roundCaption(game);
        return new TableBoardState(game.recipient(), 4, dealer, round, -1, -1, game.turn(), game.drawable(), seats,
            game.focus() == null ? null : new Focus(game.focus().tile()), false, false, false, caption,
            new Indicator(caption, IntStream.range(0, 4).mapToObj(i -> wind(Math.floorMod(i - dealer, 4))).toList()));
    }

    private static TableBoardState replayBoard(TaiwanReplayPlayback.Frame frame) {
        var state = frame.state();
        var seats = IntStream.range(0,4).mapToObj(i -> {
            var p = state.players().get(i);
            int drawn = i == state.turn() && p.hand().contains(state.drawn()) ? state.drawn() : Tile.ABSENT;
            // The recording keeps tiles in the order they came. Sort them and leave the drawn tile at the end.
            var hand = p.hand().stream().sorted(Comparator.comparing((Integer tile) -> tile == drawn).thenComparing(tile -> tile)).toList();
            return new TableBoardState.Seat(frame.scores().get(i),hand,drawn,
                p.melds(),p.river().stream().map(t -> new Discard(t,false,false,false)).toList(),p.flowers().stream().map(FlowerTile::id).toList(),false,MahjongVariant.TAIWAN);
        }).toList();
        int dealer = state.opening().dealer();
        var label = TaiwanTablePayloads.roundCaption(state.roundWind() - Tile.EAST, dealer, state.continuation());
        return new TableBoardState(0,4,dealer,(state.roundWind()-Tile.EAST)*4+dealer,-1,-1,state.turn(),frame.drawable(),seats,
            state.offer() == null ? null : new Focus(state.offer().tile()),true,true,false,label,
            new Indicator(label,IntStream.range(0,4).mapToObj(i -> wind(Math.floorMod(i-dealer,4))).toList()));
    }

    static List<Row> rows(List<TaiwanHandAnalyzer.Award> awards, YakuSelection yakuSelection) {
        return awards.stream().map(a -> new Row(a.nativePattern() == null ? ClientYakuSets.awardName(yakuSelection, a.id(), null)
            : Component.translatable("taiwan.mchjong.pattern." + a.nativePattern().name().toLowerCase(Locale.ROOT)),
            Component.translatable("taiwan.mchjong.tai", a.tai()), null)).toList();
    }

    static TableResultState result(TaiwanSession.View view) {
        return result(board(view), view.game().result(), view.participants(), view.rules().yakuSelection());
    }
    static TableResultState result(TableBoardState board, TaiwanView.Result result, List<TableParticipant> participants, YakuSelection yakuSelection) {
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var s = board.seats().get(i); var p = participants.get(i);
            var name = p.entityBot() ? RoomMembers.name(p.name()) : Component.literal(p.name());
            return new Seat(s.points(), s.hand(), s.melds(), i == board.viewerSeat(), name, true, p.bot(), p.entityBot(),
                Component.translatable("taiwan.mchjong.flowers", s.norths().size()), MahjongVariant.TAIWAN);
        }).toList();
        var wins = new ArrayList<Win>();
        if (result.winner() != null) {
            var awards = new ArrayList<>(result.awards());
            if (result.flowerAward() != null) awards.add(result.flowerAward());
            wins.add(new Win(result.winner(), Tile.ABSENT, result.supplier() == null ? Component.translatable("taiwan.mchjong.action.self_drawn")
                : Component.translatable("taiwan.mchjong.win_from", seats.get(result.supplier()).name()),
                Component.translatable("taiwan.mchjong.tai", result.tai()), rows(awards, yakuSelection), Component.empty(), null, List.of(), List.of()));
        }
        var payments = result.transfers().stream().<Component>map(t -> Component.translatable("taiwan.mchjong.payment",
            seats.get(t.from()).name(), seats.get(t.to()).name(), t.amount(), t.base(), t.handTai(), t.dealerTai())).toList();
        var transfers = result.transfers().stream().filter(t -> t.amount() > 0)
            .map(t -> new PointTransfer(t.from(), t.to(), t.amount())).toList();
        return new TableResultState(Component.translatable(result.winner() == null ? "taiwan.mchjong.draw_result" : "taiwan.mchjong.results"),
            board.viewerSeat(), seats, wins, List.of(), result.deltas(), ranks(seats), List.of(), List.of(), payments, transfers, board.dealer(), 0, true);
    }

    static List<String> between(TaiwanSession.View before, TaiwanSession.View after) {
        if (before == null || after == null || after.revision() <= before.revision()
            || before.recipient() != after.recipient() || before.handNumber() != after.handNumber()) return List.of();
        var effects = new ArrayList<String>();
        for (int seat = 0; seat < 4; seat++) {
            var old = before.game().seats().get(seat); var next = after.game().seats().get(seat);
            TableAudio.tiles(effects, old.river().size(), next.river().size(), old.drawn(), next.drawn(),
                old.concealedCount(), next.concealedCount(), old.melds(), next.melds());
            if (next.flowers().size() > old.flowers().size()) effects.add("tile_call");
        }
        var result = after.game().result();
        if (before.game().result() == null && result != null) {
            effects.add(result.winner() != null ? result.supplier() == null ? "tsumo" : "ron" : "draw_end");
            effects.add("score_reveal");
        }
        return List.copyOf(effects);
    }

    static ReplayPresentation replay(ReplayMatch match, int index) {
        var hand = match.payload(TaiwanReplay.class).hands().get(index); var initial = hand.recording();
        var timeline = TaiwanReplayPlayback.timeline(match,index);
        var frames = timeline.frames().stream().map(f -> {
            var event = f.event();
            String key = switch (event.kind()) {
                case INITIAL -> "replay.mchjong.initial";
                case RESPONSE -> "taiwan.mchjong.responded";
                case DRAW -> "taiwan.mchjong.action.draw";
                case REPLACEMENT, FLOWER -> "taiwan.mchjong.action.replace_flower";
                case DISCARD -> "taiwan.mchjong.action.discard";
                case READY -> "taiwan.mchjong.action.ready_discard";
                case CHOW -> "taiwan.mchjong.action.chow";
                case PONG -> "taiwan.mchjong.action.pong";
                case OPEN_KONG -> "taiwan.mchjong.action.open_kong";
                case CONCEALED_KONG -> "taiwan.mchjong.action.concealed_kong";
                case ADDED_KONG, KONG_OFFER -> "taiwan.mchjong.action.added_kong";
                case WIN -> "taiwan.mchjong.action.win";
                case ROBBING_KONG -> "taiwan.mchjong.pattern.robbing_kong";
                case FLOWER_WIN -> "taiwan.mchjong.flower_win";
                case PASS -> "taiwan.mchjong.action.pass";
                case SETTLEMENT -> "taiwan.mchjong.results";
            };
            return new Frame(replayBoard(f),caption(match,event.kind() == TaiwanReplayHand.Kind.INITIAL ? -1 : event.seat(),key),
                event.kind() == TaiwanReplayHand.Kind.SETTLEMENT,List.of(),event.actionCursor(),0);
        }).toList();
        var cursors = frames.stream().map(Frame::rawCursor).toList(); var decisions = new ArrayList<Decision>();
        for (int i = 0; i < hand.decisions().size(); i++) {
            var decision = hand.decisions().get(i);
            decisions.add(new Decision(beforeAction(cursors,i+1),decision.seat()));
        }
        var sides = new ArrayList<List<Integer>>(); int size = initial.wall().size();
        for (int side = 0; side < 4; side++) {
            var slots = new ArrayList<Integer>();
            for (var layer : TaiwanWallLayout.Layer.values()) for (int stack = 0; stack < TaiwanWallLayout.stacks(size); stack++)
                slots.add(TaiwanWallLayout.slot(size,side,stack,layer));
            sides.add(List.copyOf(slots));
        }
        var result = hand.settlement(); var score = result.score(); var flower = result.flowerScore();
        var publicResult = new TaiwanView.Result(result.winner(),result.supplier(),score == null ? List.of() : score.awards(),
            flower == null ? null : flower.award(),flower != null ? flower.rawTai() : score == null ? 0 : score.rawTai(),
            flower != null ? flower.tai() : score == null ? 0 : score.tai(),result.transfers(),result.deltas(),result.nextDealer(),result.nextContinuation(),null);
        return new ReplayPresentation(frames,List.copyOf(decisions),result(frames.get(frames.size() - 1).board(),publicResult,participants(match),match.payload(TaiwanReplay.class).rules().yakuSelection()),
            initial.wall(),List.copyOf(sides),size,List.of(),List.of(),IntStream.range(0,size)
                .mapToObj(i -> TaiwanWallLayout.drawSlot(size,initial.opening().restore(),i)).toList());
    }
}
