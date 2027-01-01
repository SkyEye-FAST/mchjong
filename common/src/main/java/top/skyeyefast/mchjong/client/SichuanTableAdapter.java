package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.client.ReplayPresentation.*;
import static top.skyeyefast.mchjong.client.TableResultState.ranks;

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
import top.skyeyefast.mchjong.network.SichuanTablePayloads;
import top.skyeyefast.mchjong.text.CountedText;

/** Adapts Sichuan views and replay frames to shared table presentation. */
final class SichuanTableAdapter {
    private SichuanTableAdapter() {}

    static ChineseTableModel model(SichuanView view) {
        var slots = new WallSlot[view.wall().slots().size()];
        boolean eastWest = view.wall().eastWestLongWall();
        for (int seat = 0; seat < 4; seat++) {
            int stacks = SichuanWallLayout.stacks(seat, eastWest);
            for (int column = 0; column < stacks; column++) {
                slots[SichuanWallLayout.slot(seat, column, 0, eastWest)] = new WallSlot(seat, column, stacks, true);
                slots[SichuanWallLayout.slot(seat, column, 1, eastWest)] = new WallSlot(seat, column, stacks, false);
            }
        }
        return new ChineseTableModel(board(view), TileDimensions.LARGE, new Wall(view.wall().slots(), List.of(slots)), handling(view),
            new LooseTiles(view.handNumber() * 71L, false),
            view.phase() == SichuanGame.Phase.TURN || view.phase() == SichuanGame.Phase.REACTION, false);
    }

    private static Handling handling(SichuanView view) {
        var handling = view.handling();
        var sources = new ArrayList<Integer>();
        var wall = view.wall();
        if (handling != null && handling.packetSize() > 0 && wall.die1() > 0) {
            var traversal = SichuanWallLayout.traversal(wall.dealer(), wall.die1(), wall.die2(), wall.eastWestLongWall());
            // The dealer's jump takes the first and third tiles beyond the last full packet.
            if (handling.packetSize() == 2) { sources.add(traversal.get(48)); sources.add(traversal.get(52)); }
            else for (int index = 0; index < traversal.size() && sources.size() < handling.packetSize(); index++)
                if (wall.slots().get(traversal.get(index)) != Tile.ABSENT) sources.add(traversal.get(index));
        }
        return new Handling(view.phase().name(), view.actions().stream().map(action -> action.type().name()).toList(),
            handling, sources, ChineseTableLayout.wallZ(TileDimensions.LARGE, 14, 7), 2);
    }

