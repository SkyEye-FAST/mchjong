package top.skyeyefast.mchjong.engine;

import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HandScoreTest {
    @Test void standingsUseStrictRiichiPaymentBoundariesWithHonbaAndDeposits() {
        var variant = MahjongVariant.RIICHI;
        var situation = Map.of("seat_wind", "south", "honba", "1", "deposits", "1");
        var rules = RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.KIRIAGE_MANGAN, 0);
        var points = List.of(16_999L, 0L, 8_999L, 13_199L);
        var targets = CalculatorStandings.overtakes(variant, rules, points, situation);
        assertEquals(List.of(0, 3, 2), targets.stream().map(Overtake::seat).toList());
        var ron = new Requirement(3, 60, null, 9_000, List.of(7_700L, 0L, 0L, 0L));
        assertEquals(ron, targets.getFirst().direct());
        assertEquals(ron, targets.getLast().other());

        var selfDrawPoints = List.of(13_199L, 0L, -1L, -1L);
        var manganRon = new Requirement(3, 0, "score.mangan", 9_300, List.of(8_000L, 0L, 0L, 0L));
        assertEquals(new Requirement(3, 60, null, 9_200, List.of(3_900L, 0L, 2_000L, 2_000L)),
            CalculatorStandings.overtakes(variant, rules, selfDrawPoints, situation).getFirst().selfDraw());
        assertEquals(manganRon, CalculatorStandings.overtakes(variant, rules, List.of(17_000L, 0L, -1L, -1L),
            situation).getFirst().direct());

        var kiriage = rules.with(RiichiRuleOption.KIRIAGE_MANGAN, 1);
        var rounded = CalculatorStandings.overtakes(variant, kiriage, points, situation);
        assertEquals(manganRon, rounded.getFirst().direct());
        assertEquals(manganRon, rounded.getLast().other());
        assertEquals(new Requirement(3, 0, "score.mangan", 9_300, List.of(4_000L, 0L, 2_000L, 2_000L)),
            CalculatorStandings.overtakes(variant, kiriage, selfDrawPoints, situation).getFirst().selfDraw());
    }

    @Test void standingsReturnNoRequirementsBeyondTheMaximumAndKeepTiedSeatsInWindOrder() {
        var rules = RiichiPreset.TENHOU_4.config();
        var targets = CalculatorStandings.overtakes(MahjongVariant.RIICHI, rules,
            List.of(1_000_000L, 0L, 1_000_000L, 0L), Map.of("seat_wind", "south"));
        assertEquals(new Overtake(0, 1_000_000, null, null, null), targets.get(0));
        assertEquals(new Overtake(2, 1_000_000, null, null, null), targets.get(1));
        assertEquals(3, targets.get(2).seat());
        assertEquals(0, targets.get(2).gap());
        assertNotNull(targets.get(2).direct());
    }

    @Test void hongKongStandingsChargeTheResponsibleSeatOnlyForTheConfiguredSelfDraw() {
        var points = List.of(80L, 0L, -1L, -1L);
        var variant = HongKongDefinition.HONG_KONG;
        var liable = CalculatorStandings.overtakes(variant, HongKongRules.DEFAULT, points,
            Map.of("seat_wind", "south", "method", "self_draw", "responsible_seat", "east")).getFirst();
        assertEquals(new Requirement(3, 0, null, 48, List.of(48L, 0L, 0L, 0L)), liable.selfDraw());

        var discard = CalculatorStandings.overtakes(variant, HongKongRules.DEFAULT, points,
            Map.of("seat_wind", "south", "method", "discard", "discarder", "east")).getFirst();
        assertEquals(new Requirement(4, 0, null, 96, List.of(32L, 0L, 32L, 32L)), discard.selfDraw());
        assertEquals(discard.direct(), liable.direct());
        assertEquals(discard.other(), liable.other());
    }

    @Test void zungJungStandingsApplyDiscardResponsibilityAboveTwentyFivePoints() {
        var targets = CalculatorStandings.overtakes(ZungJungDefinition.ZUNG_JUNG, HandCalculator.FixedRules.ZUNG_JUNG,
            List.of(160L, 0L, 0L, 0L),
            Map.of("seat_wind", "south", "method", "discard", "discarder", "east", "responsible_seat", "east"));
        var east = targets.getFirst();
        assertEquals(new Requirement(40, 0, null, 120, List.of(70L, 0L, 25L, 25L)), east.direct());
        assertEquals(new Requirement(50, 0, null, 150, List.of(25L, 0L, 100L, 25L)), east.other());
        assertEquals(new Requirement(45, 0, null, 135, List.of(45L, 0L, 45L, 45L)), east.selfDraw());

        var noLiability = CalculatorStandings.overtakes(ZungJungDefinition.ZUNG_JUNG, HandCalculator.FixedRules.ZUNG_JUNG,
            List.of(160L, 0L, 0L, 0L),
            Map.of("seat_wind", "south", "method", "discard", "discarder", "east", "responsible_seat", "none"));
        var split = new Requirement(45, 0, null, 135, List.of(45L, 0L, 45L, 45L));
        assertEquals(split, noLiability.getFirst().direct());
        assertEquals(split, noLiability.getFirst().other());
        assertEquals(split, noLiability.getFirst().selfDraw());

        var fixedSeat = CalculatorStandings.overtakes(ZungJungDefinition.ZUNG_JUNG, HandCalculator.FixedRules.ZUNG_JUNG,
            List.of(160L, 0L, 0L, 0L),
            Map.of("seat_wind", "south", "method", "discard", "discarder", "east", "responsible_seat", "west"));
        assertEquals(new Requirement(50, 0, null, 150, List.of(25L, 0L, 100L, 25L)), fixedSeat.getFirst().direct());
        assertEquals(split, fixedSeat.getFirst().selfDraw());

        var selfDrawn = CalculatorStandings.overtakes(ZungJungDefinition.ZUNG_JUNG, HandCalculator.FixedRules.ZUNG_JUNG,
            List.of(160L, 0L, 0L, 0L),
            Map.of("seat_wind", "south", "method", "self_draw", "discarder", "none", "responsible_seat", "none"));
        assertEquals(east.direct(), selfDrawn.getFirst().direct());
        assertEquals(east.other(), selfDrawn.getFirst().other());
        assertEquals(east.selfDraw(), selfDrawn.getFirst().selfDraw());
    }

    @Test void scoreOwnsImmutableValuesWithoutLookingUpYakuNames() {
        var awards = new ArrayList<>(List.of(new HandScore.Yaku("house:five_gates", 2, false)));
        var score = new HandScore(2, 30, 0, 2000, 0, 0, awards, 0);
        awards.clear();
        assertTrue(score.hasYaku("house:five_gates"));
        assertThrows(UnsupportedOperationException.class, () -> score.yaku().clear());
        var json = new GsonBuilder().disableJdkUnsafe().create();
        assertEquals(score, json.fromJson(json.toJson(score), HandScore.class));
        assertThrows(RuntimeException.class, () -> json.fromJson(
            "{\"han\":2,\"fu\":30,\"yakuman\":0,\"ron\":2000,\"tsumoDealer\":0,\"tsumoChild\":0,\"yaku\":[\"Richi\"],\"dora\":0}", HandScore.class));
    }

    @Test void rejectsMalformedAndDuplicateAwardEntries() {
        assertThrows(IllegalArgumentException.class, () -> new HandScore.Yaku("", 1, false));
        assertThrows(IllegalArgumentException.class, () -> new HandScore.Yaku("Richi", 0, false));
        assertThrows(IllegalArgumentException.class, () -> new HandScore.Yaku("Yakuman", 14, true));
        var yaku = new HandScore.Yaku("Richi", 1, false);
        assertThrows(IllegalArgumentException.class, () -> new HandScore(2, 30, 0, 2000, 0, 0, List.of(yaku, yaku), 0));
    }

    @Test void nativeReplayRetainsAwardValuesAndTenhouExportUsesRecordedHan() {
        var score = new HandScore(3, 30, 0, 3900, 0, 0, List.of(new HandScore.Yaku("Richi", 3, false)), 0);
        var match = replay(score);
        var restored = ReplayCodec.decode(ReplayCodec.encode(match), ReplayMatch.class);
        assertEquals(score, restored.payload(RiichiReplay.class).hands().getFirst().wins().getFirst().score());
        assertTrue(TenhouReplay.export(restored).toString().contains("立直(3飜)"));

        var custom = new HandScore(2, 30, 0, 2000, 0, 0, List.of(new HandScore.Yaku("house:five_gates", 2, false)), 0);
        var nativeMatch = ReplayCodec.decode(ReplayCodec.encode(replay(custom)), ReplayMatch.class);
        assertEquals(custom, nativeMatch.payload(RiichiReplay.class).hands().getFirst().wins().getFirst().score());
        assertThrows(IllegalArgumentException.class, () -> TenhouReplay.export(nativeMatch),
            "Tenhou export must reject unsupported awards rather than invent a built-in equivalent");

        var invalid = com.google.gson.JsonParser.parseString(ReplayCodec.encode(match)).getAsJsonObject();
        invalid.getAsJsonObject("riichi").getAsJsonArray("hands").get(0).getAsJsonObject()
            .getAsJsonArray("wins").get(0).getAsJsonObject().getAsJsonObject("score")
            .getAsJsonArray("yaku").get(0).getAsJsonObject().remove("han");
        assertThrows(IllegalArgumentException.class, () -> ReplayCodec.decode(invalid.toString(), ReplayMatch.class));
    }

    @Test void calculatorFuBreakdownFollowsTheScoredInterpretation() {
        var base = new FuItem(FuKind.BASE, 20);
        assertFu(riichi(RiichiPreset.TENHOU_4, "555z12m678s44s3m", List.of(TestHands.meld(Meld.Type.SEQUENCE, "234p")),
            "discard", "none", List.of()), 30, base, new FuItem(FuKind.YAOCHU_CLOSED_TRIPLET, 8),
            new FuItem(FuKind.EDGE_WAIT, 2));
        assertFu(riichi(RiichiPreset.TENHOU_4, "123456m456p22s78s9s", List.of(), "self_draw", "none", List.of()), 20,
            base, new FuItem(FuKind.PINFU_SELF_DRAW, 0));
        assertFu(riichi(RiichiPreset.TENHOU_4, "234m456p78s22s6s", List.of(TestHands.meld(Meld.Type.SEQUENCE, "567m")),
            "self_draw", "none", List.of()), 30, base, new FuItem(FuKind.SELF_DRAW, 2));
        assertFu(riichi(RiichiPreset.TENHOU_4, "123456m456p22s79s8s", List.of(), "discard", "riichi", List.of()), 40,
            base, new FuItem(FuKind.CLOSED_RON, 10), new FuItem(FuKind.CLOSED_WAIT, 2));
        assertFu(riichi(RiichiPreset.TENHOU_4, "1122m3344p5566s7z7z", List.of(), "discard", "none", List.of()), 25,
            new FuItem(FuKind.SEVEN_PAIRS, 25));
        assertFu(riichi(RiichiPreset.TENHOU_4, "123m123p123s1115z5z", List.of(), "self_draw", "none", List.of()), 40,
            base, new FuItem(FuKind.SELF_DRAW, 2), new FuItem(FuKind.YAOCHU_CLOSED_TRIPLET, 8),
            new FuItem(FuKind.DRAGON_PAIR, 2), new FuItem(FuKind.PAIR_WAIT, 2));
        assertFu(riichi(RiichiPreset.TENHOU_4, "222m456p678s7755z5z", List.of(), "discard", "none", List.of()), 40,
            base, new FuItem(FuKind.CLOSED_RON, 10), new FuItem(FuKind.SIMPLE_CLOSED_TRIPLET, 4),
            new FuItem(FuKind.YAOCHU_RON_TRIPLET, 4), new FuItem(FuKind.DRAGON_PAIR, 2));
        assertNull(RiichiCalculatorDetails.fu(riichi(RiichiPreset.TENHOU_4, "19m19p19s1234567z1m", List.of(),
            "discard", "none", List.of())));
    }

    @Test void riichiScoringTableMatchesStandardAndKiriageValues() {
        var c20_1 = RiichiScoringTable.cell(1, 20, false);
        assertFalse(c20_1.ronAllowed());
        assertFalse(c20_1.tsumoAllowed());

        var c20_2 = RiichiScoringTable.cell(2, 20, false);
        assertFalse(c20_2.ronAllowed());
        assertTrue(c20_2.tsumoAllowed());
        assertEquals(400, c20_2.childTsumoChild());
        assertEquals(700, c20_2.childTsumoDealer());
        assertEquals(700, c20_2.dealerTsumoEach());

        var c25_1 = RiichiScoringTable.cell(1, 25, false);
        assertFalse(c25_1.ronAllowed());
        assertFalse(c25_1.tsumoAllowed());

        var c25_2 = RiichiScoringTable.cell(2, 25, false);
        assertTrue(c25_2.ronAllowed());
        assertFalse(c25_2.tsumoAllowed());
        assertEquals(1600, c25_2.childRon());
        assertEquals(2400, c25_2.dealerRon());

        var c110_1 = RiichiScoringTable.cell(1, 110, false);
        assertTrue(c110_1.ronAllowed());
        assertFalse(c110_1.tsumoAllowed());
        assertEquals(3600, c110_1.childRon());
        assertEquals(5300, c110_1.dealerRon());

        var c30_1 = RiichiScoringTable.cell(1, 30, false);
        assertEquals(1000, c30_1.childRon());
        assertEquals(300, c30_1.childTsumoChild());
        assertEquals(500, c30_1.childTsumoDealer());
        assertEquals(1500, c30_1.dealerRon());
        assertEquals(500, c30_1.dealerTsumoEach());

        var c30_2 = RiichiScoringTable.cell(2, 30, false);
        assertEquals(2000, c30_2.childRon());
        assertEquals(500, c30_2.childTsumoChild());
        assertEquals(1000, c30_2.childTsumoDealer());
        assertEquals(2900, c30_2.dealerRon());
        assertEquals(1000, c30_2.dealerTsumoEach());

        var c30_3 = RiichiScoringTable.cell(3, 30, false);
        assertEquals(3900, c30_3.childRon());
        assertEquals(1000, c30_3.childTsumoChild());
        assertEquals(2000, c30_3.childTsumoDealer());
        assertEquals(5800, c30_3.dealerRon());
        assertEquals(2000, c30_3.dealerTsumoEach());

        var c40_3 = RiichiScoringTable.cell(3, 40, false);
        assertEquals(5200, c40_3.childRon());
        assertEquals(1300, c40_3.childTsumoChild());
        assertEquals(2600, c40_3.childTsumoDealer());
        assertEquals(7700, c40_3.dealerRon());
        assertEquals(2600, c40_3.dealerTsumoEach());

        var c70_1 = RiichiScoringTable.cell(1, 70, false);
        assertEquals(2300, c70_1.childRon());
        assertEquals(600, c70_1.childTsumoChild());
        assertEquals(1200, c70_1.childTsumoDealer());
        assertEquals(3400, c70_1.dealerRon());
        assertEquals(1200, c70_1.dealerTsumoEach());

        var c70_2 = RiichiScoringTable.cell(2, 70, false);
        assertEquals(4500, c70_2.childRon());
        assertEquals(1200, c70_2.childTsumoChild());
        assertEquals(2300, c70_2.childTsumoDealer());
        assertEquals(6800, c70_2.dealerRon());
        assertEquals(2300, c70_2.dealerTsumoEach());

        var c110_2 = RiichiScoringTable.cell(2, 110, false);
        assertTrue(c110_2.tsumoAllowed());
        assertEquals(7100, c110_2.childRon());
        assertEquals(1800, c110_2.childTsumoChild());
        assertEquals(3600, c110_2.childTsumoDealer());
        assertEquals(10600, c110_2.dealerRon());
        assertEquals(3600, c110_2.dealerTsumoEach());

        var c30_4_std = RiichiScoringTable.cell(4, 30, false);
        assertTrue(c30_4_std.kiriageCandidate());
        assertFalse(c30_4_std.mangan());
        assertEquals(7700, c30_4_std.childRon());
        assertEquals(11600, c30_4_std.dealerRon());
        assertEquals(3900, c30_4_std.dealerTsumoEach());

        var c30_4_kir = RiichiScoringTable.cell(4, 30, true);
        assertTrue(c30_4_kir.mangan());
        assertEquals(8000, c30_4_kir.childRon());
        assertEquals(2000, c30_4_kir.childTsumoChild());
        assertEquals(4000, c30_4_kir.childTsumoDealer());
        assertEquals(12000, c30_4_kir.dealerRon());
        assertEquals(4000, c30_4_kir.dealerTsumoEach());

        var c60_3_std = RiichiScoringTable.cell(3, 60, false);
        assertTrue(c60_3_std.kiriageCandidate());
        assertFalse(c60_3_std.mangan());
        assertEquals(7700, c60_3_std.childRon());
        assertEquals(11600, c60_3_std.dealerRon());

        var c60_3_kir = RiichiScoringTable.cell(3, 60, true);
        assertTrue(c60_3_kir.mangan());
        assertEquals(8000, c60_3_kir.childRon());
        assertEquals(12000, c60_3_kir.dealerRon());

        var limits = RiichiScoringTable.limits();
        assertEquals(List.of("mangan", "haneman", "baiman", "sanbaiman", "yakuman"),
            limits.stream().map(RiichiScoringTable.Limit::id).toList());
        assertEquals(new RiichiScoringTable.Limit("mangan", 2000, 8000, 2000, 4000, 12000, 4000), limits.get(0));
        assertEquals(new RiichiScoringTable.Limit("haneman", 3000, 12000, 3000, 6000, 18000, 6000), limits.get(1));
        assertEquals(new RiichiScoringTable.Limit("baiman", 4000, 16000, 4000, 8000, 24000, 8000), limits.get(2));
        assertEquals(new RiichiScoringTable.Limit("sanbaiman", 6000, 24000, 6000, 12000, 36000, 12000), limits.get(3));
        assertEquals(new RiichiScoringTable.Limit("yakuman", 8000, 32000, 8000, 16000, 48000, 16000), limits.get(4));
    }

    @Test void calculatorNextHanStopsWhereThePaymentNoLongerRises() {
        assertEquals(new NextHan(5, 30, 12000, "score.mangan"), RiichiCalculatorDetails.nextHan(
            riichi(RiichiPreset.TENHOU_4, "123406m406p22s78s9s", List.of(), "discard", "riichi", List.of())));
        assertNull(RiichiCalculatorDetails.nextHan(riichi(RiichiPreset.M_LEAGUE, "123406m406p22s78s9s", List.of(),
            "discard", "riichi", TestHands.tiles("1111s"))));
    }

    /** The last of {@code tiles} is the winning tile. */
    private static CalculatorInput riichi(RiichiPreset preset, String tiles, List<Meld> melds, String method, String riichi,
                                          List<Integer> dora) {
        var hand = TestHands.tiles(tiles);
        return new CalculatorInput(MahjongVariant.RIICHI, preset.config(), hand.subList(0, hand.size() - 1), melds,
            hand.getLast(), dora, List.of(), List.of(), List.of(),
            Map.of("method", method, "seat_wind", "east", "round_wind", "east", "riichi", riichi), List.of());
    }

    private static void assertFu(CalculatorInput input, int fu, FuItem... items) {
        var result = assertInstanceOf(CalculatorResult.Complete.class, HandCalculators.get(MahjongVariant.RIICHI).orElseThrow().evaluate(input));
        var breakdown = RiichiCalculatorDetails.fu(input);
        assertEquals(((HandScore) result.score().nativeScore()).fu(), breakdown.fu());
        assertEquals(fu, breakdown.fu());
        assertEquals(List.of(items), breakdown.items());
        assertEquals(breakdown.items().stream().mapToInt(FuItem::fu).sum(), breakdown.raw());
    }

    private static ReplayMatch replay(HandScore score) {
        var source = TenhouFormatTest.fixture(RiichiPreset.TENHOU_4, 0, 0, List.of(), "ron");
        var hand = source.payload(RiichiReplay.class).hands().getFirst();
        var deltas = List.of(-score.ron(), score.ron(), 0, 0);
        var win = new ReplayHand.Win(1, 0, 4, score, deltas, -1, 0, 0, 0, 0, 0, 0, null);
        var recorded = new ReplayHand(hand.number(), hand.round(), hand.dealer(), hand.honba(), hand.sticks(),
            hand.initialPoints(), hand.initialHands(), hand.initialDora(), hand.wall(), hand.events(), hand.decisions(),
            hand.finalSeats(), List.of(win), hand.result(), deltas, hand.dora(), hand.ura(), hand.finalScores(), hand.finalRanks(), hand.transfers(), hand.washizu());
        return new ReplayMatch(source.id(), source.tableId(), source.startedAt(), source.updatedAt(), source.participants(),
            source.variant(), false, new RiichiReplay(source.payload(RiichiReplay.class).rules(), 0, source.payload(RiichiReplay.class).redFives(), List.of(recorded)));
    }
}
