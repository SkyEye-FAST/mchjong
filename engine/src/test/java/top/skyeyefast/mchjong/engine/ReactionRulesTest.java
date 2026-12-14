package top.skyeyefast.mchjong.engine;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

class ReactionRulesTest {
    /** Build legal physical ownership, then use only the public action protocol. */
    private static final class Fixture {
        final RiichiGame game;
        final Set<Integer> owned = new HashSet<>();
        Fixture(RiichiPreset preset) { this(preset.config()); }
        Fixture(RiichiRules rules) {
            var session = new RiichiSession(UUID.randomUUID(), rules, 5566);
            for (int seat = 0; seat < rules.players(); seat++)
                session.join(new UUID(40, seat), "Player " + seat, seat);
            session.startMatch();
            game = session.game();
            game.wall = new Wall(rules, 7788, game.dealer);
            for (int s = 0; s < rules.players(); s++) {
                RiichiPlayerState p = game.players[s];
                p.resetHand();
                p.member.id = new UUID(40, s); p.member.name = "Player " + s;
                p.member.presence = PlayerPresence.SEATED;
                p.points = rules.startingPoints(); p.firstTurn = false;
            }
            game.uninterrupted = false;
        }
        List<Integer> take(String text) {
            var result = new ArrayList<Integer>();
            for (int parsed : TestHands.tiles(text)) {
                int kind = Tile.kind(parsed);
                int tile = Tile.set(game.rules.sanma(), game.rules.redFives()).stream()
                    .filter(candidate -> Tile.kind(candidate) == kind && !owned.contains(candidate)).findFirst().orElseThrow();
                owned.add(tile); result.add(tile);
            }
            return result;
        }
        void hand(int seat, String text) { game.players[seat].hand.addAll(take(text)); }
        void start(int from, int drawn) {
            var rest = new ArrayDeque<>(Tile.set(game.rules.sanma(), game.rules.redFives()).stream().filter(t -> !owned.contains(t)).toList());
            for (int s = 0; s < game.rules.players(); s++) {
                int count = (s == from ? 14 : 13) - 3 * game.players[s].melds.size();
                while (game.players[s].hand.size() < count) {
                    int tile = rest.removeFirst(); owned.add(tile); game.players[s].hand.add(tile);
                }
                assertEquals(count, game.players[s].hand.size());
            }
            var unowned = Tile.set(game.rules.sanma(), game.rules.redFives()).stream().filter(t -> !owned.contains(t)).toList();
            game.wall.tiles = new ArrayList<>(Collections.nCopies(owned.size(), Tile.ABSENT));
            game.wall.tiles.addAll(unowned);
            game.wall.cursor = owned.size();
            // Unused green dragons indicate red dragons, which these fixtures do not hold.
            for (int index : new int[]{game.wall.dora.getFirst(), game.wall.ura.getFirst()}) {
                int available = -1;
                for (int i = game.wall.cursor; i < game.wall.tiles.size(); i++)
                    if (Tile.kind(game.wall.tiles.get(i)) == Tile.GREEN && i != game.wall.dora.getFirst()) { available = i; break; }
                if (available >= 0) Collections.swap(game.wall.tiles, index, available);
            }
            game.turn = from;
            game.players[from].drawn = drawn;
            game.players[from].canDeclare = true;
            game.newDecision(RiichiGame.Phase.TURN);
            game.session.dealWaitTicks = 0;
            game.options.set(from, LegalActions.onTurn(game, from));
            game.validate();
        }
        void riichi(int seat) {
            game.players[seat].riichi = true;
            game.players[seat].points -= 1000;
            game.riichiSticks++;
        }
        void act(int seat, RiichiAction.Type type) { act(seat, type, null); }
        void act(int seat, RiichiAction.Type type, Integer tile) {
            RiichiView view = game.view(game.players[seat].member.id);
            for (int i = 0; i < view.actions().size(); i++) {
                RiichiAction action = view.actions().get(i);
                if (action.type() == type && (tile == null || action.tiles().contains(tile))) {
                    assertTrue(game.act(game.players[seat].member.id, view.decision(), i));
                    game.validate();
                    return;
                }
            }
            fail("Missing " + type + " for " + seat + ": " + view.actions());
        }
        void passOthers() {
            int guard = 0;
            while (game.phase() == RiichiGame.Phase.REACTION && guard++ < 4) {
                boolean passed = false;
                for (int s = 0; s < game.rules.players(); s++) {
                    if (game.view(game.players[s].member.id).actions().stream().anyMatch(a -> a.type() == RiichiAction.Type.PASS)) {
                        act(s, RiichiAction.Type.PASS); passed = true; break;
                    }
                }
                if (!passed) break;
            }
        }
    }

    @ParameterizedTest @EnumSource(RiichiPreset.class)
    void drawAndCallClearanceHaveIndependentPresetDefaults(RiichiPreset preset) {
        assertEquals(preset.mahjongSoul() || preset == RiichiPreset.WRC, preset.config().drawsClearFuriten());
        assertEquals(preset == RiichiPreset.WRC, preset.config().callsClearFuriten());
        for (boolean draws : List.of(false, true)) for (boolean calls : List.of(false, true)) {
            var rules = preset.config().with(RiichiRuleOption.DRAWS_CLEAR_FURITEN, draws ? 1 : 0)
                .with(RiichiRuleOption.CALLS_CLEAR_FURITEN, calls ? 1 : 0);
            Fixture f = new Fixture(rules);
            int discarded = f.take("1p").getFirst();
            f.game.players[0].hand.add(discarded);
            f.start(0, discarded);
            var player = f.game.players[1];
            player.temporaryFuriten = true;
            player.riichiFuriten = true;
            f.game.drawNow(1, false, false);
            assertEquals(!draws, player.temporaryFuriten);
            assertTrue(player.riichiFuriten);
            f.act(1, RiichiAction.Type.DISCARD, player.drawn);
            assertFalse(player.temporaryFuriten);
            assertTrue(player.riichiFuriten);
        }
    }

