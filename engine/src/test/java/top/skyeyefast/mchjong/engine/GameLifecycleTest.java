package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import static org.junit.jupiter.api.Assertions.*;

class GameLifecycleTest {
    private static final Gson JSON = new Gson();
    private static final List<RiichiAction.Type> PRIORITY = List.of(RiichiAction.Type.TSUMO, RiichiAction.Type.RON, RiichiAction.Type.RIICHI,
        RiichiAction.Type.NUKI, RiichiAction.Type.CLOSED_KAN, RiichiAction.Type.ADDED_KAN, RiichiAction.Type.NEXT);

    static RiichiGame started(RiichiPreset rules, long seed) {
        return started(rules, seed, false);
    }

    @Test void calculatorRejectsRobbingAKongWhenTheWinnerAlreadyHasACopy() {
        for (var variant : List.of(MahjongVariant.RIICHI, MahjongVariant.MCR, MahjongVariant.SICHUAN, MahjongVariant.TAIWAN)) {
            var calculator = HandCalculators.get(variant).orElseThrow();
            var rules = calculator.presets().getFirst().rules();
            var situation = switch (variant.key()) {
                case "riichi" -> Map.of("method", "discard", "chankan", "true");
                case "mcr" -> Map.of("method", "discard", "kong_win", "robbed");
                default -> Map.of("method", "robbing_kong");
            };
            var tiles = TestHands.tiles(variant == MahjongVariant.TAIWAN ? "123m123456789p12344s"
                : variant == MahjongVariant.RIICHI ? "123789m123p12344s" : "123456789p12344s");
            var input = new CalculatorInput(variant, rules, tiles.subList(0, tiles.size() - 1), List.of(),
                tiles.getLast(), List.of(), List.of(), List.of(), List.of(), situation, List.of());
            var result = assertInstanceOf(CalculatorResult.Complete.class, calculator.evaluate(input));
            assertFalse(result.score().qualifies(), variant.key());
            assertEquals(0, result.score().winnerGain());
        }
    }

    @Test void calculatorReproducesRiichiSettlementAndReplay() {
        var session = new RiichiSession(new UUID(75, 76), RiichiPreset.MAHJONG_SOUL_4, 75);
        for (int seat = 0; seat < 4; seat++) assertTrue(session.join(new UUID(75, seat), "Player " + seat, seat));
        assertTrue(session.queueRig(RiichiRig.RIICHI_TSUMO));
        startPositioned(session);
        var game = session.game();
        int winner = session.host();
        for (int i = 0; i < 20 && game.wins.isEmpty(); i++) {
            if (game.phase() == RiichiGame.Phase.REACTION) {
                for (int seat = 0; seat < 4 && game.phase() == RiichiGame.Phase.REACTION; seat++) {
                    var actions = game.actions(seat);
                    int pass = actions.indexOf(new RiichiAction(RiichiAction.Type.PASS));
                    if (pass >= 0) assertTrue(game.act(game.players[seat].member.id, game.decision(), pass));
                }
            } else {
                int seat = game.turn;
                var actions = game.actions(seat);
                int index = actions.indexOf(new RiichiAction(RiichiAction.Type.DISCARD, game.players[seat].drawn));
                if (seat == winner) {
                    var preferred = actions.stream().filter(action -> action.type() == RiichiAction.Type.TSUMO
                        || action.type() == RiichiAction.Type.RIICHI && Tile.kind(action.tiles().getFirst()) == Tile.NORTH).findFirst();
                    if (preferred.isPresent()) index = actions.indexOf(preferred.get());
                }
                assertTrue(game.act(game.players[seat].member.id, game.decision(), index));
            }
        }
        var view = game.view(null);
        var win = view.wins().getFirst();
        assertEquals(winner, win.seat());
        var live = CalculatorImports.fromLive(view).getFirst();
        var replay = CalculatorImports.fromReplay(game.replay, 0).getFirst();
        var saved = JsonParser.parseString(TableSessionCodec.save(session)).getAsJsonObject();
        var legacy = saved.getAsJsonObject("replays").getAsJsonObject(game.replay.id().toString());
        legacy.getAsJsonObject("riichi").getAsJsonArray("hands").get(0).getAsJsonObject().remove("washizu");
        legacy.getAsJsonObject("riichi").getAsJsonArray("hands").get(0).getAsJsonObject()
            .getAsJsonArray("wins").get(0).getAsJsonObject().remove("circumstances");
        saved.getAsJsonObject("state").getAsJsonObject("game").getAsJsonArray("wins")
            .get(0).getAsJsonObject().remove("circumstances");
        var legacyReplay = CalculatorImports.fromReplay(ReplayCodec.decode(legacy.toString(), ReplayMatch.class), 0).getFirst();
        var restored = (RiichiSession) TableSessionCodec.restore(saved.toString());
        var legacyLive = CalculatorImports.fromLive(restored.view(null)).getFirst();
        for (var input : List.of(live, replay, legacyLive, legacyReplay)) {
            var result = assertInstanceOf(CalculatorResult.Complete.class, HandCalculators.get(input.variant()).orElseThrow().evaluate(input));
            assertEquals(win.score(), result.score().nativeScore());
            assertEquals(java.util.stream.IntStream.range(0, 4).mapToObj(wind -> view.deltas().get((view.dealer() + wind) % 4).longValue()).toList(),
                result.score().deltas());
        }
    }

    @Test void debugTaintSurvivesReloadAndSuppressesSettledAdvancementFacts() {
        var clean = reloadMounted(started(RiichiPreset.MAHJONG_SOUL_4, 817));
        var events = new ArrayList<AdvancementFacts.Event>();
        AdvancementFacts.observe(clean.session, events::add, failure -> { throw failure; });
        RiichiSettlement.abort(clean, "four_winds");
        assertEquals(4, events.size());
        assertTrue(events.stream().allMatch(event -> event.facts().contains("tales/root") && event.facts().contains("tales/four_winds")));

        var won = reloadMounted(started(RiichiPreset.MAHJONG_SOUL_4, 820));
        events.clear();
        AdvancementFacts.observe(won.session, events::add, failure -> { throw failure; });
        var winner = won.players[won.dealer];
        winner.hand.clear();
        winner.hand.addAll(TestHands.tiles("123m456m789p234s11z"));
        winner.drawn = winner.hand.getLast();
        RiichiSettlement.win(won, List.of(won.dealer), -1, winner.drawn);
        assertEquals(SettlementTiming.Stage.PRESENTATION, won.session.settlementView().stage());
        assertTrue(events.isEmpty());
        won.tick();
        assertTrue(events.isEmpty());
        for (int seat = 0; seat < 4; seat++) {
            assertTrue(won.session.acknowledgeSettlement(won.players[seat].member.id, won.session.tableId(),
                won.session.incarnation(), won.session.decision()));
        }
        won.tick();
        assertEquals(SettlementTiming.Stage.POINTS, won.session.settlementView().stage());
        assertEquals(4, events.size());
        assertTrue(events.stream().allMatch(event -> event.stage() == AdvancementFacts.Stage.HAND));
        assertTrue(events.stream().anyMatch(event -> event.player().equals(winner.member.id) && event.won()));

        var debugged = started(RiichiPreset.MAHJONG_SOUL_4, 818, true);
        assertTrue(debugged.session.debugTainted);
        var restored = reloadMounted(debugged);
        assertTrue(restored.session.debugTainted);
        events.clear();
        AdvancementFacts.observe(restored.session, events::add, failure -> { throw failure; });
        RiichiSettlement.abort(restored, "four_winds");
        restored.tick();
        assertTrue(events.isEmpty());
        assertEquals(1, restored.replay.handCount());

        var reloadedResult = reloadMounted(started(RiichiPreset.MAHJONG_SOUL_4, 821));
        AdvancementFacts.observe(reloadedResult.session, events::add, failure -> { throw failure; });
        events.clear();
        RiichiSettlement.exhaustive(reloadedResult);
        assertEquals(SettlementTiming.Stage.PRESENTATION, reloadedResult.session.settlementView().stage());
        assertTrue(events.isEmpty());
        var reloadedSession = reloadMounted(reloadedResult.session);
        AdvancementFacts.observe(reloadedSession, events::add, failure -> { throw failure; });
        assertTrue(events.isEmpty());
        for (int seat = 0; seat < 4; seat++) {
            assertTrue(reloadedSession.acknowledgeSettlement(reloadedSession.game().players[seat].member.id,
                reloadedSession.tableId(), reloadedSession.incarnation(), reloadedSession.decision()));
        }
        reloadedSession.tick();
        assertEquals(4, events.size());

        var taintedAfterWin = reloadMounted(started(RiichiPreset.MAHJONG_SOUL_4, 822));
        AdvancementFacts.observe(taintedAfterWin.session, events::add, failure -> { throw failure; });
        RiichiSettlement.exhaustive(taintedAfterWin);
        var lateDebug = new TableDebugSettings();
        lateDebug.autoplay = true;
        taintedAfterWin.session.configureDebug(lateDebug);
        events.clear();
        AdvancementFacts.observe(taintedAfterWin.session, events::add, failure -> { throw failure; });
        taintedAfterWin.session.returnToLobby(true);
        assertTrue(events.isEmpty());
        assertFalse(taintedAfterWin.session.debugTainted);
    }