    static TableBoardState board(SichuanView view) {
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var s = view.seats().get(i);
            return new TableBoardState.Seat(view.scores().get(i), s.hand(), s.drawn(), s.melds(), s.river().stream()
                .map(d -> new Discard(d.tile(), d.claimed(), false, false)).toList(), List.of(), view.result() != null, MahjongVariant.SICHUAN);
        }).toList();
        return new TableBoardState(view.viewerSeat(), 4, view.dealer(), view.handNumber() - 1, -1, -1, view.turn(), view.wall().remaining(), seats,
            view.focus() < 0 ? null : new Focus(view.focus()), false, false, view.result() != null,
            CountedText.of("sichuan.mchjong.hand", 2, view.handNumber(), view.rules().matchHands(), view.wall().remaining()),
            new Indicator(SichuanTablePayloads.roundCaption(view),
                view.seats().stream().map(SichuanTableAdapter::voidLabel).toList()));
    }

    private static TableBoardState replayBoard(SichuanReplayPlayback.Frame frame, int viewer) {
        var state = frame.state();
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var p = frame.seats().get(i);
            return new TableBoardState.Seat(frame.scores().get(i), p.hand(), p.drawn(), p.melds(), p.river().stream()
                .map(d -> new Discard(d.tile(), d.claimed(), false, false)).toList(), List.of(), true, MahjongVariant.SICHUAN);
        }).toList();
        return new TableBoardState(viewer, 4, state.wall().dealer(), 0, -1, -1, state.turn(), (int) state.wall().slots().stream().filter(t -> t != Tile.ABSENT).count(), seats,
            state.focus() < 0 ? null : new Focus(state.focus()), true, true, true, Component.empty(),
            new Indicator(SichuanTablePayloads.roundCaption(state.handNumber(), state.rules().matchHands()),
                frame.seats().stream().map(SichuanTableAdapter::voidLabel).toList()));
    }

    private static Component voidLabel(SichuanView.Seat seat) {
        return seat.won() ? Component.translatable("sichuan.mchjong.won").withStyle(style -> style.withColor(MahjongUi.POSITIVE))
            : seat.voidSuit() < 0 ? Component.literal("—") : Component.translatable("sichuan.mchjong.suit." + seat.voidSuit() + ".short");
    }

    public record Claim(int tile, int supplier, List<Integer> winners) {
        public Claim { winners = List.copyOf(winners); }
    }

    static List<Claim> claims(SichuanView view) {
        var claims = new ArrayList<Claim>();
        for (var win : view.winners()) if (!win.selfDraw()) {
            if (claims.stream().anyMatch(claim -> claim.tile() == win.tile() && claim.supplier() == win.supplier())) continue;
            claims.add(new Claim(win.tile(), win.supplier(), view.winners().stream()
                .filter(other -> !other.selfDraw() && other.tile() == win.tile() && other.supplier() == win.supplier())
                .map(SichuanView.Winner::seat).toList()));
        }
        return List.copyOf(claims);
    }

    static Component status(SichuanView.Seat player) {
        var label = Component.translatable(player.voidSuit() < 0 ? "sichuan.mchjong.void_pending"
            : "sichuan.mchjong.suit." + player.voidSuit());
        if (player.won()) label = Component.translatable("ui.mchjong.annotation", label, Component.translatable("sichuan.mchjong.won"));
        return label;
    }

    static List<Row> rows(SichuanRules rules, SichuanSettlement.Score score) {
        var rows = new ArrayList<Row>();
        if (score.patterns().isEmpty()) rows.add(new Row(Component.translatable("sichuan.mchjong.fan.basic"), Component.empty(), null));
        for (var f : score.patterns().stream().distinct().toList()) {
            long count = score.patterns().stream().filter(other -> other == f).count();
            String key = f == SichuanSettlement.Fan.ROOT && !rules.separateKongFan() ? "root_with_kong" : f.name().toLowerCase(Locale.ROOT);
            rows.add(new Row(Component.translatable("sichuan.mchjong.fan." + key), Component.literal("×" + count), null));
        }
        return List.copyOf(rows);
    }

    static Component total(SichuanSettlement.Score score) {
        return total(score.fan(), score.value());
    }

    static Component total(int fan, int value) {
        return Component.translatable("sichuan.mchjong.fan_value", fan, value);
    }

    static TableResultState result(SichuanRules rules, SichuanSettlement.Result result, List<SichuanView.Seat> players,
                                   List<Integer> scores, int viewer, int dealer, List<TableParticipant> participants) {
        var seats = IntStream.range(0, 4).mapToObj(i -> {
            var s = players.get(i); var p = participants.get(i);
            var name = p.entityBot() ? RoomMembers.name(p.name()) : Component.literal(p.name());
            return new Seat(scores.get(i), s.hand(), s.melds(), true, name, p.id() != null, p.bot(), p.entityBot(),
                result.exhaustive() ? Component.translatable("sichuan.mchjong.draw." + result.drawStatus().get(i).name().toLowerCase(Locale.ROOT))
                    : status(s), MahjongVariant.SICHUAN);
        }).toList();
        var wins = result.wins().stream().map(w -> new Win(w.seat(), w.tile(), Component.translatable(w.selfDraw() ? "sichuan.mchjong.self_draw" : w.robbingKong()
                ? "sichuan.mchjong.robbing_kong" : "sichuan.mchjong.discard_win").append("  ").append(seats.get(w.supplier()).name()),
                total(w.score()), rows(rules, w.score()), Component.empty(), null, List.of(), List.of())).toList();
        var payments = result.ledger().stream().<Component>map(entry -> {
            Component text = CountedText.of("sichuan.mchjong.payment_row", 4, entry.id() + 1,
                Component.translatable("sichuan.mchjong.payment." + entry.type().name().toLowerCase(Locale.ROOT)), participants.get(entry.payer()).name(),
                entry.recipient() < 0 ? Component.translatable("sichuan.mchjong.competition") : seats.get(entry.recipient()).name(), entry.amount());
            if (entry.relatedEntry() >= 0) text = Component.translatable("ui.mchjong.annotation", text,
                Component.translatable("sichuan.mchjong.related", entry.relatedEntry() + 1));
            return text;
        }).toList();
        var transfers = result.ledger().stream().filter(entry -> entry.recipient() >= 0)
            .map(entry -> new PointTransfer(entry.payer(), entry.recipient(), entry.amount())).toList();
        List<List<Integer>> drawWaits = result.exhaustive() ? IntStream.range(0, seats.size()).mapToObj(seat -> {
            if (result.drawStatus().get(seat) != SichuanSettlement.DrawStatus.READY) return List.<Integer>of();
            var player = players.get(seat);
            return SichuanHandAnalyzer.waits(player.hand(), player.melds(), player.voidSuit(), rules).stream()
                .map(kind -> kind * 4).toList();
        }).toList() : List.of();
        return new TableResultState(Component.translatable(result.exhaustive() ? "sichuan.mchjong.exhaustive" : "sichuan.mchjong.three_winners"),
            viewer, seats, wins, drawWaits, result.deltas(), ranks(seats), List.of(), List.of(), payments, transfers, dealer, 0, true);
    }

    static List<String> between(SichuanView before, SichuanView after) {
        if (before == null || after == null || after.revision() <= before.revision()
            || before.viewerSeat() != after.viewerSeat() || before.handNumber() != after.handNumber()) return List.of();
        var effects = new ArrayList<String>();
        for (int seat = 0; seat < 4; seat++) {
            var old = before.seats().get(seat); var next = after.seats().get(seat);
            TableAudio.tiles(effects, old.river().size(), next.river().size(), old.drawn(), next.drawn(),
                old.hand().size(), next.hand().size(), old.melds(), next.melds());
        }
        if (after.winners().size() > before.winners().size())
            effects.add(after.winners().get(before.winners().size()).selfDraw() ? "tsumo" : "ron");
        if (before.result() == null && after.result() != null) {
            if (after.result().exhaustive()) effects.add("draw_end");
            effects.add("score_reveal");
        }
        return List.copyOf(effects);
    }

    static ReplayPresentation replay(ReplayMatch match, int index) {
        var h = match.payload(SichuanReplay.class).hands().get(index); var timeline = SichuanReplayPlayback.timeline(match, index);
        var frames = timeline.frames().stream().map(f -> {
            var e = f.event(); String key = e == null ? "replay.mchjong.initial" : switch (e.kind()) {
                case VOID_SUIT, VOID_SUITS -> "sichuan.mchjong.action.void_suit";
                case DRAW -> "sichuan.mchjong.action.draw";
                case DISCARD -> "sichuan.mchjong.action.discard";
                case RESPONSE -> "sichuan.mchjong.responded";
                case PASS -> "sichuan.mchjong.action.pass";
                case PUNG -> "sichuan.mchjong.action.pung";
                case KONG -> "sichuan.mchjong.action.discard_kong";
                case ADDED_KONG -> "sichuan.mchjong.action.added_kong";
                case WIN -> "sichuan.mchjong.action.win";
                case PAYMENT -> "sichuan.mchjong.payment." + f.state().ledger().get(e.ledgerId()).type().name().toLowerCase(Locale.ROOT);
                case SETTLEMENT -> "sichuan.mchjong.results";
            };
            var label = e != null && e.kind() == SichuanReplayHand.Kind.SETTLEMENT
                ? Component.translatable(key, f.state().handNumber())
                : caption(match, e == null ? -1 : e.seat(), key);
            return new Frame(replayBoard(f, 0), label, f.state().result() != null,
                List.of(), e == null ? 0 : e.actionCursor(), 0);
        }).toList();
        var cursors = frames.stream().map(Frame::rawCursor).toList(); var decisions = new ArrayList<Decision>();
        for (int i = 0; i < h.decisions().size(); i++) { var d = h.decisions().get(i);
            if (d.options().size() > 1 || switch (d.options().get(d.selected()).type()) { case DRAW, DISCARD, PASS -> false; default -> true; }) decisions.add(new Decision(beforeAction(cursors, i + 1), d.seat())); }
        var sides = new ArrayList<List<Integer>>();
        for (int seat = 0; seat < 4; seat++) { var side = new ArrayList<Integer>();
            for (int layer = 0; layer < 2; layer++) for (int stack = 0; stack < SichuanWallLayout.stacks(seat, h.opening().eastWestLongWall()); stack++)
                side.add(SichuanWallLayout.slot(seat, stack, layer, h.opening().eastWestLongWall()));
            sides.add(List.copyOf(side)); }
        var last = timeline.frames().get(timeline.frames().size() - 1);
        return new ReplayPresentation(frames, List.copyOf(decisions), result(match.payload(SichuanReplay.class).rules(), h.result(), last.seats(), h.finalPoints(), 0,
            h.opening().dealer(), participants(match)), h.opening().slots(), List.copyOf(sides), 108, List.of(), List.of(),
            SichuanWallLayout.traversal(h.opening().dealer(), h.opening().die1(), h.opening().die2(), h.opening().eastWestLongWall()));
    }
}