    @Test void onlyTheCallerCanClearTemporaryFuritenOnAPon() {
        for (boolean draws : List.of(false, true)) for (boolean calls : List.of(false, true)) {
            Fixture f = new Fixture(RiichiPreset.TENHOU_4.config()
                .with(RiichiRuleOption.DRAWS_CLEAR_FURITEN, draws ? 1 : 0)
                .with(RiichiRuleOption.CALLS_CLEAR_FURITEN, calls ? 1 : 0));
            f.hand(3, "123456m789p55z11s");
            int discarded = f.take("5z").getFirst();
            f.game.players[0].hand.add(discarded);
            f.start(0, discarded);
            f.game.players[2].temporaryFuriten = true;
            f.act(0, RiichiAction.Type.DISCARD, discarded);
            f.act(3, RiichiAction.Type.PON);
            f.passOthers();
            assertEquals(!calls, f.game.players[3].temporaryFuriten);
            assertTrue(f.game.players[2].temporaryFuriten);
            f.act(3, RiichiAction.Type.DISCARD);
            assertEquals(!calls, f.game.players[3].temporaryFuriten);
        }
    }

    @Test void chiAndOpenKanRespectIndependentCallAndDrawClearance() {
        for (var type : List.of(RiichiAction.Type.CHI, RiichiAction.Type.OPEN_KAN))
            for (boolean draws : List.of(false, true)) for (boolean calls : List.of(false, true)) {
                Fixture f = new Fixture(RiichiPreset.TENHOU_4.config()
                    .with(RiichiRuleOption.DRAWS_CLEAR_FURITEN, draws ? 1 : 0)
                    .with(RiichiRuleOption.CALLS_CLEAR_FURITEN, calls ? 1 : 0));
                boolean kan = type == RiichiAction.Type.OPEN_KAN;
                f.hand(1, kan ? "555z123p789s11s23p" : "12m123p789s1155z");
                int tile = f.take(kan ? "5z" : "3m").getFirst();
                f.game.players[0].hand.add(tile);
                f.start(0, tile);
                f.game.players[1].temporaryFuriten = true;
                f.game.players[2].temporaryFuriten = true;
                f.act(0, RiichiAction.Type.DISCARD, tile);
                f.act(1, type);
                f.passOthers();
                assertEquals(!(calls || kan && draws), f.game.players[1].temporaryFuriten);
                assertTrue(f.game.players[2].temporaryFuriten);
                f.act(1, RiichiAction.Type.DISCARD);
                assertEquals(!kan && !calls, f.game.players[1].temporaryFuriten);
            }
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_3", "TENHOU_3"})
    void northAndKanReplacementWinsKeepRinshanButOnlyKanMarksTheDiscard(RiichiPreset preset) {
        for (boolean kan : List.of(false, true)) {
            var ancient = BuiltinYakuSets.MAHJONG_SOUL_ANCIENT;
            var kanburi = new YakuSet("test:kanburi", MahjongVariant.RIICHI, ancient.name(),
                List.of(ancient.find("mahjongsoul:kanburi")));
            Fixture f = new Fixture(preset.config().withYakuSelection(YakuSelection.of(kanburi)));
            f.hand(1, "123456p789s555z2s");
            f.hand(0, kan ? "1111z123456p789s2s" : "111z123456p789s2s4z");
            int declaration = f.game.players[0].hand.stream()
                .filter(t -> Tile.kind(t) == (kan ? Tile.EAST : Tile.NORTH)).findFirst().orElseThrow();
            f.start(0, declaration);
            int slot = f.game.wall.nextReplacementSlot();
            int winningSlot = -1;
            for (int i = f.game.wall.cursor; i < f.game.wall.tiles.size(); i++)
                if (Tile.kind(f.game.wall.tiles.get(i)) == Tile.kind(TestHands.tiles("2s").getFirst())) {
                    winningSlot = i; break;
                }
            assertTrue(winningSlot >= 0);
            Collections.swap(f.game.wall.tiles, slot, winningSlot);
            f.act(0, kan ? RiichiAction.Type.CLOSED_KAN : RiichiAction.Type.NUKI, declaration);
            f.passOthers();
            var score = LegalActions.score(f.game, 0, f.game.players[0].drawn, true);
            assertNotNull(score);
            assertEquals(0, score.yakuman());
            assertTrue(score.hasYaku("Rinshan"));
            assertTrue(score.han() >= 2);
            assertEquals(kan, f.game.players[0].afterKan);
            var saved = f.game.players[0].save();
            assertEquals(kan, RiichiPlayerState.restore(saved, f.game.players[0].member).afterKan);
            f.act(0, RiichiAction.Type.DISCARD, f.game.players[0].drawn);
            assertEquals(kan, f.game.players[0].afterKan);
            f.act(1, RiichiAction.Type.RON);
            f.passOthers();
            var ron = f.game.view(null).wins().getFirst().score();
            assertEquals(0, ron.yakuman());
            assertEquals(kan, ron.hasYaku("mahjongsoul:kanburi"));
            assertTrue(ron.hasYaku("Haku"));
            assertCalculatorImports(f.game, "after_kong_discard", kan);
        }
    }

    @Test void calculatorPreservesTheLastDrawWhenACustomAwardReplacesHaitei() {
        var rules = RiichiPreset.MAHJONG_SOUL_4.config().withYakuSelection(YakuSelection.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT));
        Fixture f = new Fixture(rules);
        f.hand(1, "123456m123s55z23p1p");
        f.game.players[1].lastDraw = true;
        f.start(1, f.game.players[1].hand.getLast());
        f.act(1, RiichiAction.Type.TSUMO);
        var score = f.game.wins.getFirst().score();
        assertTrue(score.hasYaku("mahjongsoul:ippin_moyue"));
        assertFalse(score.hasYaku("Haitei"));
        assertCalculatorImports(f.game, "haitei", true);
    }

    private static void assertCalculatorImports(RiichiGame game, String flag, boolean expected) {
        var live = CalculatorImports.fromLive(game.view(null)).getFirst();
        var saved = ReplayCodec.decode(ReplayCodec.encode(game.replay), ReplayMatch.class);
        var replay = CalculatorImports.fromReplay(saved, 0).getFirst();
        for (var input : List.of(live, replay)) {
            assertEquals(Boolean.toString(expected), input.situation().get(flag));
            var result = HandCalculators.get(input.variant()).orElseThrow().evaluate(input);
            assertEquals(game.wins.getFirst().score(), assertInstanceOf(CalculatorResult.Complete.class, result).score().nativeScore());
        }
    }