    @Test void advancementFailuresDoNotInterruptSettlement() {
        var game = reloadMounted(started(RiichiPreset.MAHJONG_SOUL_4, 819));
        var failures = new ArrayList<RuntimeException>();
        AdvancementFacts.observe(game.session, event -> { throw new IllegalStateException("Observer failed"); }, failures::add);
        RiichiSettlement.exhaustive(game);
        assertEquals(SettlementTiming.Stage.PRESENTATION, game.session.settlementView().stage());
        assertTrue(failures.isEmpty());
        for (int seat = 0; seat < 4; seat++) {
            assertTrue(game.session.acknowledgeSettlement(game.players[seat].member.id, game.session.tableId(),
                game.session.incarnation(), game.session.decision()));
        }
        game.tick();
        assertEquals(SettlementTiming.Stage.POINTS, game.session.settlementView().stage());
        assertEquals(1, failures.size());
        assertEquals(1, game.replay.handCount());
    }

    @Test void calculatorEvaluatesRiichiNotReadySeenCountsAndDiscardOrdering() {
        var calculator = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
        var rules = RiichiPreset.TENHOU_4.config();
        var hand = TestHands.tiles("123456m78p23s115z");
        var seen = List.of(Tile.id(14, 0, false), Tile.id(14, 1, false),
            Tile.id(17, 0, false), Tile.id(17, 1, false), Tile.id(17, 2, false), Tile.id(17, 3, false));
        var notReady = assertInstanceOf(CalculatorResult.NotReady.class, calculator.evaluate(
            new CalculatorInput(MahjongVariant.RIICHI, rules, hand, List.of(), null,
                List.of(), List.of(), List.of(), List.of(), Map.of(), seen)));
        assertEquals(1, notReady.shanten());
        assertEquals(List.of(
            new CalculatorResult.Effective(Tile.parseKind("6p"), 2),
            new CalculatorResult.Effective(Tile.parseKind("9p"), 0),
            new CalculatorResult.Effective(Tile.parseKind("1s"), 4),
            new CalculatorResult.Effective(Tile.parseKind("4s"), 4)
        ), notReady.effective());

        var repeated = new CalculatorInput(MahjongVariant.RIICHI, rules, hand, List.of(), null,
            List.of(), List.of(), List.of(), List.of(), Map.of(), List.of(hand.getFirst()));
        assertEquals(new CalculatorResult.Invalid("copies"), calculator.evaluate(repeated));

        var discardHand = TestHands.tiles("123456m789p2345s");
        int winning = Tile.id(Tile.EAST, 0, false);
        var seenForDiscards = List.of(
            Tile.id(19, 1, false), Tile.id(19, 2, false), Tile.id(19, 3, false),
            Tile.id(22, 2, false), Tile.id(22, 3, false));
        var notWinning = assertInstanceOf(CalculatorResult.NotWinning.class, calculator.evaluate(
            new CalculatorInput(MahjongVariant.RIICHI, rules, discardHand, List.of(), winning,
                List.of(), List.of(), List.of(), List.of(), Map.of(), seenForDiscards)));
        assertEquals(Tile.parseKind("2s"), notWinning.discards().get(0).kind());
        assertEquals(0, notWinning.discards().get(0).shanten());
        assertEquals(Tile.parseKind("5s"), notWinning.discards().get(1).kind());
        assertEquals(0, notWinning.discards().get(1).shanten());
        assertEquals(Tile.parseKind("1z"), notWinning.discards().get(2).kind());
        assertEquals(0, notWinning.discards().get(2).shanten());
        assertEquals(List.of(
            new CalculatorResult.Effective(Tile.parseKind("2s"), 0),
            new CalculatorResult.Effective(Tile.parseKind("5s"), 1)
        ), notWinning.discards().get(2).effective());
        assertTrue(notWinning.discards().get(3).shanten() > 0);
    }

    static RiichiGame started(RiichiPreset rules, long seed, boolean debugSeed) {
        RiichiSession session = new RiichiSession(new UUID(seed, seed + 1), rules, seed);
        if (debugSeed) {
            var debug = new TableDebugSettings();
            debug.seed = seed + 0x9e3779b97f4a7c15L;
            session.configureDebug(debug);
        }
        for (int seat = 0; seat < rules.players(); seat++) {
            UUID id = new UUID(1, seat + 1);
            assertTrue(session.join(id, "Player " + seat, seat));
        }
        startPositioned(session);
        RiichiGame game = session.game();
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        game.validate();
        return game;
    }

    /** Simulate the server reobserving physical mounts after a private save is restored. */
    static RiichiGame reloadMounted(RiichiGame game) {
        return reloadMounted(game.session).game();
    }

    static RiichiSession reloadMounted(RiichiSession session) {
        var mounts = new HashMap<UUID, Integer>();
        var connected = new HashSet<UUID>();
        for (int seat = 0; seat < session.capacity(); seat++) {
            var member = session.participants[seat];
            if (member.id == null || member.bot && !member.entityBot) continue;
            if (!member.entityBot && member.presence != PlayerPresence.DISCONNECTED) connected.add(member.id);
            if (member.presence == PlayerPresence.SEATED) mounts.put(member.id, seat);
        }
        var restored = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        restored.synchronizeSeats(mounts, connected);
        return restored;
    }

