package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrainingBotTest {
    static RiichiGame hand(String text) {
        return hand(text, RiichiPreset.TENHOU_4.config());
    }

    static RiichiGame hand(String text, RiichiRules rules) {
        return hand(text, rules, 17, PlayerHandVisibility.SELF);
    }

    static RiichiGame hand(String text, RiichiRules rules, long seed, PlayerHandVisibility visibility) {
        var session = new RiichiSession(new UUID(1, 2), rules, seed);
        for (int seat = 0; seat < rules.players(); seat++) session.join(new UUID(2, seat + 1), "Player " + seat, seat);
        if (visibility != PlayerHandVisibility.SELF)
            session.configureHandVisibility(session.participants[0].id, session.decision(), visibility);
        session.startMatch();
        var game = session.game();
        for (var player : game.players) player.resetHand();
        game.replay = null;
        game.recorder = null;
        game.age = 0;
        game.phase = RiichiGame.Phase.TURN;
        game.turn = 0;
        game.wall = new Wall(game.rules(), 24, game.dealer);
        game.players[0].hand = new ArrayList<>(TestHands.tiles(text));
        game.players[0].drawn = game.players[0].hand.getLast();
        game.options.set(0, game.players[0].hand.stream().map(tile -> new RiichiAction(RiichiAction.Type.DISCARD, tile)).toList());
        return game;
    }

    private static RiichiAction choice(RiichiGame game, BotDifficulty difficulty) {
        var view = game.view(game.players[0].member.id);
        return view.actions().get(TrainingBot.choose(view, difficulty));
    }

    @Test void yakuRoutesDoNotBuyAnOffensiveShantenRetreat() {
        String[] positions = {
            "123m123p12457889s", "1234589m234p558s7p", "22334456m345p55s8p",
            "111m222p3344s55z67z", "112233m456p67s555z", "11234567789m55z4p",
            "1122m3344p155s167z", "123456m234p456s12z",
        };
        assertAll(java.util.Arrays.stream(positions).map(position -> (org.junit.jupiter.api.function.Executable) () -> {
            var game = hand(position);
            var shapes = RiichiHandAnalyzer.discardEfficiency(game.players[0].hand, List.of(), false);
            int selected = Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst());
            assertEquals(shapes.values().stream().mapToInt(TileEfficiency::shanten).min().orElseThrow(),
                shapes.get(selected).shanten(), position);
        }));
    }

    @Test void potentialIsGradualCopyAwareAndSeparateFromLegalScoring() {
        String[][] positions = {
            {"sanshoku", "123m123p12456778s", "8s", "1s"},
            {"ittsu", "12345689m234p55s7p", "7p", "1m"},
            {"iipeikou", "22334456m345p55s8p", "8p", "2m"},
        };
        for (var position : positions) {
            var game = hand(position[1]);
            var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
            var potential = new BotYakuPotential(game.rules, analysis.value::yakuhai);
            var before = analysis.initial();
            var evidence = new ArrayList<BotYakuPotential.Route>();
            for (var discard : new String[]{position[2], position[3]}) {
                int tile = before.hand().stream().filter(t -> Tile.kind(t) == Tile.parseKind(discard)).findFirst().orElseThrow();
                evidence.add(potential.assess(before.discard(tile, false), analysis.unseen).routes().stream()
                    .filter(r -> r.name().equals(position[0])).findFirst().orElseThrow());
            }
            assertTrue(evidence.get(0).progress() > evidence.get(1).progress(), position[0]);
            assertTrue(evidence.get(1).progress() > 0, "Incomplete support must not be a binary yaku switch");
        }
        var game = hand("1111m2233p4455s16z");
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        var potential = new BotYakuPotential(game.rules, analysis.value::yakuhai);
        var state = analysis.initial().discard(game.players[0].hand.getFirst(), false);
        var routes = potential.assess(state, analysis.unseen);
        assertEquals(1.0, routes.routes().stream().filter(r -> r.name().equals("chiitoitsu")).findFirst().orElseThrow().missing(),
            "A quad cannot supply two different seven-pairs pairs");
        assertTrue(routes.han() < routes.routes().stream().mapToDouble(BotYakuPotential.Route::value).sum(),
            "Competing structures must not accumulate their possible han");
        var declared = new BotAnalysis.State(TestHands.tiles("223344p6678s"),
            List.of(TestHands.meld(Meld.Type.CONCEALED_QUAD, "1111m")), List.of(), 0, false, false, 1);
        assertTrue(potential.assess(declared, analysis.unseen).routes().stream()
            .noneMatch(r -> r.name().equals("pinfu") || r.name().equals("chiitoitsu") || r.name().equals("kokushi")));
        assertEquals(1.0, potential.assess(declared, analysis.unseen).routes().stream()
            .filter(r -> r.name().equals("iipeikou")).findFirst().orElseThrow().progress(),
            "A concealed kan does not open the two identical concealed sequences");

        var pinfu = new BotAnalysis.State(TestHands.tiles("22334456m345p55s"), List.of(), List.of(), 0, false, false, 1);
        var stock = new int[68];
        for (int kind = 0; kind < 34; kind++) stock[kind] = 4;
        for (int tile : pinfu.hand()) stock[Tile.kind(tile)]--;
        var liveFit = potential.assess(pinfu, stock).routes().stream().filter(r -> r.name().equals("pinfu")).findFirst().orElseThrow();
        stock[Tile.WHITE] = 0;
        assertEquals(liveFit, potential.assess(pinfu, stock).routes().stream().filter(r -> r.name().equals("pinfu")).findFirst().orElseThrow(),
            "A value honor cannot change a pinfu group or head fit");
        var deadFit = potential.assess(pinfu, new int[68]).routes().stream().filter(r -> r.name().equals("pinfu")).findFirst().orElseThrow();
        assertTrue(deadFit.progress() < liveFit.progress(), "Cached fits must retain exact available copy counts");
    }

    @Test void oneShantenSearchSurvivesTheGeneralRootBudget() {
        var game = hand("123m123p12457889s");
        var view = game.view(game.players[0].member.id);
        var analysis = new BotAnalysis(view, BotDifficulty.HARD);
        var initial = analysis.initial();
        int discard = initial.hand().stream().filter(t -> Tile.kind(t) == Tile.parseKind("9s")).findFirst().orElseThrow();
        var state = initial.discard(discard, false);
        var shape = analysis.shape(state);
        assertEquals(1, shape.shanten());
        for (int kind : shape.improving().stream().limit(2).toList()) {
            var drawn = state.draw(Tile.id(kind, 0, false));
            var all = RiichiHandAnalyzer.discardEfficiency(drawn.hand(), drawn.melds(), false);
            var ready = new java.util.TreeMap<Integer, TileEfficiency>();
            all.forEach((discardKind, efficiency) -> { if (efficiency.shanten() == 0) ready.put(discardKind, efficiency); });
            assertEquals(ready, RiichiHandAnalyzer.bestDiscardEfficiency(drawn.hand(), drawn.melds()),
                "The library best-only mode must retain every tenpai discard");
        }
        analysis.drawNodes = BotAnalysis.SEARCH_ROOTS * 37;
        var evaluated = analysis.evaluate(state, shape, analysis.unseen);
        assertTrue(Double.isFinite(analysis.forward(state, evaluated, false).total()));
    }

    @Test void analysisKeepsVisibleDiscardsAndSeparatesRedStockAndDuplicateDora() {
        var game = hand("234m340p45667s22p");
        game.wall.revealed = 2;
        game.wall.tiles.set(game.wall.dora.get(0), Tile.id(12, 2, false));
        game.wall.tiles.set(game.wall.dora.get(1), Tile.id(12, 3, false));
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        var state = analysis.initial();
        assertEquals(0, analysis.unseen[13 + 34], "Owned red five cannot be drawn again");
        assertEquals(3, analysis.unseen[13]);
        assertEquals(3, analysis.value.bonus(state, Tile.ABSENT), "Two indicators plus the same tile's red bonus");
        var waits = analysis.value.waits(state, RiichiHandAnalyzer.waits(state.hand(), state.melds()), analysis.unseen);
        assertTrue(waits.ronTiles() > 0);
        assertTrue(waits.tsumoTiles() > 0);
        assertEquals(java.util.Set.of(22, 25), RiichiHandAnalyzer.waits(state.hand(), state.melds()));
        var furiten = new BotAnalysis.State(state.hand(), state.melds(), state.norths(), 1L << 22, false, false, 1);
        assertEquals(0, analysis.value.waits(furiten, RiichiHandAnalyzer.waits(state.hand(), state.melds()), analysis.unseen).ronTiles());
        int discard = state.hand().getFirst();
        int before = analysis.unseen[BotAnalysis.face(discard)];
        game.players[0].hand.remove(Integer.valueOf(discard));
        game.players[0].river.add(new RiichiDiscard(discard, false, false, false));
        assertEquals(before, new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).unseen[BotAnalysis.face(discard)]);
        var pon = TestHands.meld(Meld.Type.TRIPLET, "777z");
        game.players[2].melds.add(pon);
        game.lastTile = pon.calledTile(); game.lastFrom = 1; game.phase = RiichiGame.Phase.REACTION;
        game.players[1].river.add(new RiichiDiscard(game.lastTile, false, false, true));
        game.players[2].melds.add(TestHands.meld(Meld.Type.CONCEALED_QUAD, "1111z"));
        game.players[0].norths.add(Tile.id(Tile.NORTH, 0, false));
        var known = VisibleTiles.counts(game.view(game.players[0].member.id));
        assertEquals(3, known[Tile.RED], "Called river tile and focus alias the meld tile");
        assertEquals(4, known[Tile.EAST]);
        assertEquals(1, known[Tile.NORTH]);
    }

    @Test void bonusesCannotMakeYakulessOrBelowMinimumWaitsLegal() {
        var game = hand("123m456p789s23m55z");
        // A structurally complete open hand with only dora has no winning value.
        var meld = TestHands.meld(Meld.Type.SEQUENCE, "123m");
        var state = new BotAnalysis.State(TestHands.tiles("456p789s23m55z"), List.of(meld), List.of(), 0, false, false, 1);
        var value = new BotValue(game.view(game.players[0].member.id));
        value.dora[Tile.WHITE] = 3;
        assertNull(value.score(state, Tile.id(3, 1, false), false, false));
        var highMinimum = hand("123m456p789s23m55z",
            game.rules.with(RiichiRuleOption.MIN_HAN, 4));
        value = new BotValue(highMinimum.view(highMinimum.players[0].member.id));
        var closed = new BotAnalysis.State(TestHands.tiles("234m345p456s678s2p"), List.of(), List.of(), 0, true, false, 1);
        value.dora[13] = 4;
        assertNull(value.score(closed, Tile.id(10, 1, false), false, false), "Dora do not satisfy four-yaku-han minimum");
        assertNull(value.score(closed, Tile.id(10, 1, false), true, false));
        var doubled = new BotAnalysis.State(closed.hand(), closed.melds(), closed.norths(), 0, true, false, 2);
        assertNotNull(value.score(doubled, Tile.id(10, 1, false), true, false), "Established double riichi counts toward the actual minimum");
    }

    @Test void hardTradesImmediateUkeireForWeightedDevelopmentDeterministically() {
        var game = GameLifecycleTest.started(RiichiPreset.TENHOU_4, 74318, true);
        var view = game.view(game.players[game.turn].member.id);
        var easy = view.actions().get(TrainingBot.choose(view, BotDifficulty.EASY));
        var hard = view.actions().get(TrainingBot.choose(view, BotDifficulty.HARD));
        assertEquals(4, Tile.kind(easy.tiles().getFirst()));
        assertNotEquals(BotAnalysis.face(easy.tiles().getFirst()), BotAnalysis.face(hard.tiles().getFirst()));
        var analysis = new BotAnalysis(view, BotDifficulty.HARD);
        var start = analysis.initial();
        var shapes = analysis.discards(start);
        var e = start.discard(easy.tiles().getFirst(), false);
        var h = start.discard(hard.tiles().getFirst(), false);
        var ee = analysis.evaluate(e, shapes.get(4), analysis.unseen);
        var he = analysis.evaluate(h, shapes.get(Tile.kind(hard.tiles().getFirst())), analysis.unseen);
        assertEquals(ee.shanten(), he.shanten());
        assertEquals(shapes.values().stream().mapToInt(TileEfficiency::shanten).min().orElseThrow(), he.shanten());
        assertTrue(he.live() < ee.live());
        assertTrue(analysis.forward(h, he, false).total() > analysis.forward(e, ee, false).total());
        assertTrue(analysis.drawNodes <= 2 * 37);
        var actions = new ArrayList<>(game.options.get(game.turn));
        java.util.Collections.reverse(actions);
        game.options.set(game.turn, actions);
        var reordered = game.view(game.players[game.turn].member.id);
        assertEquals(BotAnalysis.face(hard.tiles().getFirst()),
            BotAnalysis.face(reordered.actions().get(TrainingBot.choose(reordered, BotDifficulty.HARD)).tiles().getFirst()));
    }

    @Test void oneShantenKeepsConnectedTilesWhenImmediateAdvancesAreEqual() {
        var game = hand("3445m12389p24s377z");
        var shapes = RiichiHandAnalyzer.discardEfficiency(game.players[0].hand, List.of(), false);
        assertEquals(shapes.get(Tile.WEST).shanten(), shapes.get(Tile.parseKind("4m")).shanten());
        assertEquals(shapes.get(Tile.WEST).improving(), shapes.get(Tile.parseKind("4m")).improving());
        assertEquals(Tile.WEST, Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()),
            "Keep the connected 3445 shape instead of an isolated non-value honor");
    }

    @Test void tiersUseLiveEfficiencyAndHardBotNeverReadsHiddenHandsOrSeed() {
        var game = hand("123456m234p456s12z");
        var shapes = RiichiHandAnalyzer.discardEfficiency(game.players[0].hand, List.of());
        int min = shapes.values().stream().mapToInt(TileEfficiency::shanten).min().orElseThrow();
        for (var difficulty : BotDifficulty.values())
            assertEquals(min, shapes.get(Tile.kind(choice(game, difficulty).tiles().getFirst())).shanten());
        var first = choice(game, BotDifficulty.HARD);
        var changed = hand("123456m234p456s12z", game.rules, Long.MAX_VALUE, PlayerHandVisibility.ALL);
        changed.players[1].hand = TestHands.tiles("111222333m45677p");
        changed.players[2].hand = TestHands.tiles("789m123456p11122z");
        assertEquals(first, choice(changed, BotDifficulty.HARD), "Open-hand permission cannot improve a bot's information");
    }

    @Test void allLevelsCanFoldAWeakHandWithGenbutsu() {
        var game = hand("123568m2458p147s1z");
        game.players[1].riichi = true;
        // Break a completed group to use a known-safe tile when the hand is far from ready.
        game.players[1].river.add(new RiichiDiscard(Tile.id(0, 3, false), true, false, false));
        assertEquals(0, Tile.kind(choice(game, BotDifficulty.EASY).tiles().getFirst()));
        assertEquals(0, Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()));
        game.players[2].riichi = true;
        game.players[1].river.add(new RiichiDiscard(Tile.id(Tile.EAST, 2, false), false, false, false));
        game.players[2].river.add(new RiichiDiscard(Tile.id(Tile.EAST, 3, false), true, false, false));
        assertEquals(Tile.EAST, Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()),
            "Fold with a tile safe to both opponents, not one opponent's genbutsu");
    }

    @Test void callsNeedAnOpenYakuAndRealProgressAndWinsAlwaysComeFirst() {
        var game = hand("123m456p23s55667z");
        game.phase = RiichiGame.Phase.REACTION;
        game.lastFrom = 1;
        game.lastTile = Tile.id(Tile.WHITE, 3, false);
        game.players[1].river.add(new RiichiDiscard(game.lastTile, false, false, false));
        game.players[0].drawn = Tile.ABSENT;
        var pon = new RiichiAction(RiichiAction.Type.PON, game.players[0].hand.stream().filter(tile -> Tile.kind(tile) == Tile.WHITE).toList());
        game.options.set(0, List.of(pon, new RiichiAction(RiichiAction.Type.PASS)));
        assertEquals(RiichiAction.Type.PON, choice(game, BotDifficulty.EASY).type());
        assertEquals(RiichiAction.Type.PON, choice(game, BotDifficulty.HARD).type());
        game.players[2].riichi = true;
        assertEquals(RiichiAction.Type.PON, choice(game, BotDifficulty.HARD).type(), "A threat alone does not prohibit a useful call");
        game.options.set(0, List.of(pon, new RiichiAction(RiichiAction.Type.PASS), new RiichiAction(RiichiAction.Type.RON, game.lastTile)));
        for (var difficulty : BotDifficulty.values()) assertEquals(RiichiAction.Type.RON, choice(game, difficulty).type());
        game.options.set(0, List.of(new RiichiAction(RiichiAction.Type.SKIP_SETTLEMENT), new RiichiAction(RiichiAction.Type.SETTLEMENT_DONE)));
        assertEquals(RiichiAction.Type.SKIP_SETTLEMENT, choice(game, BotDifficulty.HARD).type());
        var noYaku = hand("123m456p23s33442z");
        noYaku.phase = RiichiGame.Phase.REACTION; noYaku.lastFrom = 1;
        noYaku.lastTile = Tile.id(Tile.WEST, 3, false);
        noYaku.players[1].river.add(new RiichiDiscard(noYaku.lastTile, false, false, false));
        var useless = new RiichiAction(RiichiAction.Type.PON, noYaku.players[0].hand.stream().filter(t -> Tile.kind(t) == Tile.WEST).toList());
        noYaku.options.set(0, List.of(useless, new RiichiAction(RiichiAction.Type.PASS)));
        for (var difficulty : BotDifficulty.values()) assertEquals(RiichiAction.Type.PASS, choice(noYaku, difficulty).type());
        // Already tenpai: calling can replace dead pair waits with live tsumo improvement.
        var ready = hand("234m456p2255s");
        ready.players[0].melds.add(TestHands.meld(Meld.Type.TRIPLET, "555z"));
        ready.phase = RiichiGame.Phase.REACTION; ready.lastFrom = 1;
        ready.lastTile = Tile.id(22, 3, false);
        for (int tile : List.of(Tile.id(19, 2, false), Tile.id(19, 3, false), Tile.id(22, 0, true), ready.lastTile))
            ready.players[1].river.add(new RiichiDiscard(tile, false, false, false));
        var improve = new RiichiAction(RiichiAction.Type.PON, ready.players[0].hand.stream().filter(t -> Tile.kind(t) == 22).toList());
        ready.options.set(0, List.of(improve, new RiichiAction(RiichiAction.Type.PASS)));
        assertEquals(0, RiichiHandAnalyzer.handEfficiency(ready.players[0].hand, ready.players[0].melds).shanten());
        assertEquals(RiichiAction.Type.PON, choice(ready, BotDifficulty.HARD).type());
    }

    private static void offerWhiteCalls(RiichiGame game) {
        game.phase = RiichiGame.Phase.REACTION;
        game.turn = game.lastFrom = 3;
        game.lastTile = Tile.id(Tile.WHITE, 3, false);
        game.players[3].river.add(new RiichiDiscard(game.lastTile, false, false, false));
        game.players[0].drawn = Tile.ABSENT;
        game.options.set(0, LegalActions.onReaction(game, 0));
    }

    @Test void openKanMustJustifyLosingTheClosedHandAtBothLevels() {
        // The concealed yakuhai triplet already works. Neither shape nor live
        // advances improve by exposing it; the ready hand also loses menzen value.
        for (String text : List.of("135m246p79s22555z", "123m456p78s22555z")) {
            var game = hand(text);
            offerWhiteCalls(game);
            assertTrue(game.options.get(0).stream().anyMatch(a -> a.type() == RiichiAction.Type.OPEN_KAN));
            for (var level : BotDifficulty.values())
                assertEquals(RiichiAction.Type.PASS, choice(game, level).type(), text + " " + level);
        }
    }

    @Test void callBranchesCannotCrowdPassOutOfTheSearch() {
        var game = hand("135m246p79s22556z");
        offerWhiteCalls(game);
        assertEquals(RiichiAction.Type.PON, choice(game, BotDifficulty.HARD).type(), "An actual shanten advance can still justify opening");
        var actions = new ArrayList<>(game.options.get(0));
        java.util.Collections.reverse(actions);
        game.options.set(0, actions);
        assertEquals(RiichiAction.Type.PON, choice(game, BotDifficulty.HARD).type());
    }

    @Test void usefulKansRetainTheirReplacementBenefit() {
        var open = hand("123m78s22555z");
        open.players[0].melds.add(TestHands.meld(Meld.Type.TRIPLET, "666z"));
        offerWhiteCalls(open);
        for (var level : BotDifficulty.values())
            assertEquals(RiichiAction.Type.OPEN_KAN, choice(open, level).type(), "A ready open hand can benefit from a kan");
        var closed = hand("123m456p78s225555z");
        closed.players[0].firstTurn = false;
        closed.options.set(0, LegalActions.onTurn(closed, 0));
        assertEquals(RiichiAction.Type.CLOSED_KAN, choice(closed, BotDifficulty.HARD).type(), "A useful concealed kan preserves menzen");
    }

    @Test void hardPushesValuableGoodTenpaiAndSeparatelyAccountsForTwoThreats() {
        var game = hand("234m340p45667s22p1z");
        game.wall.revealed = 2;
        game.wall.tiles.set(game.wall.dora.get(0), Tile.id(12, 2, false));
        game.wall.tiles.set(game.wall.dora.get(1), Tile.id(12, 3, false));
        game.players[1].riichi = true;
        game.players[1].river.add(new RiichiDiscard(Tile.id(1, 3, false), true, false, false));
        assertEquals(Tile.EAST, Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()), "Keep the valuable two-sided tenpai");
        game.players[2].riichi = true;
        game.players[2].river.add(new RiichiDiscard(Tile.id(2, 3, false), true, false, false));
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        assertEquals(0, analysis.defence.riskAgainst(1, 1));
        assertTrue(analysis.defence.riskAgainst(2, 1) > 0);
        assertTrue(analysis.defence.danger(Tile.id(1, 0, false)) > 0, "One opponent's genbutsu is not globally safe");
        assertTrue(analysis.defence.riskAgainst(1, Tile.WHITE) > 0, "An honor without proof retains residual risk");
    }

    @Test void pushFoldUsesPublicThreatStrengthAndTheResultingHand() {
        var uncertain = hand("123568m2458p147s1z");
        uncertain.players[1].melds.add(TestHands.meld(Meld.Type.TRIPLET, "555z"));
        uncertain.players[2].melds.add(TestHands.meld(Meld.Type.TRIPLET, "666z"));
        for (int seat = 1; seat <= 2; seat++)
            uncertain.players[seat].river.add(new RiichiDiscard(Tile.id(0, seat + 1, false), false, false, false));
        var shapes = RiichiHandAnalyzer.discardEfficiency(uncertain.players[0].hand, List.of(), false);
        int minimum = shapes.values().stream().mapToInt(TileEfficiency::shanten).min().orElseThrow();
        assertEquals(minimum, shapes.get(Tile.kind(choice(uncertain, BotDifficulty.HARD).tiles().getFirst())).shanten(),
            "Two early calls do not justify breaking a completed group for genbutsu");

        var call = hand("234p2378s115566z");
        call.phase = RiichiGame.Phase.REACTION; call.lastFrom = 1;
        call.lastTile = Tile.id(Tile.WHITE, 3, false); call.players[0].drawn = Tile.ABSENT;
        call.players[2].riichi = true;
        call.wall.revealed = 2;
        call.wall.tiles.set(call.wall.dora.get(0), Tile.id(Tile.NORTH, 0, false));
        call.wall.tiles.set(call.wall.dora.get(1), Tile.id(Tile.NORTH, 1, false));
        var pon = new RiichiAction(RiichiAction.Type.PON, call.players[0].hand.stream().filter(t -> Tile.kind(t) == Tile.WHITE).toList());
        call.options.set(0, List.of(pon, new RiichiAction(RiichiAction.Type.PASS)));
        assertEquals(2, RiichiHandAnalyzer.handEfficiency(call.players[0].hand, List.of(), false).shanten());
        assertEquals(RiichiAction.Type.PON, choice(call, BotDifficulty.HARD).type(),
            "Compare a valuable fast called hand before deciding to fold the unchanged hand");

        var ready = hand("123789p123789s5z4p", RiichiPreset.MAHJONG_SOUL_3.config());
        ready.wall = new Wall(ready.rules, 24, 0);
        ready.players[1].riichi = true;
        ready.players[1].norths.addAll(List.of(Tile.id(Tile.NORTH, 0, false), Tile.id(Tile.NORTH, 1, false), Tile.id(Tile.NORTH, 2, false)));
        ready.players[2].melds.add(TestHands.meld(Meld.Type.CONCEALED_QUAD, "1111z"));
        ready.players[2].melds.add(TestHands.meld(Meld.Type.CONCEALED_QUAD, "2222z"));
        ready.wall.revealed = 3;
        for (int i = 0; i < 3; i++) ready.wall.tiles.set(ready.wall.dora.get(i), Tile.id(Tile.WEST, i, false));
        ready.players[1].river.add(new RiichiDiscard(Tile.id(17, 3, false), true, false, false));
        ready.players[2].river.add(new RiichiDiscard(Tile.id(Tile.WHITE, 1, false), false, false, false));
        ready.players[2].river.add(new RiichiDiscard(Tile.id(Tile.WHITE, 2, false), false, false, false));
        assertEquals(17, Tile.kind(choice(ready, BotDifficulty.HARD).tiles().getFirst()),
            "Retreat from a cheap live wait using genbutsu against a publicly expensive riichi");
        assertTrue(RiichiHandAnalyzer.discardEfficiency(ready.players[0].hand, List.of(), false).get(17).shanten() > 0);
    }

    @Test void riichiComparesLegalValueWithDamaAndOwnTemporaryFuritenStaysPrivate() {
        var game = hand("123m456p789s23m55z1z");
        game.players[0].firstTurn = false;
        game.options.set(0, LegalActions.onTurn(game, 0));
        assertEquals(RiichiAction.Type.RIICHI, choice(game, BotDifficulty.HARD).type(), "Yakuless dama gains a ron route from riichi");
        game.players[0].temporaryFuriten = true;
        var own = game.view(game.players[0].member.id);
        assertTrue(own.ronBlocked());
        assertFalse(game.view(game.players[1].member.id).ronBlocked());
        assertFalse(game.view(null).ronBlocked());
        var analysis = new BotAnalysis(own, BotDifficulty.HARD);
        var state = analysis.initial().discard(game.players[0].hand.getLast(), true);
        var shape = analysis.shape(state);
        assertTrue(analysis.evaluate(state, shape, analysis.unseen).waits().ronTiles() > 0,
            "A real draw's discard clears temporary furiten before the next ron window");
        assertTrue(analysis.evaluate(state, shape, analysis.unseen).waits().tsumoTiles() > 0);
        var blocked = new BotAnalysis.State(state.hand(), state.melds(), state.norths(), state.river(), true, true, 1);
        assertEquals(0, analysis.evaluate(blocked, shape, analysis.unseen).waits().ronTiles());
        var dama = hand("1112345678999m2z");
        dama.players[0].firstTurn = false;
        dama.options.set(0, LegalActions.onTurn(dama, 0));
        assertEquals(RiichiAction.Type.DISCARD, choice(dama, BotDifficulty.HARD).type(), "Already valuable dama need not buy a declaration");
    }

    @Test void riichiRetainsTheRedFiveInAValuableTwoSidedWait() {
        var game = hand("678m45066p234678s");
        game.dealer = 3;
        game.wall.tiles.set(game.wall.dora.getFirst(), Tile.id(8, 3, false));
        game.players[0].firstTurn = false;
        game.wall.liveEnd = game.wall.cursor + 44;
        game.options.set(0, LegalActions.onTurn(game, 0));
        for (var level : BotDifficulty.values()) {
            var selected = choice(game, level);
            assertEquals(RiichiAction.Type.RIICHI, selected.type(), level + ": " + selected);
            assertEquals(Tile.parseKind("5p"), Tile.kind(selected.tiles().getFirst()));
            assertFalse(Tile.red(selected.tiles().getFirst()));
        }
    }

    @Test void conditionalUraUsesRemainingIndicatorsAndNeverSuppliesLegalYaku() {
        var game = hand("123m456p789s23m55z1z");
        game.players[0].firstTurn = false;
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        int discard = game.players[0].drawn;
        var declared = analysis.initial().discard(discard, true);
        int winning = Tile.id(3, 0, false);
        var remaining = new int[68];
        remaining[3] = 1;
        remaining[0] = 2;
        var ron = analysis.value.score(declared, winning, false, false);
        assertNotNull(ron);
        var waits = analysis.value.waits(declared, java.util.Set.of(3), remaining);
        assertEquals(RiichiHandAnalyzer.bonusPayment(ron, 2, true, game.rules), waits.ron(), 0.001,
            "After winning 4m, each available 1m indicator awards the hand's two 2m tiles");
        remaining[0] = 0;
        remaining[17] = 2;
        assertEquals(ron.ron(), analysis.value.waits(declared, java.util.Set.of(3), remaining).ron(), 0.001);
        assertEquals(0, analysis.value.waits(analysis.initial().discard(discard, false), java.util.Set.of(3), remaining).ronTiles(),
            "Hypothetical bonus tiles cannot make yakuless dama legal");
        game.wall.revealed = 2;
        remaining[0] = remaining[17] = 1;
        var twoIndicators = new BotValue(game.view(game.players[0].member.id));
        assertEquals(RiichiHandAnalyzer.bonusPayment(ron, 2, true, game.rules),
            twoIndicators.waits(declared, java.util.Set.of(3), remaining).ron(), 0.001,
            "Two remaining indicators are selected without replacement");
        var noUra = hand("123m456p789s23m55z1z", game.rules.with(RiichiRuleOption.URA_DORA, 0));
        noUra.wall.revealed = 2;
        var disabled = new BotValue(noUra.view(noUra.players[0].member.id));
        remaining[17] = 0; remaining[0] = 2;
        assertEquals(ron.ron(), disabled.waits(declared, java.util.Set.of(3), remaining).ron(), 0.001);
    }

    @Test void sanmaNorthExtractionPreservesValuableShapesAndUsesThePlayingSet() {
        var game = hand("19m19p19s1234567z4z", RiichiPreset.MAHJONG_SOUL_3.config());
        for (int seat = 0; seat < 3; seat++) game.players[seat].points = 25000;
        game.wall = new Wall(game.rules, 24, 0);
        game.players[0].firstTurn = false;
        game.players[0].hand = new ArrayList<>(TestHands.tiles("19m19p19s1234567z2p"));
        game.players[0].drawn = game.players[0].hand.getLast();
        game.options.set(0, LegalActions.onTurn(game, 0));
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        for (int kind = 1; kind < 8; kind++) assertEquals(0, analysis.unseen[kind] + analysis.unseen[kind + 34]);
        assertNotEquals(RiichiAction.Type.NUKI, choice(game, BotDifficulty.HARD).type(), "Keep north in thirteen-orphans tenpai");
        game.players[0].hand = new ArrayList<>(TestHands.tiles("234567p234567s4z1z"));
        game.players[0].drawn = game.players[0].hand.getLast();
        game.options.set(0, LegalActions.onTurn(game, 0));
        assertEquals(RiichiAction.Type.NUKI, choice(game, BotDifficulty.HARD).type(), "An isolated north can buy a useful replacement and bonus");
        game.players[0].riichi = game.players[0].riichiFuriten = true;
        game.players[0].drawn = game.players[0].hand.stream().filter(t -> Tile.kind(t) == Tile.NORTH).findFirst().orElseThrow();
        game.players[1].riichi = true;
        game.wall.liveEnd = game.wall.cursor + 1;
        game.options.set(0, LegalActions.onTurn(game, 0));
        assertEquals(RiichiAction.Type.DISCARD, choice(game, BotDifficulty.HARD).type(), "A single replacement need not justify its forced discard risk");
        game.wall.revealed = 2;
        game.wall.tiles.set(game.wall.dora.get(0), Tile.id(Tile.WEST, 0, false));
        game.wall.tiles.set(game.wall.dora.get(1), Tile.id(Tile.WEST, 1, false));
        assertEquals(RiichiAction.Type.NUKI, choice(game, BotDifficulty.HARD).type(), "Locked riichi still compares its legal replacement with forced tsumogiri");
        var late = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        var after = late.initial().discard(game.players[0].drawn, false);
        var evaluation = late.evaluate(after, late.shape(after), late.unseen);
        assertEquals(evaluation.utility(), late.forward(after, evaluation, false).endpoint());
        assertEquals(0, late.drawNodes, "Do not invent another own draw after the live wall ends");

        // From an observed opening: 62 tiles returning a three-shanten hand to
        // two-shanten must not beat 16 tiles advancing two-shanten to one-shanten.
        var speed = hand("123479p230s11226z", RiichiPreset.MAHJONG_SOUL_3.config());
        speed.wall = new Wall(speed.rules, 24, 0);
        speed.players[0].norths.addAll(List.of(Tile.id(Tile.NORTH, 1, false), Tile.id(Tile.NORTH, 3, false)));
        var shapes = RiichiHandAnalyzer.discardEfficiency(speed.players[0].hand, List.of(), false);
        for (var level : BotDifficulty.values())
            assertEquals(2, shapes.get(Tile.kind(choice(speed, level).tiles().getFirst())).shanten(),
                "Raw ukeire cannot justify an unsearched offensive retreat");
    }

    @Test void sanmaTakesAnEarlyNorthReplacementFromAHandFarFromTenpai() {
        var game = hand("1199m69p2678s2464z", RiichiPreset.TENHOU_3.config());
        game.wall.liveEnd = game.wall.cursor + 54;
        game.wall.tiles.set(game.wall.dora.getFirst(), Tile.id(Tile.parseKind("7s"), 3, false));
        game.options.set(0, LegalActions.onTurn(game, 0));
        assertEquals(RiichiAction.Type.NUKI, choice(game, BotDifficulty.HARD).type());
    }

    @Test void sanmaKeepsConnectedShapesAtTwoShanten() {
        var game = hand("1346789p2466s77z7s", RiichiPreset.TENHOU_3.config());
        game.dealer = 2;
        game.wall.liveEnd = game.wall.cursor + 51;
        game.wall.tiles.set(game.wall.dora.getFirst(), Tile.id(Tile.parseKind("3p"), 3, false));
        game.players[0].norths.addAll(TestHands.tiles("44z"));
        game.players[2].river.add(new RiichiDiscard(Tile.id(Tile.SOUTH, 3, false), false, false, false));
        assertEquals(Tile.parseKind("1p"), Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()));
    }

    @Test void ruleAndInformationStateInvariantsAreRespected() {
        // 1. Sanma 1m/9m cannot gain phantom sequence risk against unseen 2m-8m.
        var sanma = hand("19m19p19s1234567z4z", RiichiPreset.MAHJONG_SOUL_3.config());
        sanma.players[1].riichi = true;
        for (int copy = 1; copy <= 3; copy++) {
            sanma.players[2].river.add(new RiichiDiscard(Tile.id(0, copy, false), false, false, false));
        }
        var sanmaDefence = new BotAnalysis(sanma.view(sanma.players[0].member.id), BotDifficulty.HARD).defence;
        assertEquals(0.06, sanmaDefence.riskAgainst(1, 0), 0.001, "No impossible Sanma sequence risk for 1m");

        // 2. Accepted riichi deposit is priced when needsRiichiDeposit is false, and 0 remaining draws stay finite.
        var noDeposit = hand("123m456p789s23m55z1z", RiichiPreset.WRC.config());
        assertFalse(noDeposit.rules.needsRiichiDeposit());
        var noDepAnalysis = new BotAnalysis(noDeposit.view(noDeposit.players[0].member.id), BotDifficulty.HARD);
        var readyState = noDepAnalysis.initial().discard(noDeposit.players[0].drawn, true);
        var readyEval = noDepAnalysis.evaluate(readyState, noDepAnalysis.shape(readyState), noDepAnalysis.unseen);
        assertTrue(noDepAnalysis.riichiCost(readyEval, 20) > 1.5,
            "Accepted 1000-point deposit still weighs against declaration when needsRiichiDeposit is false");
        assertTrue(Double.isFinite(noDepAnalysis.riichiCost(readyEval, 0)));
        assertTrue(noDepAnalysis.riichiCost(readyEval, 0) >= 4.0);

        // 3. An unaccepted riichi declaration discard in REACTION is an active riichi threat.
        var react = hand("123m456p789s234m55z");
        react.phase = RiichiGame.Phase.REACTION;
        react.lastFrom = 1;
        react.lastTile = Tile.id(Tile.NORTH, 0, false);
        react.players[1].riichi = false;
        react.players[1].river.add(new RiichiDiscard(react.lastTile, true, false, false));
        react.options.set(0, List.of(new RiichiAction(RiichiAction.Type.PASS)));
        var reactThreat = new BotAnalysis(react.view(react.players[0].member.id), BotDifficulty.HARD).defence.threats
            .stream().filter(t -> t.getSeat() == 1).findFirst().orElseThrow();
        assertTrue(reactThreat.getRiichi());
        assertEquals(1.0, reactThreat.getPressure(), 0.001);

        // 4. Same-face discard deduplication prefers the drawn tile (tsumogiri).
        var tsumogiri = hand("123m456p789s234p1z");
        int heldEast = tsumogiri.players[0].hand.getLast();
        int drawnEast = Tile.id(Tile.EAST, 1, false);
        tsumogiri.players[0].hand.add(drawnEast);
        tsumogiri.players[0].drawn = drawnEast;
        tsumogiri.options.set(0, List.of(
            new RiichiAction(RiichiAction.Type.DISCARD, heldEast),
            new RiichiAction(RiichiAction.Type.DISCARD, drawnEast)));
        assertEquals(drawnEast, choice(tsumogiri, BotDifficulty.HARD).tiles().getFirst(),
            "Equivalent-face discards should pick the drawn tile to publish tsumogiri");
    }

    private static List<Integer> glassTiles(String text, int startCopy) {
        int[] nextCopy = new int[34];
        java.util.Arrays.fill(nextCopy, startCopy);
        var result = new ArrayList<Integer>();
        StringBuilder digits = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (Character.isDigit(c)) { digits.append(c); continue; }
            int suit = "mpsz".indexOf(c);
            for (int i = 0; i < digits.length(); i++) {
                int kind = suit * 9 + (digits.charAt(i) - '1');
                result.add(Tile.id(kind, nextCopy[kind]++, false));
            }
            digits.setLength(0);
        }
        return result;
    }

    @Test void washizuPrincipalAvoidsOtherPrincipalsVisibleWinningTile() {
        var game = hand("123m246p578s14p22s3z", RiichiPreset.WASHIZU.config());
        game.wall.tiles.set(game.wall.dora.getFirst(), Tile.id(Tile.RED, 1, false));
        // Seat 1 (own partner) is visibly tenpai on 3z, which must not register as a threat to seat 0.
        game.players[1].hand = new ArrayList<>(glassTiles("234m456p789s555z3z", 1));
        var partnerOnly = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        assertEquals(0.0, partnerOnly.pressure(), 1e-9);
        assertTrue(partnerOnly.threats.stream().noneMatch(t -> t.getSeat() == 1));
        assertEquals(Tile.WEST, Tile.kind(choice(game, BotDifficulty.HARD).tiles().getFirst()));

        // Seat 2 (defender principal) is visibly tenpai on 3z with all glass tiles; seat 0 must keep 3z.
        game.players[1].hand = new ArrayList<>();
        game.players[2].hand = new ArrayList<>(glassTiles("234m456p789s555z3z", 1));
        var defence = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        var threat = defence.threats.getFirst();
        assertEquals(3.0, defence.expectedHandCount(threat, Tile.WHITE));
        assertEquals(4.0, threat.getBaseHan()); // White dragons and all three visible dora.
        assertEquals(1.0, defence.riskAgainst(2, Tile.WEST), 1e-9);
        assertTrue(defence.danger(Tile.id(Tile.WEST, 0, false)) > 0.0);
        for (var level : BotDifficulty.values()) {
            assertNotEquals(Tile.WEST, Tile.kind(choice(game, level).tiles().getFirst()), level.name());
        }

        // This alternative hand has the same formal wait but needs houtei for a legal ron.
        game.players[2].hand = new ArrayList<>(glassTiles("234m456p789s111p3z", 1));
        int west = Tile.id(Tile.WEST, 0, false);
        assertNull(LegalActions.score(game, 2, west, false));
        var noYaku = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        assertEquals(1.0, noYaku.pressure());
        assertEquals(0.0, noYaku.riskAgainst(2, Tile.WEST));
        game.wall.cursor = game.wall.liveEnd;
        assertNotNull(LegalActions.score(game, 2, west, false));
        assertEquals(1.0, new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence.riskAgainst(2, Tile.WEST));
    }

    @Test void washizuCallsAndBotsKeepTheOpaqueCopyHidden() {
        var game = hand("123m456p789s1z777z4z", RiichiPreset.WASHIZU.config());
        int opaque = Tile.id(Tile.parseKind("7z"), 0, false), glass = Tile.id(Tile.parseKind("7z"), 1, false);
        int otherGlass = Tile.id(Tile.parseKind("7z"), 2, false);
        game.options.set(0, List.of(new RiichiAction(RiichiAction.Type.DISCARD, opaque), new RiichiAction(RiichiAction.Type.DISCARD, glass)));
        for (var level : BotDifficulty.values()) assertEquals(glass, choice(game, level).tiles().getFirst(), level.name());

        game.players[0].hand.remove(Integer.valueOf(game.players[0].drawn));
        game.players[0].drawn = Tile.ABSENT;
        game.phase = RiichiGame.Phase.REACTION;
        game.lastFrom = 2;
        game.lastTile = Tile.id(Tile.parseKind("7z"), 3, false);
        game.pending = null;
        var calls = LegalActions.onReaction(game, 0);
        assertTrue(calls.contains(new RiichiAction(RiichiAction.Type.PON, List.of(opaque, glass))), calls::toString);
        assertTrue(calls.contains(new RiichiAction(RiichiAction.Type.PON, List.of(glass, otherGlass))), calls::toString);
        assertEquals(2, calls.stream().filter(action -> action.type() == RiichiAction.Type.PON).count(), calls::toString);

        // At discard 66, passing still allows a draw. Calling uses slot 67 and leaves only three more.
        game.turn = game.lastFrom;
        game.wall.cursor = game.wall.liveEnd - 4;
        var analysis = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD);
        var pon = new Meld(Meld.Type.TRIPLET, List.of(glass, otherGlass, game.lastTile), 2, game.lastTile);
        var called = new BotAnalysis.State(TestHands.tiles("123m456p789s1z"), List.of(pon), List.of(), 0L, false, false, 1);
        assertTrue(analysis.canReachNextTurn(analysis.initial()));
        assertFalse(analysis.canReachNextTurn(called));
    }

    @Test void washizuPartnerFeedsPrincipalAndPassesRonOnPrincipal() {
        var game = hand("23m456p789s555z22z", RiichiPreset.WASHIZU.config());
        game.players[0].drawn = Tile.ABSENT;
        game.players[1].hand = new ArrayList<>(TestHands.tiles("345m234p678s22p56s7z"));
        game.players[1].drawn = game.players[1].hand.getLast();
        game.turn = 1;
        game.options.set(1, game.players[1].hand.stream().map(t -> new RiichiAction(RiichiAction.Type.DISCARD, t)).toList());

        // A yakuless captain must not induce a deliberate deal-in.
        game.players[0].hand = new ArrayList<>(glassTiles("23m456p789s111p22z", 1));
        var noYaku = new BotAnalysis(game.view(game.players[1].member.id), BotDifficulty.HARD).defence;
        assertEquals(0.0, noYaku.sashikomiBonus(Tile.id(Tile.parseKind("4m"), 0, false), 0.0));

        // Seat 0 visibly waits on 1m/4m; seat 1 breaks 345m to feed 4m when safe against the other team.
        game.players[0].hand = new ArrayList<>(glassTiles("23m456p789s555z22z", 1));
        for (var level : BotDifficulty.values()) {
            var view = game.view(game.players[1].member.id);
            var selected = view.actions().get(TrainingBot.choose(view, level));
            assertEquals(Tile.parseKind("4m"), Tile.kind(selected.tiles().getFirst()), level.name());
        }

        // If the defender principal also visibly waits on 4m, seat 1 must not throw it.
        game.players[2].hand = new ArrayList<>(glassTiles("123p456s789s666z4m", 1));
        var viewWithEnemy = game.view(game.players[1].member.id);
        assertNotEquals(Tile.parseKind("4m"),
            Tile.kind(viewWithEnemy.actions().get(TrainingBot.choose(viewWithEnemy, BotDifficulty.HARD)).tiles().getFirst()));

        // Seat 1 passes ron (discard and robbing a kan) on seat 0, while seat 0 still rons on seat 1.
        game.phase = RiichiGame.Phase.REACTION;
        game.lastFrom = 0;
        game.lastTile = Tile.id(Tile.parseKind("4m"), 0, false);
        game.pending = null;
        game.options.set(1, List.of(new RiichiAction(RiichiAction.Type.RON, game.lastTile), new RiichiAction(RiichiAction.Type.PASS)));
        for (var level : BotDifficulty.values()) {
            var view = game.view(game.players[1].member.id);
            assertEquals(RiichiAction.Type.PASS, view.actions().get(TrainingBot.choose(view, level)).type());
        }
        game.pending = new RiichiAction(RiichiAction.Type.ADDED_KAN, game.lastTile);
        var kanView = game.view(game.players[1].member.id);
        assertEquals(RiichiAction.Type.PASS, kanView.actions().get(TrainingBot.choose(kanView, BotDifficulty.HARD)).type());

        game.lastFrom = 1;
        game.pending = null;
        game.options.set(0, List.of(new RiichiAction(RiichiAction.Type.RON, game.lastTile), new RiichiAction(RiichiAction.Type.PASS)));
        var principalView = game.view(game.players[0].member.id);
        assertEquals(RiichiAction.Type.RON, principalView.actions().get(TrainingBot.choose(principalView, BotDifficulty.HARD)).type());
    }
}