    @Test void declarationPublishesDoubleRiichiOnlyOnAnUninterruptedFirstTurn() {
        for (int state = 0; state < 3; state++) {
            Fixture f = new Fixture(RiichiPreset.TENHOU_4);
            f.hand(0, "123456789m111p56z");
            f.game.players[0].firstTurn = state != 1;
            f.game.uninterrupted = state != 2;
            int discard = f.game.players[0].hand.getLast();
            f.start(0, discard);
            assertFalse(f.game.view(null).seats().getFirst().doubleRiichi());
            f.act(0, RiichiAction.Type.RIICHI, discard);
            assertEquals(state == 0, f.game.view(null).seats().getFirst().doubleRiichi());
            assertEquals(state == 0, f.game.view(f.game.players[1].member.id).seats().getFirst().doubleRiichi());
        }
    }

    @Test void automaticWinClaimsConcealedKanRobberyWithoutTakingAReplacementTile() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "11m19p19s1234567z");
        f.hand(0, "9999m");
        int fourth = f.game.players[0].hand.getLast();
        f.start(0, fourth);
        for (int seat = 1; seat < 4; seat++) {
            assertTrue(f.game.session.configureAutomation(f.game.players[seat].member.id, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.WIN, true));
            assertTrue(f.game.session.configureAutomation(f.game.players[seat].member.id, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.NO_CALLS, true));
        }
        f.act(0, RiichiAction.Type.CLOSED_KAN, fourth);
        for (int tick = 0; tick < RiichiGame.AUTO_ACTION_TICKS + 3; tick++) f.game.tick();
        f.game.validate();
        assertEquals(List.of(1), f.game.view(null).wins().stream().map(RiichiView.Win::seat).toList());
        assertTrue(f.game.players[0].melds.isEmpty());
        assertEquals(0, f.game.wall.replacementIndex);
    }

    @Test void automaticWinsUseLegalScoringAndPreserveSimultaneousRonPriority() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "123456789m111p5z");
        f.hand(2, "123456789p111s5z");
        f.hand(3, "123456789s111m5z");
        int discarded = f.take("5z").getFirst();
        f.game.players[0].hand.add(discarded);
        for (int seat = 1; seat <= 3; seat++) f.riichi(seat);
        f.start(0, discarded);
        for (int seat = 1; seat <= 3; seat++) {
            UUID player = f.game.players[seat].member.id;
            assertTrue(f.game.session.configureAutomation(player, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.WIN, true));
            assertTrue(f.game.session.configureAutomation(player, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.NO_CALLS, true));
        }
        f.act(0, RiichiAction.Type.DISCARD, discarded);
        for (int i = 0; i < RiichiGame.AUTO_ACTION_TICKS + 3; i++) { f.game.tick(); f.game.validate(); }
        assertEquals(List.of(1, 2, 3), f.game.view(null).wins().stream().map(RiichiView.Win::seat).toList());
        assertTrue(f.game.view(null).wins().stream().allMatch(win -> win.score().ron() > 0));
    }

    @Test void automaticTsumoSettlesInsteadOfDiscardingTheWinningTile() {
        Fixture f = new Fixture(RiichiPreset.TENHOU_4);
        f.hand(0, "123456789m111p55z");
        f.riichi(0);
        f.game.honba = 2;
        int drawn = f.game.players[0].hand.getLast();
        f.start(0, drawn);
        assertTrue(f.game.session.configureAutomation(f.game.players[0].member.id, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.WIN, true));
        assertTrue(f.game.session.configureAutomation(f.game.players[0].member.id, f.game.session.tableId(), f.game.session.incarnation(), f.game.decision(), MatchAutomation.Option.DISCARD, true));
        for (int i = 0; i < RiichiGame.AUTO_ACTION_TICKS; i++) f.game.tick();
        f.game.validate();
        assertEquals(1, f.game.view(null).wins().size());
        assertEquals(0, f.game.view(null).wins().getFirst().seat());
        assertTrue(f.game.players[0].river.isEmpty());
        assertTrue(f.game.players[0].hand.contains(drawn));
        var result = f.game.view(null);
        long payment = result.wins().getFirst().score().tsumoChild();
        var transfers = new ArrayList<PointTransfer>();
        for (int payer = 1; payer <= 3; payer++) transfers.add(new PointTransfer(payer, 0, payment));
        for (int payer = 1; payer <= 3; payer++) transfers.add(new PointTransfer(payer, 0, 200));
        assertEquals(transfers, result.transfers());
        assertEquals(3 * (payment + 200) + 1000, result.deltas().getFirst().longValue());
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_4", "TENHOU_4", "M_LEAGUE", "JPML_A", "WRC"})
    void simultaneousRonUsesRulesetPriorityRatherThanPacketArrival(RiichiPreset rules) {
        Fixture f = new Fixture(rules);
        f.hand(1, "123456789m111p5z");
        f.hand(2, "123456789p111s5z");
        f.hand(3, "123456789s111m5z");
        int discarded = f.take("5z").getFirst();
        f.game.players[0].hand.add(discarded);
        for (int s = 1; s <= 3; s++) f.riichi(s);
        f.game.honba = 2;
        f.start(0, discarded);
        int[] before = Arrays.stream(f.game.players).mapToInt(p -> p.points).toArray();
        f.act(0, RiichiAction.Type.DISCARD, discarded);
        long token = f.game.view(f.game.players[1].member.id).decision();
        f.act(3, RiichiAction.Type.RON);
        assertEquals(token, f.game.view(f.game.players[1].member.id).decision(), "Another response must not stale a simultaneous choice");
        f.act(2, RiichiAction.Type.RON);
        f.act(1, RiichiAction.Type.RON);
        if (rules == RiichiPreset.TENHOU_4) {
            assertEquals("triple_ron", f.game.view(null).result());
            assertTrue(f.game.view(null).wins().isEmpty());
            assertArrayEquals(before, Arrays.stream(f.game.players).mapToInt(p -> p.points).toArray());
        } else {
            var winners = f.game.view(null).wins();
            assertEquals(rules.headBump() ? List.of(1) : List.of(1,2,3), winners.stream().map(RiichiView.Win::seat).toList());
            for (var win : winners) {
                int extra = win.seat() == 1 ? 3600 : 0;
                assertEquals(win.score().ron() + extra, f.game.players[win.seat()].points - before[win.seat()]);
            }
        }
    }

    @Test void ronBeatsEarlierPonAndChiRequests() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "45p1236789s55z19m");
        f.hand(2, "123456789m55s78p");
        f.hand(3, "66p123456s11z789m");
        f.riichi(2);
        int discarded = f.take("6p").getFirst();
        f.game.players[0].hand.add(discarded);
        f.start(0, discarded);
        f.act(0, RiichiAction.Type.DISCARD, discarded);
        f.act(3, RiichiAction.Type.PON);
        f.act(1, RiichiAction.Type.CHI);
        f.act(2, RiichiAction.Type.RON);
        assertEquals(List.of(2), f.game.view(null).wins().stream().map(RiichiView.Win::seat).toList());
        assertTrue(f.game.players[1].melds.isEmpty()); assertTrue(f.game.players[3].melds.isEmpty());
    }

    @Test void botRonSettlesBeforeHumanCallOnlyChoices() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "45p1236789s55z19m");
        f.hand(2, "123456789m55s78p");
        f.hand(3, "66p123456s11z789m");
        f.riichi(2);
        f.game.players[2].member.bot = true;
        int discarded = f.take("6p").getFirst();
        f.game.players[0].hand.add(discarded);
        f.start(0, discarded);

        f.act(0, RiichiAction.Type.DISCARD, discarded);

        assertEquals(List.of(2), f.game.view(null).wins().stream().map(RiichiView.Win::seat).toList());
        assertTrue(f.game.players[1].melds.isEmpty());
        assertTrue(f.game.players[3].melds.isEmpty());
        assertEquals(List.of(new RiichiAction(RiichiAction.Type.SKIP_SETTLEMENT), new RiichiAction(RiichiAction.Type.SETTLEMENT_DONE)),
            f.game.view(f.game.players[1].member.id).actions());
    }

    @Test void botRonStillWaitsForAnotherPlayersRon() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "123456789m111p5z");
        f.hand(2, "123456789p111s5z");
        int discarded = f.take("5z").getFirst();
        f.game.players[0].hand.add(discarded);
        f.riichi(1);
        f.riichi(2);
        f.game.players[2].member.bot = true;
        f.start(0, discarded);

        f.act(0, RiichiAction.Type.DISCARD, discarded);
        assertEquals(RiichiGame.Phase.REACTION, f.game.phase());
        assertTrue(f.game.view(f.game.players[1].member.id).actions().stream().anyMatch(a -> a.type() == RiichiAction.Type.RON));
        f.act(1, RiichiAction.Type.RON);

        assertEquals(List.of(1, 2), f.game.view(null).wins().stream().map(RiichiView.Win::seat).toList());
        var result = f.game.view(null);
        assertEquals(result.wins().stream().map(w -> new PointTransfer(0, w.seat(), w.score().ron())).toList(), result.transfers());
    }

    @Test void paoRonRecordsBothLiableSeats() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(1, "12m11p");
        for (String dragons : List.of("555z", "666z", "777z")) {
            var tiles = f.take(dragons);
            f.game.players[1].melds.add(new Meld(Meld.Type.TRIPLET, tiles, 2, tiles.getFirst()));
        }
        f.game.players[1].dragonPao = 2;
        int discard = f.take("3m").getFirst();
        f.game.players[0].hand.add(discard);
        f.start(0, discard);
        f.act(0, RiichiAction.Type.DISCARD, discard);
        f.act(1, RiichiAction.Type.RON);
        assertEquals(List.of(new PointTransfer(2, 1, 16000), new PointTransfer(0, 1, 16000)), f.game.view(null).transfers());
    }

    @Test void paoTriggersOnlyWhenTheCalledMeldCompletesTheDragonOrWindSet() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        var white = f.take("555z");
        var green = f.take("666z");
        f.game.players[0].melds.add(new Meld(Meld.Type.TRIPLET, white, 1, white.getFirst()));
        f.game.players[0].melds.add(new Meld(Meld.Type.TRIPLET, green, 2, green.getFirst()));
        f.hand(0, "7777z34p1m");
        int chiTile = f.take("5p").getFirst();
        f.game.players[3].hand.add(chiTile);
        int red = f.game.players[0].hand.stream().filter(t -> Tile.kind(t) == Tile.RED).findFirst().orElseThrow();
        f.start(0, red);
        f.act(0, RiichiAction.Type.CLOSED_KAN, red);
        f.passOthers();
        assertEquals(-1, f.game.players[0].dragonPao);
        f.act(0, RiichiAction.Type.DISCARD, f.game.players[0].drawn);
        f.passOthers();
        for (int seat = 1; seat < 3; seat++) {
            f.act(seat, RiichiAction.Type.DISCARD, f.game.players[seat].drawn);
            f.passOthers();
        }
        f.act(3, RiichiAction.Type.DISCARD, chiTile);
        f.act(0, RiichiAction.Type.CHI);
        f.passOthers();
        assertEquals(-1, f.game.players[0].dragonPao);

        Fixture pos = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        var w = pos.take("555z");
        var g = pos.take("666z");
        pos.game.players[0].melds.add(new Meld(Meld.Type.TRIPLET, w, 1, w.getFirst()));
        pos.game.players[0].melds.add(new Meld(Meld.Type.TRIPLET, g, 3, g.getFirst()));
        pos.hand(0, "77z12345m");
        int thirdDragon = pos.take("7z").getFirst();
        pos.game.players[2].hand.add(thirdDragon);
        int junk = pos.take("1p").getFirst();
        pos.game.players[0].hand.add(junk);
        pos.start(0, junk);
        pos.act(0, RiichiAction.Type.DISCARD, junk);
        pos.passOthers();
        pos.act(1, RiichiAction.Type.DISCARD, pos.game.players[1].drawn);
        pos.passOthers();
        pos.act(2, RiichiAction.Type.DISCARD, thirdDragon);
        pos.act(0, RiichiAction.Type.PON);
        pos.passOthers();
        assertEquals(2, pos.game.players[0].dragonPao);
    }

    @Test void exhaustiveDrawRecordsEachNotReadySeatPayingEachReadySeat() {
        Fixture f = new Fixture(RiichiPreset.TENHOU_4);
        f.hand(0, "123456m234p678s1z");
        f.hand(1, "123456p234s678m2z");
        f.hand(2, "147m147p159s1234z");
        f.hand(3, "258m258p258s5677z");
        int drawn = f.take("4s").getFirst();
        f.game.players[2].hand.add(drawn);
        f.start(2, drawn);
        f.game.players[2].hand.remove(Integer.valueOf(drawn));
        f.game.players[2].drawn = Tile.ABSENT;
        f.game.players[2].river.add(new RiichiDiscard(drawn, false, false, true));
        f.game.recorder = null;
        RiichiSettlement.exhaustive(f.game);
        var result = f.game.view(null);
        assertEquals(List.of(1500, 1500, -1500, -1500), result.deltas());
        assertEquals(List.of(new PointTransfer(2, 0, 750), new PointTransfer(2, 1, 750),
            new PointTransfer(3, 0, 750), new PointTransfer(3, 1, 750)), result.transfers());
        assertEquals(result.transfers(), new com.google.gson.Gson().fromJson(
            new com.google.gson.Gson().toJson(result), RiichiView.class).transfers());
    }

    @Test void equivalentPhysicalCopiesYieldOnePonChoice() {
        Fixture f = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        f.hand(3, "666p");
        int discarded = f.take("6p").getFirst();
        f.game.players[0].hand.add(discarded);
        f.start(0, discarded);
        f.act(0, RiichiAction.Type.DISCARD, discarded);

        assertEquals(1, f.game.view(f.game.players[3].member.id).actions().stream()
            .filter(a -> a.type() == RiichiAction.Type.PON).count());
    }

    @Test void redFiveConsumptionRemainsASeparatePonAndChiChoice() {
        Fixture pon = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        pon.hand(3, "555p");
        int ponDiscard = pon.take("5p").getFirst();
        pon.game.players[0].hand.add(ponDiscard);
        pon.start(0, ponDiscard);
        pon.act(0, RiichiAction.Type.DISCARD, ponDiscard);
        var ponChoices = pon.game.view(pon.game.players[3].member.id).actions().stream()
            .filter(a -> a.type() == RiichiAction.Type.PON).toList();
        assertEquals(2, ponChoices.size());
        assertEquals(Set.of(0L, 1L), ponChoices.stream()
            .map(a -> a.tiles().stream().filter(Tile::red).count()).collect(java.util.stream.Collectors.toSet()));

        Fixture chi = new Fixture(RiichiPreset.MAHJONG_SOUL_4);
        chi.hand(1, "4455p");
        int chiDiscard = chi.take("6p").getFirst();
        chi.game.players[0].hand.add(chiDiscard);
        chi.start(0, chiDiscard);
        chi.act(0, RiichiAction.Type.DISCARD, chiDiscard);
        var chiChoices = chi.game.view(chi.game.players[1].member.id).actions().stream()
            .filter(a -> a.type() == RiichiAction.Type.CHI).toList();
        assertEquals(2, chiChoices.size());
        assertEquals(Set.of(0L, 1L), chiChoices.stream()
            .map(a -> a.tiles().stream().filter(Tile::red).count()).collect(java.util.stream.Collectors.toSet()));
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"TENHOU_4", "WRC"})
    void aCallClearsTemporaryFuritenOnlyUnderWrcRules(RiichiPreset rules) {
        Fixture f = new Fixture(rules);
        f.hand(3, "123456m789p55z11s");
        int discarded = f.take("5z").getFirst();
        f.game.players[0].hand.add(discarded);
        f.start(0, discarded);
        f.act(0, RiichiAction.Type.DISCARD, discarded);
        assertTrue(f.game.view(f.game.players[3].member.id).actions().stream().anyMatch(a -> a.type() == RiichiAction.Type.RON));
        f.act(3, RiichiAction.Type.PON);
        f.passOthers();
        assertEquals(RiichiGame.Phase.TURN, f.game.phase());
        assertEquals(3, f.game.turn);
        assertEquals(rules != RiichiPreset.WRC, f.game.players[3].temporaryFuriten);
        f.act(3, RiichiAction.Type.DISCARD);
        assertEquals(rules != RiichiPreset.WRC, f.game.players[3].temporaryFuriten);
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_4", "TENHOU_4", "M_LEAGUE", "JPML_A", "WRC"})
    void concealedKanRobberyIsKokushiAndMahjongSoulOnly(RiichiPreset rules) {
        Fixture f = new Fixture(rules);
        f.hand(1, "11m19p19s1234567z");
        f.hand(0, "9999m");
        int fourth = f.game.players[0].hand.getLast();
        f.start(0, fourth);
        f.act(0, RiichiAction.Type.CLOSED_KAN, fourth);
        if (rules.mahjongSoul()) {
            assertEquals(RiichiGame.Phase.REACTION, f.game.phase());
            assertTrue(f.game.view(null).focus().declaration());
            assertEquals(fourth, f.game.view(null).focus().tile());
            f.act(1, RiichiAction.Type.RON); f.passOthers();
            assertEquals(1, f.game.view(null).wins().size());
            assertTrue(f.game.players[0].melds.isEmpty());
            assertEquals(0, f.game.wall.replacementIndex);
            assertEquals(1, f.game.wall.revealed);
        } else {
            assertEquals(RiichiGame.Phase.TURN, f.game.phase());
            assertEquals(1, f.game.players[0].melds.size());
            assertEquals(1, f.game.wall.replacementIndex);
            assertEquals(rules.kanDora() ? 2 : 1, f.game.wall.revealed);
        }
    }

    @Test void wrcYakulessPassStillCausesTemporaryFuriten() {
        Fixture f = new Fixture(RiichiPreset.WRC);
        f.hand(3, "123m456p789s44z45m");
        int discarded = f.take("6m").getFirst();
        f.game.players[0].hand.add(discarded);
        f.start(0, discarded);
        f.act(0, RiichiAction.Type.DISCARD, discarded);
        assertTrue(f.game.players[3].temporaryFuriten);
        assertTrue(f.game.view(f.game.players[3].member.id).actions().stream().noneMatch(a -> a.type() == RiichiAction.Type.RON));
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_3", "TENHOU_3"})
    void equivalentNorthCopiesOfferOneDeclarationAtATime(RiichiPreset rules) {
        for (int count = 2; count <= 4; count++) {
            Fixture f = new Fixture(rules);
            f.hand(0, "4".repeat(count) + "z");
            int drawn = f.take("1p").getFirst();
            f.game.players[0].hand.add(drawn);
            f.start(0, drawn);
            for (int extracted = 0; extracted < count; extracted++) {
                var actions = f.game.view(f.game.players[0].member.id).actions();
                var norths = actions.stream().filter(a -> a.type() == RiichiAction.Type.NUKI).toList();
                assertEquals(1, norths.size());
                assertEquals(count - extracted, actions.stream()
                    .filter(a -> a.type() == RiichiAction.Type.DISCARD && Tile.kind(a.tiles().getFirst()) == Tile.NORTH).count());
                int north = norths.getFirst().tiles().getFirst();
                f.act(0, RiichiAction.Type.NUKI, north);
                f.passOthers();
                assertEquals(extracted + 1, f.game.players[0].norths.size());
                assertTrue(f.game.players[0].norths.contains(north));
                assertFalse(f.game.players[0].hand.contains(north));
                assertEquals(extracted + 1, f.game.wall.replacementIndex);
                assertEquals(RiichiGame.Phase.TURN, f.game.phase());
                f.game.validate();
            }
            assertTrue(f.game.view(f.game.players[0].member.id).actions().stream()
                .noneMatch(a -> a.type() == RiichiAction.Type.NUKI));
        }
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_3", "TENHOU_3"})
    void riichiNorthChoiceOnlyConsumesTheDrawnNorth(RiichiPreset rules) {
        for (String draw : List.of("4z", "2s")) {
            Fixture f = new Fixture(rules);
            f.hand(0, "123456789p444z1s");
            int drawn = f.take(draw).getFirst();
            f.game.players[0].hand.add(drawn);
            f.riichi(0);
            f.start(0, drawn);
            var norths = f.game.view(f.game.players[0].member.id).actions().stream()
                .filter(a -> a.type() == RiichiAction.Type.NUKI).toList();
            if (Tile.kind(drawn) == Tile.NORTH) {
                assertEquals(List.of(new RiichiAction(RiichiAction.Type.NUKI, drawn)), norths);
                f.act(0, RiichiAction.Type.NUKI, drawn);
                f.passOthers();
                assertEquals(List.of(drawn), f.game.players[0].norths);
                assertEquals(3, f.game.players[0].hand.stream().filter(t -> Tile.kind(t) == Tile.NORTH).count());
                f.game.validate();
            } else assertTrue(norths.isEmpty());
        }
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_3", "TENHOU_3"})
    void automaticNorthUsesTheLegalDeclarationAndReplacementDraw(RiichiPreset rules) {
        Fixture f = new Fixture(rules);
        f.hand(0, "147p258s19m11235z");
        int north = f.take("4z").getFirst();
        f.game.players[0].hand.add(north);
        f.start(0, north);
        assertTrue(f.game.configureAutoPlay(f.game.players[0].member.id, f.game.decision(), RiichiAutoPlay.Option.KITA, true));
        for (int tick = 0; tick < RiichiGame.AUTO_ACTION_TICKS; tick++) f.game.tick();
        f.passOthers();
        assertEquals(List.of(north), f.game.players[0].norths);
        assertEquals(1, f.game.wall.replacementIndex);
        assertEquals(RiichiGame.Phase.TURN, f.game.phase());
        assertNotEquals(north, f.game.players[0].drawn);
        assertTrue(f.game.players[0].river.isEmpty());
        f.game.validate();
    }

    @ParameterizedTest @EnumSource(value = RiichiPreset.class, names = {"MAHJONG_SOUL_3", "TENHOU_3"})
    void automaticNorthCanBeRobbedByOrdinaryYakuButDoesNotGiveChankan(RiichiPreset rules) {
        Fixture f = new Fixture(rules);
        f.hand(1, "123456789p111s4z");
        int north = f.take("4z").getFirst();
        f.game.players[0].hand.add(north);
        f.start(0, north);
        assertTrue(f.game.configureAutoPlay(f.game.players[0].member.id, f.game.decision(), RiichiAutoPlay.Option.KITA, true));
        for (int tick = 0; tick < RiichiGame.AUTO_ACTION_TICKS; tick++) f.game.tick();
        f.game.validate();
        f.act(1, RiichiAction.Type.RON); f.passOthers();
        assertTrue(f.game.players[0].norths.isEmpty());
        assertEquals(0, f.game.wall.replacementIndex);
        assertFalse(f.game.view(null).wins().getFirst().score().hasYaku("Chankan"));
        assertEquals(0, f.game.view(null).wins().getFirst().score().yakuman());
    }

    @Test void fourKanPaoAssignsLiabilityOnlyWhenEnabled() {
        for (boolean enabled : List.of(false, true)) {
            var rules = RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.SUUKANTSU_PAO, enabled ? 1 : 0);
            Fixture f = new Fixture(rules);
            for (String quad : List.of("2222p", "3333p", "4444p")) {
                var tiles = f.take(quad);
                f.game.players[1].melds.add(new Meld(Meld.Type.CONCEALED_QUAD, tiles, 1, Tile.ABSENT));
            }
            f.hand(1, "111p5z");
            int kanTile = f.take("1p").getFirst();
            f.game.players[2].hand.add(kanTile);
            int ronTile = f.take("5z").getFirst();
            f.game.players[0].hand.add(ronTile);
            int junk0 = f.take("9m").getFirst();
            int junk2 = f.take("9s").getFirst();
            f.game.players[0].hand.add(junk0);
            f.game.players[2].hand.add(junk2);
            f.start(2, junk2);
            f.act(2, RiichiAction.Type.DISCARD, kanTile);
            f.act(1, RiichiAction.Type.OPEN_KAN);
            f.passOthers();
            assertEquals(enabled ? 2 : -1, f.game.players[1].kanPao);
            int winDiscard = f.game.players[1].drawn;
            f.act(1, RiichiAction.Type.DISCARD, winDiscard);
            f.passOthers();
            f.act(2, RiichiAction.Type.DISCARD, f.game.players[2].drawn);
            f.passOthers();
            f.act(3, RiichiAction.Type.DISCARD, f.game.players[3].drawn);
            f.passOthers();
            f.act(0, RiichiAction.Type.DISCARD, ronTile);
            f.act(1, RiichiAction.Type.RON);
            var expected = enabled
                ? List.of(new PointTransfer(2, 1, 16000), new PointTransfer(0, 1, 16000))
                : List.of(new PointTransfer(0, 1, 32000));
            assertEquals(expected, f.game.view(null).transfers());
        }
    }

    @Test void calculatorUsesTheOrderOfKongsNotTheOrderOfMelds() {
        for (boolean enabled : List.of(false, true)) for (boolean addedLast : List.of(false, true)) {
            var rules = RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.SUUKANTSU_PAO, enabled ? 1 : 0);
            var f = new Fixture(rules);
            f.hand(0, "1112223334445m");
            f.hand(1, "22111333444p5z9m");
            f.hand(2, "134p1112223334s");
            f.hand(3, "6667778889995s");
            int first = f.take("2p").getFirst();
            var replacements = f.take(addedLast ? "87m2p5z" : "2p87m5z");
            startRecordedHand(f, first, replacements);

            f.act(0, RiichiAction.Type.DISCARD, first);
            f.act(1, RiichiAction.Type.PON);
            f.passOthers();
            var south = f.game.players[1];
            int discard = south.hand.stream().filter(t -> Tile.kind(t) == Tile.parseKind("9m")).findFirst().orElseThrow();
            for (String face : List.of("3p", "4p", "1p")) {
                f.act(1, RiichiAction.Type.DISCARD, discard);
                f.passOthers();
                int called = f.game.players[2].hand.stream().filter(t -> Tile.kind(t) == Tile.parseKind(face)).findFirst().orElseThrow();
                f.act(2, RiichiAction.Type.DISCARD, called);
                f.act(1, RiichiAction.Type.OPEN_KAN);
                f.passOthers();
                // The pon stays first in both hands. Only the timing of the extra 2p differs.
                if (Tile.kind(south.drawn) == Tile.parseKind("2p")) {
                    f.act(1, RiichiAction.Type.ADDED_KAN);
                    f.passOthers();
                }
                discard = south.drawn;
            }
            f.act(1, RiichiAction.Type.TSUMO);
            boolean liable = enabled && !addedLast;
            assertEquals(liable ? 2 : -1, south.kanPao);
            assertEquals(liable ? List.of(0, 33600, -32600, 0) : List.of(-16200, 33600, -8200, -8200), f.game.view(null).deltas());
            assertFourKanImports(f.game);
        }
    }

    private static void startRecordedHand(Fixture f, int first, List<Integer> replacements) {
        var game = f.game;
        game.honba = 2;
        game.players[3].points -= 1000;
        game.riichiSticks = 1;
        var wall = game.wall;
        wall.tiles.clear();
        for (int i = 0; i < 12; i += 4)
            for (var player : game.players) wall.tiles.addAll(player.hand.subList(i, i + 4));
        for (var player : game.players) wall.tiles.add(player.hand.get(12));
        wall.tiles.add(first);
        for (int tile : game.suppliedTiles) if (!f.owned.contains(tile)) wall.tiles.add(tile);
        wall.tiles.addAll(replacements.reversed());
        wall.captureInitial();
        for (int i = 0; i < 52; i++) wall.draw();
        game.recorder = new ReplayRecorder(game);
        game.session.dealWaitTicks = 0;
        game.drawNow(0, false, false);
        game.validate();
    }

    private static void assertFourKanImports(RiichiGame game) {
        var view = game.view(null);
        var saved = com.google.gson.JsonParser.parseString(TableSessionCodec.save(game.session)).getAsJsonObject();
        saved.getAsJsonObject("state").getAsJsonObject("game").getAsJsonArray("wins")
            .get(0).getAsJsonObject().remove("kanPao");
        var legacy = (RiichiSession) TableSessionCodec.restore(saved.toString());
        var replay = ReplayCodec.decode(ReplayCodec.encode(game.replay), ReplayMatch.class);
        var calculator = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
        var live = CalculatorImports.fromLive(view).getFirst();
        for (var input : List.of(live, CalculatorImports.fromLive(legacy.view(null)).getFirst(),
            CalculatorImports.fromReplay(replay, 0).getFirst())) {
            var score = assertInstanceOf(CalculatorResult.Complete.class, calculator.evaluate(input)).score();
            assertEquals(view.wins().getFirst().score(), score.nativeScore());
            assertEquals(view.deltas().stream().map(Integer::longValue).toList(), score.deltas());
        }
        if (!game.rules.suukantsuPao() || game.players[1].kanPao >= 0) return;
        // Editing an earlier supplier invalidates the imported order, even with the same last called tile.
        var melds = new ArrayList<>(live.melds());
        var second = melds.get(1);
        melds.set(1, new Meld(second.type(), second.tiles(), 3, second.calledTile()));
        var edited = new CalculatorInput(live.variant(), live.rules(), live.concealed(), melds, live.winningTile(),
            live.doraIndicators(), live.uraIndicators(), live.flowers(), live.norths(), live.situation(), live.seen());
        var score = assertInstanceOf(CalculatorResult.Complete.class, calculator.evaluate(edited)).score();
        assertEquals(List.of(0L, 33600L, -32600L, 0L), score.deltas());
    }

    @Test void doubleYakumanBigFourWindsPaoSplitsOrPaysTwoYakumanUnits() {
        for (boolean doubleYakuman : List.of(false, true)) {
            var rules = RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.DOUBLE_YAKUMAN, doubleYakuman ? 1 : 0);
            Fixture tsumo = new Fixture(rules);
            for (String wind : List.of("111z", "222z", "333z")) {
                var tiles = tsumo.take(wind);
                tsumo.game.players[1].melds.add(new Meld(Meld.Type.TRIPLET, tiles, 3, tiles.getFirst()));
            }
            tsumo.hand(1, "44z99s");
            int feed = tsumo.take("4z").getFirst();
            tsumo.game.players[2].hand.add(feed);
            int draw2 = tsumo.take("9m").getFirst();
            tsumo.game.players[2].hand.add(draw2);
            tsumo.start(2, draw2);
            int fifthIndex = -1;
            for (int i = tsumo.game.wall.cursor; i < tsumo.game.wall.tiles.size(); i++) {
                if (Tile.kind(tsumo.game.wall.tiles.get(i)) == Tile.parseKind("9s")) { fifthIndex = i; break; }
            }
            assertTrue(fifthIndex >= 0);
            Collections.swap(tsumo.game.wall.tiles, tsumo.game.wall.cursor + 3, fifthIndex);
            tsumo.act(2, RiichiAction.Type.DISCARD, feed);
            tsumo.act(1, RiichiAction.Type.PON);
            tsumo.passOthers();
            assertEquals(2, tsumo.game.players[1].windPao);
            tsumo.act(1, RiichiAction.Type.DISCARD, tsumo.game.players[1].hand.stream()
                .filter(t -> Tile.kind(t) == Tile.parseKind("9s")).findFirst().orElseThrow());
            tsumo.passOthers();
            tsumo.act(2, RiichiAction.Type.DISCARD, tsumo.game.players[2].drawn);
            tsumo.passOthers();
            tsumo.act(3, RiichiAction.Type.DISCARD, tsumo.game.players[3].drawn);
            tsumo.passOthers();
            tsumo.act(0, RiichiAction.Type.DISCARD, tsumo.game.players[0].drawn);
            tsumo.passOthers();
            tsumo.act(1, RiichiAction.Type.TSUMO);
            assertEquals(doubleYakuman ? 2 : 1, tsumo.game.view(null).wins().getFirst().score().yakuman());
            assertEquals(List.of(new PointTransfer(2, 1, doubleYakuman ? 64000 : 32000)),
                tsumo.game.view(null).transfers());

            Fixture ron = new Fixture(rules);
            for (String wind : List.of("111z", "222z", "333z")) {
                var tiles = ron.take(wind);
                ron.game.players[1].melds.add(new Meld(Meld.Type.TRIPLET, tiles, 3, tiles.getFirst()));
            }
            ron.hand(1, "44z19m");
            int ronFeed = ron.take("4z").getFirst();
            ron.game.players[2].hand.add(ronFeed);
            int ronTile = ron.take("1m").getFirst();
            ron.game.players[0].hand.add(ronTile);
            int ronDraw2 = ron.take("9s").getFirst();
            ron.game.players[2].hand.add(ronDraw2);
            ron.start(2, ronDraw2);
            ron.act(2, RiichiAction.Type.DISCARD, ronFeed);
            ron.act(1, RiichiAction.Type.PON);
            ron.passOthers();
            ron.act(1, RiichiAction.Type.DISCARD, ron.game.players[1].hand.stream()
                .filter(t -> Tile.kind(t) == Tile.parseKind("9m")).findFirst().orElseThrow());
            ron.passOthers();
            ron.act(2, RiichiAction.Type.DISCARD, ron.game.players[2].drawn);
            ron.passOthers();
            ron.act(3, RiichiAction.Type.DISCARD, ron.game.players[3].drawn);
            ron.passOthers();
            ron.act(0, RiichiAction.Type.DISCARD, ronTile);
            ron.act(1, RiichiAction.Type.RON);
            int half = doubleYakuman ? 32000 : 16000;
            assertEquals(List.of(new PointTransfer(2, 1, half), new PointTransfer(0, 1, half)),
                ron.game.view(null).transfers());
        }
    }

    @Test void fourWindsAbortsOnlyWhenUninterruptedAndMatchingUnderAbortiveRules() {
        for (var preset : List.of(RiichiPreset.TENHOU_4, RiichiPreset.M_LEAGUE)) {
            Fixture f = new Fixture(preset);
            f.game.uninterrupted = true;
            for (int seat = 0; seat < 4; seat++) f.hand(seat, "1z");
            int startTile = f.take("9m").getFirst();
            f.game.players[0].hand.add(startTile);
            f.start(0, startTile);
            for (int seat = 0; seat < 4; seat++) {
                int wind = f.game.players[seat].hand.stream()
                    .filter(t -> Tile.kind(t) == Tile.EAST).findFirst().orElseThrow();
                f.act(seat, RiichiAction.Type.DISCARD, wind);
                f.passOthers();
            }
            if (preset.abortiveDraws()) {
                assertEquals("four_winds", f.game.view(null).result());
                assertTrue(f.game.view(null).wins().isEmpty());
                assertEquals(List.of(0, 0, 0, 0), f.game.view(null).deltas());
            } else {
                assertEquals("playing", f.game.view(null).result());
                assertEquals(RiichiGame.Phase.TURN, f.game.phase());
            }
        }

        Fixture mismatch = new Fixture(RiichiPreset.TENHOU_4);
        mismatch.game.uninterrupted = true;
        for (int seat = 0; seat < 3; seat++) mismatch.hand(seat, "1z");
        mismatch.hand(3, "2z");
        int startTile = mismatch.take("9m").getFirst();
        mismatch.game.players[0].hand.add(startTile);
        mismatch.start(0, startTile);
        for (int seat = 0; seat < 4; seat++) {
            int expectedKind = seat < 3 ? Tile.EAST : Tile.SOUTH;
            int wind = mismatch.game.players[seat].hand.stream()
                .filter(t -> Tile.kind(t) == expectedKind).findFirst().orElseThrow();
            mismatch.act(seat, RiichiAction.Type.DISCARD, wind);
            mismatch.passOthers();
        }
        assertEquals("playing", mismatch.game.view(null).result());
        assertEquals(RiichiGame.Phase.TURN, mismatch.game.phase());
    }
}