    @Test void riichiSaveContainsOnlyDetachedStateAndRejectsRuntimeFields() {
        var session = started(RiichiPreset.TENHOU_4, 206).session;
        String encoded = TableSessionCodec.save(session);
        var envelope = JsonParser.parseString(encoded).getAsJsonObject();
        var state = envelope.getAsJsonObject("state");
        assertTrue(state.has("room"));
        assertTrue(state.has("game"));
        assertFalse(state.has("worldPolicy"));
        assertFalse(state.has("lobbyTicks"));
        assertFalse(state.getAsJsonObject("game").has("session"));
        var restored = (RiichiSession) TableSessionCodec.restore(encoded);
        assertEquals(session.rules(), restored.rules());
        assertEquals(session.game().phase(), restored.game().phase());
        assertEquals(session.game().view(null).wall(), restored.game().view(null).wall());
        assertNotEquals(session.incarnation(), restored.incarnation());

        state.addProperty("lobbyTicks", 0);
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(envelope.toString()));
        state.remove("lobbyTicks");
        state.getAsJsonObject("game").addProperty("session", "runtime");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(envelope.toString()));
    }

    @Test void emptyActiveTablePausesAndLastDismounterChoosesItsFate() {
        var game = started(RiichiPreset.TENHOU_4, 201);
        game.session.dealWaitTicks = 0;
        UUID last = game.players[3].member.id;
        for (int seat = 0; seat < 3; seat++) game.session.unseat(game.players[seat].member.id);
        assertFalse(game.session.leaveDecision(game.players[0].member.id));
        game.session.unseat(last);
        assertTrue(game.session.leaveDecision(last));
        assertFalse(game.session.resolveLeave(game.players[0].member.id, false));
        int age = game.age;
        long decision = game.session.decision();
        int[] move = game.moveTicks.clone(), reserve = game.reserveTicks.clone();
        for (int tick = 0; tick < TableSession.AWAY_GRACE_TICKS + 30; tick++) game.tick();
        assertEquals(age, game.age);
        assertEquals(decision, game.session.decision());
        assertArrayEquals(move, game.moveTicks);
        assertArrayEquals(reserve, game.reserveTicks);
        assertTrue(game.session.resolveLeave(last, true));
        assertFalse(game.session.leaveDecision(last));
        game.session.synchronizeSeats(Map.of(last, 3), Set.of(last));
        game.tick();
        assertEquals(age + 1, game.age);
        game.validate();

        game.session.unseat(last);
        assertTrue(game.session.resolveLeave(last, false));
        assertEquals(TableSession.Lifecycle.LOBBY, game.session.lifecycle());
        assertEquals(-1, game.session.seatOf(last));
        game.session.validateRoom();
    }

    @Test void lostConnectionsKeepTheEmptyMatchPausedWithoutALeaveDecision() {
        var game = started(RiichiPreset.TENHOU_3, 202);
        int age = game.age;
        game.session.synchronizeSeats(Map.of(), Set.of());
        for (int tick = 0; tick < 40; tick++) game.tick();
        assertEquals(age, game.age);
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        for (int seat = 0; seat < 3; seat++) assertFalse(game.session.leaveDecision(game.players[seat].member.id));
        game.validate();
        game = ((RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(game.session))).game();
        game.session.synchronizeSeats(Map.of(), Set.of());
        game.tick();
        assertEquals(age, game.age);

        var displaced = started(RiichiPreset.TENHOU_3, 203);
        for (int seat = 0; seat < 3; seat++) displaced.session.unseat(displaced.players[seat].member.id, false);
        assertFalse(displaced.session.leaveDecision(displaced.players[2].member.id));
        int displacedAge = displaced.age;
        displaced.tick();
        assertEquals(displacedAge, displaced.age);
    }

    @Test void resumedReplaySurvivesAClockCorrectionBeforeTheMatchStarted() {
        var game = started(RiichiPreset.TENHOU_4, 209);
        var saved = JsonParser.parseString(TableSessionCodec.save(game.session)).getAsJsonObject();
        var replay = saved.getAsJsonObject("replays").getAsJsonObject(game.replay.id().toString());
        long lastUpdate = System.currentTimeMillis() + 3_600_000;
        replay.addProperty("startedAt", lastUpdate - 60_000);
        replay.addProperty("updatedAt", lastUpdate);

        var resumed = (RiichiSession) TableSessionCodec.restore(saved.toString());
        RiichiSettlement.abort(resumed.game(), "nine_terminals");
        var archived = resumed.pendingReplays().getFirst();
        assertEquals(1, archived.handCount());
        assertEquals(lastUpdate, archived.header().updatedAt());
        assertEquals(archived, TableSessionCodec.restore(TableSessionCodec.save(resumed)).pendingReplays().getFirst());
    }

    @Test void idleMatchClosesAtTheLimitAndKeepsOnlyCompletedHands() {
        var game = started(RiichiPreset.TENHOU_4, 207);
        var session = game.session;
        RiichiSettlement.abort(game, "nine_terminals");
        assertEquals(1, session.pendingReplays().getFirst().handCount());
        for (int seat = 0; seat < 4; seat++) {
            UUID player = game.players[seat].member.id;
            var view = game.view(player);
            assertTrue(game.act(player, view.decision(), index(view, RiichiAction.Type.SKIP_SETTLEMENT)));
        }
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        var completed = session.pendingReplays();
        session.synchronizeSeats(Map.of(), Set.of());
        for (int tick = 1; tick < TableSession.IDLE_MATCH_TICKS; tick++) session.tick();
        assertFalse(session.lobby());
        session.tick();
        assertTrue(session.lobby());
        assertNull(session.game());
        assertEquals(completed, session.pendingReplays());
        assertEquals(1, session.pendingReplays().getFirst().handCount());
    }

    @Test void returningHumanResetsIdleTimeAndExitVotesDoNotConsumeIt() {
        var session = started(RiichiPreset.TENHOU_4, 208).session;
        UUID host = session.hostId;
        int seat = session.seatOf(host);
        session.synchronizeSeats(Map.of(), Set.of());
        for (int tick = 1; tick < TableSession.IDLE_MATCH_TICKS; tick++) session.tick();
        assertTrue(session.join(host, "Returned host", seat));
        // Even a return between rule ticks resets the timer.
        session.synchronizeSeats(Map.of(), Set.of());
        session.tick();
        assertFalse(session.lobby());
        assertTrue(session.requestExit(host));
        for (int tick = 0; tick < ExitVote.DURATION_TICKS; tick++) session.tick();
        assertNull(session.exitVote);
        for (int tick = 2; tick < TableSession.IDLE_MATCH_TICKS; tick++) session.tick();
        assertFalse(session.lobby());
        session.tick();
        assertTrue(session.lobby());
    }

    /** Match-rule fixtures start with an assigned roster; RoomSeatingTest exercises the lottery. */
    static void startPositioned(RiichiSession game) {
        UUID host = game.hostId;
        int fill = game.roomView(host).actions().indexOf(new RoomAction(RoomAction.Type.FILL_BOTS));
        if (fill >= 0) assertTrue(game.actRoom(host, game.tableId(), game.incarnation(), game.decision(), fill));
        game.seating.positioned(game.rules.players());
        for (int seat = 0; seat < game.rules.players(); seat++) {
            var player = game.participants[seat];
            assertTrue(game.join(player.id, player.name, seat));
            if (!player.bot) {
                var room = game.roomView(player.id);
                int ready = room.actions().indexOf(new RoomAction(RoomAction.Type.READY));
                assertTrue(game.actRoom(player.id, room.tableId(), room.incarnation(), room.decision(), ready));
            }
        }
    }

    static int index(RiichiView view, RiichiAction.Type type) {
        for (int i = 0; i < view.actions().size(); i++) if (view.actions().get(i).type() == type) return i;
        return -1;
    }

    private static int choose(RiichiView view) {
        for (RiichiAction.Type type : PRIORITY) {
            int index = index(view, type);
            if (index >= 0) return index;
        }
        RiichiView.Seat player = view.seats().get(view.viewerSeat());
        if (view.phase() == RiichiView.Phase.TURN) {
            Set<Integer> best = RiichiHandAnalyzer.bestDiscardKinds(player.hand(), player.melds());
            for (int i = view.actions().size() - 1; i >= 0; i--) {
                RiichiAction action = view.actions().get(i);
                if (action.type() == RiichiAction.Type.DISCARD && best.contains(Tile.kind(action.tiles().getFirst()))) return i;
            }
            int discard = index(view, RiichiAction.Type.DISCARD);
            if (discard >= 0) return discard;
        }
        int pass = index(view, RiichiAction.Type.PASS);
        if (pass >= 0) return pass;
        throw new AssertionError("No action for phase " + view.phase() + ": " + view.actions());
    }

    static void assertPrivateViews(RiichiGame game) {
        RiichiView spectator = game.view(null);
        assertEquals(-1, spectator.viewerSeat());
        assertTrue(spectator.actions().isEmpty());
        if (game.phase() != RiichiGame.Phase.TURN && game.phase() != RiichiGame.Phase.REACTION) return;
        for (int seat = 0; seat < game.rules().players(); seat++) {
            assertTrue(spectator.seats().get(seat).hand().stream().allMatch(t -> t == Tile.HIDDEN));
            RiichiView own = game.view(new UUID(1, seat + 1));
            assertTrue(own.seats().get(seat).hand().stream().allMatch(t -> t >= 0));
            for (int other = 0; other < game.rules().players(); other++) if (other != seat)
                assertTrue(own.seats().get(other).hand().stream().allMatch(t -> t == Tile.HIDDEN));
        }
        String publicJson = JSON.toJson(spectator);
        assertFalse(publicJson.contains("\"seed\""));
        assertFalse(publicJson.contains("\"options\""));
        assertFalse(publicJson.contains("\"replacementIndices\""));
        assertFalse(publicJson.contains("\"initialHands\""));
        assertFalse(publicJson.contains("\"recorder\""));
    }

    @Test void readoutAcknowledgementsRetainAReadingTailAndCannotChangeTheScore() {
        RiichiGame game = started(RiichiPreset.TENHOU_4, 205);
        game.players[1].points = -100;
        game.players[0].points += 25100;
        game.wins = List.of(new RiichiView.Win(0, 1, 4,
            new HandScore(5, 30, 0, 12000, 0, 0, List.of(new HandScore.Yaku("Richi", 1, false)), 4)));
        RiichiSettlement.abort(game, "nine_terminals");
        assertEquals(SettlementTiming.Stage.PRESENTATION, game.view(null).settlement().stage());
        var deltas = List.copyOf(game.deltas);
        for (int seat = 0; seat < 4; seat++) {
            UUID id = game.players[seat].member.id;
            var view = game.view(id);
            int done = index(view, RiichiAction.Type.SETTLEMENT_DONE);
            assertFalse(game.act(id, view.decision() - 1, done));
            assertTrue(game.act(id, view.decision(), done));
            game.tick();
            if (seat < 3) assertEquals(SettlementTiming.Stage.PRESENTATION, game.view(null).settlement().stage());
        }
        assertEquals(SettlementTiming.Stage.POINTS, game.view(null).settlement().stage());
        assertEquals(SettlementTiming.POINTS_TICKS, game.view(null).settlement().ticks());
        game = reloadMounted(game);
        for (int i = 0; i < SettlementTiming.POINTS_TICKS; i++) game.tick();
        assertEquals(RiichiGame.Phase.MATCH_END, game.phase());
        assertTrue(game.view(null).settlement().standings());
        assertEquals(SettlementTiming.POINTS_TICKS, game.view(null).settlement().ticks());
        assertEquals(deltas, game.deltas);
        assertFalse(game.view(game.players[0].member.id).actions().stream().anyMatch(a -> a.type() == RiichiAction.Type.SETTLEMENT_DONE));
    }

    @Test void settlementWaitCanBeSkippedWithServerIssuedActions() {
        RiichiGame game = started(RiichiPreset.TENHOU_4, 204);
        UUID player = game.players[0].member.id;
        game.wins = List.of(new RiichiView.Win(0, 1, 4,
            new HandScore(5, 30, 0, 12000, 0, 0, List.of(new HandScore.Yaku("Richi", 1, false)), 4)));
        RiichiSettlement.abort(game, "nine_terminals");
        assertEquals(RiichiGame.Phase.HAND_END, game.phase());
        RiichiView hand = game.view(player);
        int skip = index(hand, RiichiAction.Type.SKIP_SETTLEMENT);
        int done = index(hand, RiichiAction.Type.SETTLEMENT_DONE);
        assertTrue(skip >= 0);
        assertTrue(done > skip);
        assertFalse(game.act(player, hand.decision() - 1, skip));
        assertFalse(game.act(player, hand.decision(), skip));
        assertTrue(game.act(player, hand.decision(), done));
        assertTrue(game.act(player, hand.decision(), skip));
        assertEquals(RiichiGame.Phase.HAND_END, game.phase());
        assertEquals(skip, index(game.view(player), RiichiAction.Type.SKIP_SETTLEMENT));
        assertEquals(done, index(game.view(player), RiichiAction.Type.SETTLEMENT_DONE));
        assertEquals(1, game.view(null).settlement().skipped());
        assertFalse(game.act(player, hand.decision(), skip));
        game = reloadMounted(game);
        assertEquals(1, game.view(null).settlement().skipped());
        for (int seat = 1; seat < 4; seat++) {
            UUID id = game.players[seat].member.id;
            RiichiView view = game.view(id);
            assertTrue(game.act(id, view.decision(), index(view, RiichiAction.Type.SETTLEMENT_DONE)));
            assertTrue(game.act(id, view.decision(), index(view, RiichiAction.Type.SKIP_SETTLEMENT)));
            if (seat < 3) assertEquals(RiichiGame.Phase.HAND_END, game.phase());
        }
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        assertFalse(game.act(player, hand.decision(), skip));

        game.players[1].points = -100;
        RiichiSettlement.abort(game, "nine_terminals");
        assertEquals(RiichiGame.Phase.MATCH_END, game.phase());
        RiichiView results = game.view(player);
        assertEquals(SettlementTiming.Stage.POINTS, game.view(null).settlement().stage());
        for (int seat = 0; seat < 4; seat++) {
            UUID id = game.players[seat].member.id;
            RiichiView view = game.view(id);
            assertTrue(game.act(id, view.decision(), index(view, RiichiAction.Type.SKIP_SETTLEMENT)));
            if (seat < 3) assertEquals(SettlementTiming.Stage.POINTS, game.view(null).settlement().stage());
        }
        assertEquals(RiichiGame.Phase.MATCH_END, game.phase());
        assertTrue(game.view(null).settlement().standings());
        assertFalse(game.act(player, results.decision(), index(results, RiichiAction.Type.SKIP_SETTLEMENT)));
        for (int seat = 0; seat < 4; seat++) {
            UUID id = game.players[seat].member.id;
            RiichiView view = game.view(id);
            assertTrue(game.act(id, view.decision(), index(view, RiichiAction.Type.SKIP_SETTLEMENT)));
            if (seat < 3) assertEquals(RiichiGame.Phase.MATCH_END, game.phase());
        }
        assertEquals(TableSession.Lifecycle.LOBBY, game.session.lifecycle());

        RiichiSession practiceRoom = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 205);
        UUID solo = UUID.randomUUID();
        assertTrue(practiceRoom.join(solo, "Solo", 0));
        startPositioned(practiceRoom);
        RiichiGame practice = practiceRoom.game();
        RiichiSettlement.abort(practice, "nine_terminals");
        RiichiView practiceHand = practice.view(solo);
        assertTrue(practice.act(solo, practiceHand.decision(), index(practiceHand, RiichiAction.Type.SKIP_SETTLEMENT)));
        assertEquals(RiichiGame.Phase.TURN, practice.phase());
    }

    @Test void nagashiStatisticsUseEachWinnersAwardBeforeOtherNagashiPayments() {
        var game = started(RiichiPreset.TENHOU_4, 208);
        int dealer = game.dealer;
        int child = (dealer + 1) % 4;
        int other = (dealer + 2) % 4;
        game.players[dealer].river.add(new RiichiDiscard(Tile.id(Tile.SOUTH, 0, false), false, false, false));
        game.players[child].river.add(new RiichiDiscard(Tile.id(Tile.SOUTH, 1, false), false, false, false));
        RiichiSettlement.exhaustive(game);
        var match = ReplayCodec.decode(ReplayCodec.encode(game.replay), ReplayMatch.class);
        var hand = match.payload(RiichiReplay.class).hands().getFirst();
        assertEquals("nagashi", hand.result());
        assertEquals(8000, hand.deltas().get(dealer));
        assertEquals(4000, hand.deltas().get(child));
        for (int seat : new int[]{dealer, child}) {
            var summary = MatchSummary.of(match, match.participants().get(seat).id());
            long award = seat == dealer ? 12000 : 8000;
            assertEquals(1, summary.wins());
            assertEquals(0, summary.drawHands());
            assertEquals(0, summary.selfDrawWins());
            assertEquals(award, summary.winPoints());
            assertEquals(award, summary.bestWin().points());
            assertEquals(List.of("Nagashi"), summary.bestWin().patterns());
            assertEquals(Map.of("Nagashi", 1), summary.patterns());
        }
        var losing = MatchSummary.of(match, match.participants().get(other).id());
        assertEquals(0, losing.drawHands());
        assertEquals(0, losing.wins());
        assertEquals(0, losing.dealIns());
    }

    // Match progression has two player-count paths; preset differences have focused rule tests.
    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"TENHOU_4", "MAHJONG_SOUL_3"}) @Timeout(30)
    void completeHanchanAndReloadsPreserveTilesPointsAndPrivacy(RiichiPreset rules) {
        RiichiGame game = started(rules, 1234567 + rules.ordinal(), true);
        Set<RiichiGame.Phase> reloadedPhases = EnumSet.noneOf(RiichiGame.Phase.class);
        var chosenActions = new ArrayList<RiichiAction>();
        for (int step = 0; step < 20000; step++) {
            game.validate();
            if (game.phase() == RiichiGame.Phase.MATCH_END) {
                RiichiView result = game.view(null);
                assertEquals(rules.players(), result.finalScores().size());
                assertEquals(rules.players(), result.finalRanks().size());
                assertTrue(result.finalRanks().stream().allMatch(rank -> rank >= 1 && rank <= rules.players()));
                assertEquals(-game.riichiSticks, result.finalScores().stream().mapToDouble(Double::doubleValue).sum(), 0.00001);
                assertTrue(game.handNumber >= 1);
                assertTrue(game.replay.complete());
                assertEquals(game.handNumber, game.replay.handCount());
                ReplayMatch restored = JSON.fromJson(JSON.toJson(game.replay), ReplayMatch.class);
                assertEquals(game.replay, restored);
                var summary = MatchSummary.of(restored, new UUID(1, 1));
                assertEquals(0, summary.seat());
                assertEquals(result.finalRanks().getFirst(), summary.rank());
                assertEquals(result.finalScores().getFirst(), summary.finalScore());
                assertEquals(2, summary.wins());
                assertEquals(rules.players() == 3 ? 2 : 5, summary.dealIns());
                assertEquals(0, summary.calledHands());
                assertEquals(2, summary.patterns().get("Richi"));
                assertEquals(TenhouReplay.export(game.replay), TenhouReplay.export(restored));
                assertFalse(JSON.toJson(restored).contains("\"seed\""), "Sealed replays must not retain RNG seeds");
                var replayChoices = restored.payload(RiichiReplay.class).hands().stream().flatMap(recorded -> recorded.decisions().stream())
                    .map(decision -> decision.options().get(decision.selected())).toList();
                assertEquals(chosenActions, replayChoices, "Replay decisions must preserve the server-issued choice");
                for (int hand = 0; hand < restored.handCount(); hand++) {
                    ReplayHand recorded = restored.payload(RiichiReplay.class).hands().get(hand);
                    assertTrue(Tile.validSet(recorded.wall().tiles()), "Replay wall must retain one complete physical set");
                    assertTrue(recorded.initialHands().stream().flatMap(List::stream).allMatch(recorded.wall().tiles()::contains));
                    var replayed = ReplayPlayback.at(restored, hand, recorded.events().size());
                    for (int seat = 0; seat < rules.players(); seat++) {
                        var expected = recorded.finalSeats().get(seat);
                        var actual = replayed.seats().get(seat);
                        assertEquals(new TreeSet<>(expected.hand()), new TreeSet<>(actual.hand()), "Replay concealed hand");
                        assertEquals(expected.river(), actual.river(), "Replay discards");
                        assertEquals(expected.melds(), actual.melds(), "Replay melds");
                        assertEquals(expected.norths(), actual.norths(), "Replay extracted norths");
                        assertEquals(expected.points() - recorded.deltas().get(seat), actual.points(), "Replay points before settlement");
                    }
                    assertEquals(recorded.finalSeats(), ReplayPlayback.at(restored, hand, Integer.MAX_VALUE).seats());
                }
                return;
            }
            if (reloadedPhases.add(game.phase())) {
                var before = game.view(null);
                var debug = game.session.debug;
                game = reloadMounted(game);
                game.session.configureDebug(debug);
                assertEquals(before.seats(), game.view(null).seats());
                assertEquals(before.wall(), game.view(null).wall());
                assertPrivateViews(game);
            }
            if (game.phase() == RiichiGame.Phase.HAND_END) {
                while (game.phase() == RiichiGame.Phase.HAND_END) game.tick();
                continue;
            }
            boolean acted = false;
            for (int seat = 0; seat < rules.players(); seat++) {
                UUID id = new UUID(1, seat + 1);
                RiichiView view = game.view(id);
                if (view.actions().isEmpty()) continue;
                int choice = choose(view);
                if (game.phase() == RiichiGame.Phase.TURN || game.phase() == RiichiGame.Phase.REACTION) chosenActions.add(view.actions().get(choice));
                assertTrue(game.act(id, view.decision(), choice), "Legal action rejected");
                acted = true;
                break;
            }
            assertTrue(acted, "Deadlock at " + game.phase() + " round=" + game.round);
        }
        fail("Match did not finish within 20,000 actions: " + rules);
    }

    @Test void invalidRequestsAndStaleDecisionsCannotMutateTheGame() {
        RiichiGame game = started(RiichiPreset.TENHOU_4, 19);
        UUID id = game.players[game.turn].member.id;
        RiichiView view = game.view(id);
        String before = TableSessionCodec.save(game.session);
        assertFalse(game.act(UUID.randomUUID(), view.decision(), 0));
        assertFalse(game.act(id, view.decision() - 1, 0));
        assertFalse(game.act(id, view.decision(), -1));
        assertFalse(game.act(id, view.decision(), Integer.MAX_VALUE));
        assertFalse(game.act(game.players[game.next(game.turn)].member.id, view.decision(), 0));
        assertEquals(before, TableSessionCodec.save(game.session));
        assertTrue(game.act(id, view.decision(), index(view, RiichiAction.Type.DISCARD)));
        String after = TableSessionCodec.save(game.session);
        assertFalse(game.act(id, view.decision(), 0));
        assertEquals(after, TableSessionCodec.save(game.session));
    }

    @Test void emptySeatReconnectionDoesNotTransferAnotherPlayersHand() {
        RiichiGame game = started(RiichiPreset.MAHJONG_SOUL_3, 45);
        UUID owner = game.players[0].member.id;
        var before = game.view(owner).seats().getFirst().hand();
        game.session.unseat(owner);
        assertTrue(game.session.join(owner, "Reconnected", 0));
        assertFalse(game.session.join(UUID.randomUUID(), "Intruder", 0));
        assertFalse(game.session.join(owner, "Other seat", 1));
        assertEquals(before, game.view(owner).seats().getFirst().hand());
    }

    @Test void rankedReturnPointsAreNotTheSuddenDeathTarget() {
        assertEquals(25000, RiichiPreset.MAHJONG_SOUL_4.returnPoints());
        assertEquals(35000, RiichiPreset.MAHJONG_SOUL_3.returnPoints());
        assertEquals(30000, RiichiPreset.MAHJONG_SOUL_4.targetPoints());
        assertEquals(40000, RiichiPreset.MAHJONG_SOUL_3.targetPoints());
        assertEquals(30000, RiichiPreset.TENHOU_4.returnPoints());
        assertEquals(40000, RiichiPreset.TENHOU_3.returnPoints());
        assertEquals(3, RiichiPreset.MAHJONG_SOUL_3.minRiichiWall());
    }

    @Test void matchLengthAndExtensionRespectPlayerCountAndDealerRepeats() {
        for (var preset : List.of(RiichiPreset.TENHOU_4, RiichiPreset.TENHOU_3, RiichiPreset.MAHJONG_SOUL_4, RiichiPreset.MAHJONG_SOUL_3)) {
            for (int length : List.of(1, 2)) {
                var rules = preset.config().with(RiichiRuleOption.MATCH_LENGTH, length);
                int last = rules.scheduledRounds() - 1;
                assertEquals(RiichiGame.Phase.HAND_END, endFixture(rules, last - 1, 0, true, false).phase());
                assertEquals(RiichiGame.Phase.MATCH_END, endFixture(rules, last, 0, true, false).phase());
                assertEquals(RiichiGame.Phase.HAND_END, endFixture(rules, last, 0, false, false).phase());
                assertEquals(RiichiGame.Phase.MATCH_END, endFixture(rules.with(RiichiRuleOption.EXTENSION, 0), last, 0, false, false).phase());
                assertEquals(RiichiGame.Phase.MATCH_END, endFixture(rules, last + preset.players(), 0, false, false).phase());
                assertEquals(RiichiGame.Phase.HAND_END, endFixture(rules, last + 1, 0, true, true).phase(),
                    "A non-leading dealer still repeats in an extension");
            }
        }
    }

    @Test void bankruptcyDefaultsAndCustomSwitchUseStrictlyNegativePoints() {
        for (var preset : RiichiPreset.values()) {
            assertEquals(preset.mahjongSoul() || preset.tenhou(), preset.config().bankruptcy(), preset.name());
            assertEquals(RiichiGame.Phase.HAND_END, endFixture(preset.config(), 0, 0, false, false).phase());
            for (int enabled : List.of(0, 1)) {
                var rules = preset.config().with(RiichiRuleOption.BANKRUPTCY, enabled);
                assertEquals(enabled == 1 ? RiichiGame.Phase.MATCH_END : RiichiGame.Phase.HAND_END,
                    endFixture(rules, 0, -100, false, false).phase());
            }
        }
    }

    private static RiichiGame endFixture(RiichiRules rules, int round, int firstPoints, boolean target, boolean repeats) {
        var session = new RiichiSession(new UUID(0, 1), rules, 1);
        for (int seat = 0; seat < rules.players(); seat++) session.join(new UUID(40, seat), "Player " + seat, seat);
        session.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        session.startMatch();
        var game = session.game();
        for (var player : game.players) player.resetHand();
        game.round = round;
        game.dealer = 0;
        for (var player : game.players) player.points = rules.targetPoints() - 10000;
        game.players[0].points = firstPoints;
        if (target) game.players[1].points = rules.targetPoints() + 10000;
        if (repeats) game.players[0].hand.addAll(TestHands.tiles("123456m456p22s78s"));
        RiichiSettlement.exhaustive(game);
        return game;
    }

    @Test void jpmlAFloatingBonusesAndCompetitiveTieSettlement() {
        int[][] scores = {{30000,30000,30000,30000}, {60000,25000,20000,15000},
            {40000,35000,25000,20000}, {40000,30000,30000,20000}, {29900,29900,29900,29300}};
        double[][] expected = {{0,0,0,0}, {42,-6,-13,-23}, {18,9,-9,-18}, {18,2,2,-22}, {-.1,-.1,-.1,-.7}};
        for (int i = 0; i < scores.length; i++) {
            RiichiGame game = finish(RiichiPreset.JPML_A.config(), scores[i], i == 4 ? 1 : 0);
            assertArrayEquals(expected[i], game.finalScores.stream().mapToDouble(Double::doubleValue).toArray(), .00001);
            assertEquals(i == 4 ? 1 : 0, game.riichiSticks);
        }
        RiichiGame league = finish(RiichiPreset.M_LEAGUE.config(), new int[]{30000,30000,30000,8000}, 2);
        assertEquals(List.of(30800,30600,30600,8000), Arrays.stream(league.players).map(p -> p.points).toList());
        assertArrayEquals(new double[]{17.5,17.3,17.2,-52.0}, league.finalScores.stream().mapToDouble(Double::doubleValue).toArray(), .00001);
        RiichiGame wrc = finish(RiichiPreset.WRC.config(), new int[]{35000,35000,35000,14000}, 1);
        assertEquals(1, wrc.riichiSticks);
        assertEquals(List.of(10.0,10.0,10.0,-31.0), wrc.finalScores);
        var custom = RiichiPreset.WRC.config().with(RiichiRuleOption.STARTING_POINTS, 25100).with(RiichiRuleOption.RETURN_POINTS, 30200)
            .with(RiichiRuleOption.UMA_1, 15300).with(RiichiRuleOption.UMA_4, -15300);
        RiichiGame fractional = finish(custom, new int[]{40100,30100,20100,10100}, 0);
        assertArrayEquals(new double[]{45.6,4.9,-15.1,-35.4},
            fractional.finalScores.stream().mapToDouble(Double::doubleValue).toArray(), .00001);
        assertArrayEquals(new double[]{15.3,5,-5,-15.3},
            fractional.finalUma.stream().mapToDouble(Double::doubleValue).toArray(), .00001);
    }

    @Test void matchUmaRewardsRespectWorldExperiencePolicyAndPayOnce() {
        var rules = RiichiPreset.WRC.config();
        var session = new RiichiSession(UUID.randomUUID(), rules, 1);
        UUID[] ids = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        for (int seat = 0; seat < rules.players(); seat++) session.join(ids[seat], "Player " + seat, seat);
        session.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        session.startMatch();
        RiichiGame game = session.game();
        session.configureWorld(new WorldPolicy(true, true, true, 5_000, true, true, true, true, null));
        game.round = 7;
        int[] scores = {50000, 40000, 20000, 10000};
        for (int seat = 0; seat < 4; seat++) {
            game.players[seat].points = scores[seat];
        }
        game.players[2].member.bot = true;
        RiichiSettlement.exhaustive(game);
        assertEquals(List.of(15.0, 5.0, -5.0, -15.0), game.finalUma);
        assertEquals(Map.of(ids[0], 1500, ids[1], 500, ids[3], -1500), session.pendingExperience());
        RiichiSession restored = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        assertEquals(session.pendingExperience(), restored.pendingExperience());
        restored.configureWorld(new WorldPolicy(true, true, false, 500, true, true, true, true, null));
        assertEquals(500, restored.takeExperience(ids[0]));
        assertEquals(0, restored.takeExperience(ids[3]));
        assertEquals(0, restored.takeExperience(ids[0]));

        var noDeductionsSession = new RiichiSession(UUID.randomUUID(), rules, 2);
        for (int seat = 0; seat < rules.players(); seat++) noDeductionsSession.join(ids[seat], "Player " + seat, seat);
        noDeductionsSession.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        noDeductionsSession.startMatch();
        RiichiGame noDeductions = noDeductionsSession.game();
        noDeductionsSession.configureWorld(new WorldPolicy(true, true, false, 500, true, true, true, true, null));
        noDeductions.round = 7;
        for (int seat = 0; seat < 4; seat++) {
            noDeductions.players[seat].points = scores[seat];
        }
        RiichiSettlement.exhaustive(noDeductions);
        assertEquals(Map.of(ids[0], 500, ids[1], 500), noDeductionsSession.pendingExperience());
    }

    @Test void signalsFollowSpectatorViewAcrossLobbyPlayAndWin() {
        var session = new RiichiSession(UUID.randomUUID(), RiichiPreset.MAHJONG_SOUL_4, 42);
        assertEquals(new TableSignals(false, false, 0, -1, -1, 0, 0, false, List.of()), session.signals());
        for (int seat = 0; seat < 4; seat++) session.join(new UUID(41, seat), "Player " + seat, seat);
        assertEquals(new TableSignals(false, false, 4, -1, -1, 0, 0, false, List.of()), session.signals());
        session.startMatch();
        var view = session.view(null);
        var startingPoints = view.seats().stream().map(seat -> (long) seat.points()).toList();
        assertEquals(new TableSignals(true, false, 4, view.dealer(), -1, view.remaining(), 0, false, startingPoints),
            session.signals());
        RiichiGame game = session.game();
        for (int tick = 0; tick < TableSession.DEAL_TICKS; tick++) game.tick();
        assertEquals(new TableSignals(true, false, 4, view.dealer(), view.turn(), view.remaining(), 0, false, startingPoints),
            session.signals());
        game.players[1].hand.clear();
        game.players[1].hand.addAll(TestHands.tiles("234m456p234s567s2p"));
        int winningTile = TestHands.tiles("2p").get(0);
        RiichiSettlement.win(game, List.of(1), 0, winningTile);
        var endedView = session.view(null);
        var endedPoints = endedView.seats().stream().map(seat -> (long) seat.points()).toList();
        assertEquals(new TableSignals(true, false, 4, endedView.dealer(), -1, endedView.remaining(), 1 << 1, true, endedPoints),
            session.signals());
    }

    private static RiichiGame finish(RiichiRules rules, int[] scores, int deposits) {
        var session = new RiichiSession(UUID.randomUUID(), rules, 1);
        for (int seat = 0; seat < rules.players(); seat++) session.join(new UUID(40, seat), "Player " + seat, seat);
        session.startMatch();
        RiichiGame game = session.game();
        game.round = 7;
        game.riichiSticks = deposits;
        for (int seat = 0; seat < 4; seat++) {
            game.players[seat].resetHand(); // Random initial hands must not trigger noten payments.
            game.players[seat].points = scores[seat];
        }
        RiichiSettlement.exhaustive(game);
        assertEquals(RiichiGame.Phase.MATCH_END, game.phase());
        return game;
    }

    @Test void washizuSharedRankStakeRoundsHalfUp() {
        var rules = RiichiPreset.WASHIZU.config().with(RiichiRuleOption.UMA_1, 30_300);
        var game = finish(rules, new int[]{26_200, 26_200, 24_000, 23_600}, 0);
        var series = game.view(null).washizu();
        // Shared first scores 26.35 vs -16.0. The 42,350-point gap rounds up to 42,400.
        assertEquals(List.of(new RiichiView.Washizu.Charge(
            RiichiView.Washizu.Team.DEFENDER, 42_400, RiichiView.Washizu.Reason.END_OF_HANCHAN)), series.charges());
        assertEquals(RiichiView.Washizu.Outcome.CHALLENGER, series.outcome());
    }

    @Test void washizuHoleModeEndsAtSeventiethDiscardWithKansAndDoesNotShrinkLiveWall() {
        RiichiGame game = started(RiichiPreset.WASHIZU, 913);
        int dealer = game.dealer;
        int initialLiveEnd = game.wall.liveEnd;
        assertEquals(122, initialLiveEnd);
        assertEquals(69, game.wall.remaining());
        // Swap all four copies of 1m into the dealer's hand from the remaining live wall so tile conservation holds.
        var dealerHand = game.players[dealer].hand;
        var quad = List.of(0, 1, 2, 3);
        int swapSlot = 0;
        for (int tile : quad) {
            if (dealerHand.contains(tile)) continue;
            while (quad.contains(dealerHand.get(swapSlot)) || dealerHand.get(swapSlot) == game.players[dealer].drawn) swapSlot++;
            int outgoing = dealerHand.get(swapSlot);
            int wallIndex = game.wall.tiles.indexOf(tile);
            if (wallIndex >= 0) {
                game.wall.tiles.set(wallIndex, outgoing);
            } else {
                for (int seat = 0; seat < 4; seat++) {
                    if (seat == dealer) continue;
                    int idx = game.players[seat].hand.indexOf(tile);
                    if (idx >= 0) { game.players[seat].hand.set(idx, outgoing); break; }
                }
            }
            dealerHand.set(swapSlot++, tile);
        }
        game.options.set(dealer, LegalActions.onTurn(game, dealer));
        int kanIndex = RiichiGame.indexOf(game.actions(dealer), RiichiAction.Type.CLOSED_KAN);
        assertTrue(kanIndex >= 0, "Dealer should be able to declare closed kan");
        assertTrue(game.act(game.players[dealer].member.id, game.decision(), kanIndex));
        for (int seat = 0; seat < 4 && game.phase() == RiichiGame.Phase.REACTION; seat++) {
            int pass = RiichiGame.indexOf(game.actions(seat), RiichiAction.Type.PASS);
            if (pass >= 0) assertTrue(game.act(game.players[seat].member.id, game.decision(), pass));
        }
        assertEquals(1, game.kanCount());
        assertEquals(initialLiveEnd, game.wall.liveEnd, "Replacement draw must not shrink liveEnd in hole mode");
        assertEquals(69, game.wall.remaining(), "Remaining draws before 70th discard must not shrink after a closed kan");
        // Discard without claiming or winning until the hand ends at the 70th discard.
        for (int steps = 0; steps < 300 && game.phase() != RiichiGame.Phase.HAND_END && game.phase() != RiichiGame.Phase.MATCH_END; steps++) {
            if (game.phase() == RiichiGame.Phase.REACTION) {
                for (int seat = 0; seat < 4 && game.phase() == RiichiGame.Phase.REACTION; seat++) {
                    int pass = RiichiGame.indexOf(game.actions(seat), RiichiAction.Type.PASS);
                    if (pass >= 0) assertTrue(game.act(game.players[seat].member.id, game.decision(), pass));
                }
            } else {
                int seat = game.turn;
                int discard = RiichiGame.indexOf(game.actions(seat), RiichiAction.Type.DISCARD);
                assertTrue(discard >= 0);
                assertTrue(game.act(game.players[seat].member.id, game.decision(), discard));
            }
        }
        assertEquals("exhaustive", game.result);
        int discards = Arrays.stream(game.players).mapToInt(player -> player.river.size()).sum();
        assertEquals(70, discards);
        assertEquals(0, game.wall.remaining());
        assertEquals(initialLiveEnd, game.wall.liveEnd);
        game.validate();
    }

    @Test void washizuTwoTwoNotenPairingAvoidsPrincipalToPrincipalPayments() {
        var tenpaiHand = TestHands.tiles("123456789m1234p");
        var notenHand = TestHands.tiles("147m258p369s1234z");
        int[][] expectedPairs = {
            // tenpai0, tenpai1, payer0, receiver0, payer1, receiver1
            {0, 1, 2, 1, 3, 0},
            {2, 3, 0, 3, 1, 2},
            {0, 2, 1, 0, 3, 2},
            {1, 3, 0, 1, 2, 3},
            {0, 3, 1, 0, 2, 3},
            {1, 2, 0, 1, 3, 2}
        };
        for (int[] spec : expectedPairs) {
            RiichiGame game = started(RiichiPreset.WASHIZU, 930 + spec[0] * 10L + spec[1]);
            for (int seat = 0; seat < 4; seat++) {
                game.players[seat].hand.clear();
                game.players[seat].hand.addAll(seat == spec[0] || seat == spec[1] ? tenpaiHand : notenHand);
                game.players[seat].drawn = Tile.ABSENT;
            }
            RiichiSettlement.exhaustive(game);
            assertEquals(List.of(
                new PointTransfer(spec[2], spec[3], 1500),
                new PointTransfer(spec[4], spec[5], 1500)
            ), game.transfers);
            assertTrue(game.transfers.stream().noneMatch(t ->
                t.payer() == 0 && t.receiver() == 2 || t.payer() == 2 && t.receiver() == 0));
            var washizu = game.view(null).washizu();
            assertNotNull(washizu);
            assertTrue(washizu.charges().isEmpty());
            assertEquals(20_000, washizu.challengerRemaining());
            assertEquals(500_000, washizu.defenderRemaining());
        }
        // Standard 1-3 noten still pays 1,000 from each noten player, charging the paying principal.
        RiichiGame oneThree = started(RiichiPreset.WASHIZU, 991);
        for (int seat = 0; seat < 4; seat++) {
            oneThree.players[seat].hand.clear();
            oneThree.players[seat].hand.addAll(seat == 0 ? tenpaiHand : notenHand);
            oneThree.players[seat].drawn = Tile.ABSENT;
        }
        RiichiSettlement.exhaustive(oneThree);
        var view = oneThree.view(null).washizu();
        assertEquals(List.of(new RiichiView.Washizu.Charge(
            RiichiView.Washizu.Team.DEFENDER, 1000, RiichiView.Washizu.Reason.DIRECT_TRANSFER)), view.charges());
        assertEquals(499_000, view.defenderRemaining());
        assertEquals(20_000, view.challengerRemaining());
    }

    @Test void washizuSeriesTracksDirectTransfersEndOfHanchanPersistenceExhaustionAndAbandoning() {
        var rules = RiichiPreset.WASHIZU.config()
            .with(RiichiRuleOption.WASHIZU_HANCHAN, 2)
            .with(RiichiRuleOption.WASHIZU_CHALLENGER_STAKE, 120_000)
            .with(RiichiRuleOption.WASHIZU_DEFENDER_STAKE, 500_000);
        assertFalse(rules.custom());
        assertTrue(RiichiRuleOption.WASHIZU_HANCHAN.visible(rules));
        assertFalse(RiichiRuleOption.WASHIZU_HANCHAN.visible(RiichiPreset.TENHOU_4.config()));

        var session = new RiichiSession(new UUID(94, 1), rules, 941);
        for (int seat = 0; seat < 4; seat++) assertTrue(session.join(new UUID(94, seat + 10), "Player " + seat, seat));
        startPositioned(session);
        RiichiGame first = session.game();
        int firstDealer = first.initialDealer;
        // Seat 2 (defender principal) rons seat 0 (challenger principal) on the last round with 1 honba and 1 riichi stick.
        first.round = 7;
        first.dealer = 1; // Non-dealer win ends the hanchan normally.
        first.honba = 1;
        first.riichiSticks = 1;
        first.players[0].points = 24_000; // 1,000 deposited as riichi stick.
        first.players[2].hand.clear();
        first.players[2].hand.addAll(TestHands.tiles("234m456p234s567s2p"));
        first.players[2].drawn = Tile.ABSENT;
        RiichiSettlement.win(first, List.of(2), 0, TestHands.tiles("2p").getFirst());
        assertEquals(RiichiGame.Phase.MATCH_END, first.phase());
        int directPaid = first.transfers.stream()
            .filter(t -> t.payer() == 0 && t.receiver() == 2)
            .mapToInt(t -> (int) t.points()).sum();
        assertEquals(first.wins.getFirst().score().ron() + 300, directPaid);
        assertEquals(directPaid + 1000, first.deltas.get(2)); // The 1,000 riichi stick is awarded in points, not charged to stakes.
        int endCharge = (int) (Math.round(Math.abs(first.finalScores.get(0) - first.finalScores.get(2)) * 10.0) * 100L);
        assertTrue(endCharge > 0);
        var playerView = first.view(first.players[0].member.id);
        var spectatorView = first.spectatorView(SpectatorHandVisibility.HIDDEN);
        assertEquals(playerView.washizu(), spectatorView.washizu());
        int remainingAfterFirst = 120_000 - directPaid - endCharge;
        assertTrue(remainingAfterFirst > 0 && remainingAfterFirst < 48_000);
        var expectedFirst = new RiichiView.Washizu(1, 2, 120_000, remainingAfterFirst,
            500_000, 500_000, List.of(
                new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.CHALLENGER, directPaid, RiichiView.Washizu.Reason.DIRECT_TRANSFER),
                new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.CHALLENGER, endCharge, RiichiView.Washizu.Reason.END_OF_HANCHAN)
            ), RiichiView.Washizu.Outcome.NONE);
        assertEquals(expectedFirst, playerView.washizu());
        assertEquals(expectedFirst, JSON.fromJson(JSON.toJson(playerView), RiichiView.class).washizu());
        assertNull(JSON.fromJson(JSON.toJson(started(RiichiPreset.TENHOU_4, 942).view(null)), RiichiView.class).washizu());

        // Return to lobby through the normal flow; series persists across clearMatch() and reload.
        session.returnToLobby(true);
        assertNotNull(session.washizuSeries());
        assertTrue(session.washizuSeries().charges().isEmpty());
        String lobby = TableSessionCodec.save(session);
        session = (RiichiSession) TableSessionCodec.restore(lobby);
        session.synchronizeSeats(Map.of(), Set.of());
        session.tick(); // No one has reconnected on the first server tick after a restart.
        assertNotNull(session.washizuSeries());
        assertEquals(1, session.washizuSeries().hanchan());

        var idle = (RiichiSession) TableSessionCodec.restore(lobby);
        for (int tick = 1; tick < TableSession.IDLE_MATCH_TICKS; tick++) idle.tick();
        assertNotNull(idle.washizuSeries());
        idle.tick();
        assertNull(idle.washizuSeries());
        assertEquals(-1, idle.host());

        UUID captain = new UUID(94, 10);
        assertTrue(session.join(captain, "Player 0", 0));
        session.unseat(captain, false);
        assertNotNull(session.washizuSeries());
        var left = (RiichiSession) TableSessionCodec.restore(lobby);
        left.unseat(captain, true);
        assertNull(left.washizuSeries());

        // Recover the host without changing seats. Removing a missing player is possible even without bots.
        UUID partner = new UUID(94, 11);
        assertTrue(session.join(partner, "Player 1", 1));
        for (int tick = 1; tick < TableSession.AWAY_GRACE_TICKS; tick++) session.tick();
        assertEquals(0, session.host());
        session.tick();
        assertEquals(1, session.host());
        session.configureWorld(new WorldPolicy(true, false, true, 5_000, true, false, false, true, null));
        var replacing = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        replacing.configureWorld(session.worldPolicy);
        assertTrue(replacing.join(partner, "Player 1", 1));
        assertTrue(replacing.actRoom(partner, replacing.decision(), new RoomAction(RoomAction.Type.KICK, 0)));
        assertNull(replacing.washizuSeries());
        assertTrue(replacing.actRoom(partner, replacing.decision(), new RoomAction(RoomAction.Type.KICK, 2)));

        // Start hanchan 2 through the lobby: same initial dealer and carried-over allowances.
        for (int seat = 0; seat < 4; seat++) assertTrue(session.join(new UUID(94, seat + 10), "Player " + seat, seat));
        assertTrue(session.actRoom(partner, session.decision(), new RoomAction(RoomAction.Type.BEGIN_SEATING)));
        for (int seat = 0; seat < 4; seat++)
            assertTrue(session.actRoom(new UUID(94, seat + 10), session.decision(), new RoomAction(RoomAction.Type.READY)));
        RiichiGame second = session.game();
        assertEquals(firstDealer, second.initialDealer);
        assertEquals(2, second.view(null).washizu().hanchan());
        assertEquals(expectedFirst.challengerRemaining(), second.view(null).washizu().challengerRemaining());
        session = reloadMounted(session);
        second = session.game();
        assertEquals(2, second.view(null).washizu().hanchan());
        var incomplete = JsonParser.parseString(TableSessionCodec.save(session)).getAsJsonObject();
        incomplete.getAsJsonObject("state").remove("washizuSeries");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(incomplete.toString()));

        // Exhaust challenger's remaining allowance on round 0: hanchan ends at once with no end-of-hanchan charge.
        second.round = 0;
        second.dealer = 2;
        second.players[2].hand.clear();
        second.players[2].hand.addAll(TestHands.tiles("1112345678999m")); // Dealer Chuuren poutou yakuman (48,000)
        second.players[2].drawn = Tile.ABSENT;
        RiichiSettlement.win(second, List.of(2), 0, TestHands.tiles("5m").getFirst());
        assertEquals(RiichiGame.Phase.MATCH_END, second.phase());
        assertEquals(4, second.finalScores.size());
        var exhaustedView = second.view(null).washizu();
        assertEquals(0, exhaustedView.challengerRemaining());
        assertEquals(RiichiView.Washizu.Outcome.DEFENDER, exhaustedView.outcome());
        assertEquals(1, exhaustedView.charges().size());
        assertEquals(expectedFirst.challengerRemaining(), exhaustedView.charges().getFirst().amount());
        assertEquals(RiichiView.Washizu.Reason.DIRECT_TRANSFER, exhaustedView.charges().getFirst().reason());
        assertFalse(TenhouReplay.supports(second.replay));
        var replay = ReplayCodec.decode(ReplayCodec.encode(second.replay), ReplayMatch.class);
        assertEquals(exhaustedView, replay.payload(RiichiReplay.class).hands().getFirst().washizu());
        for (var seat : ReplayPlayback.at(replay, 0, 0).seats())
            assertEquals(seat.hand().stream().sorted(rules.handOrder()).toList(), seat.hand());

        // Abandoning: changing rules between hanchan discards the in-progress series.
        var abandon = new RiichiSession(new UUID(94, 2), rules, 943);
        for (int seat = 0; seat < 4; seat++) assertTrue(abandon.join(new UUID(94, seat + 20), "Player " + seat, seat));
        startPositioned(abandon);
        abandon.game().round = 7;
        abandon.game().dealer = 1;
        RiichiSettlement.exhaustive(abandon.game());
        assertEquals(RiichiGame.Phase.MATCH_END, abandon.game().phase());
        abandon.returnToLobby(true);
        assertNotNull(abandon.washizuSeries());
        assertTrue(abandon.configureRules(new UUID(94, 20), abandon.decision(),
            rules.with(RiichiRuleOption.WASHIZU_HANCHAN, 3)));
        assertNull(abandon.washizuSeries());
    }
}
