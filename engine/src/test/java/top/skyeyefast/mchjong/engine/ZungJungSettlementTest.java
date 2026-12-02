package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.ZungJungWinContext.Method.*;

class ZungJungSettlementTest {
    @Test void selfDrawAndSmallDiscardSplitEqually() {
        var selfDraw = score("113355m7799p11s22z", SELF_DRAW);
        assertEquals(30, selfDraw.score().points());
        assertEquals(List.of(-30, 90, -30, -30), new ZungJungSettlement(selfDraw).deltas());

        var discard = score("234234m22456p678s", DISCARD);
        assertEquals(25, discard.score().points());
        assertEquals(List.of(-25, 75, -25, -25), new ZungJungSettlement(discard).deltas());
    }

    @Test void largeDiscardAssignsTheBalanceToTheResponsibleSeat() {
        var discard = score("113355m7799p11s22z", DISCARD);
        assertEquals(30, discard.score().points());
        assertEquals(List.of(-40, 90, -25, -25), new ZungJungSettlement(discard).deltas());
    }

    @Test void listedLimitPaysItsFullValue() {
        var limit = score("11123456789995m", DISCARD);
        assertEquals(List.of(new ZungJungHandScore.Award("nine_gates", 480)), limit.score().awards());
        assertEquals(480, limit.score().points());
        assertEquals(List.of(-1390, 1440, -25, -25), new ZungJungSettlement(limit).deltas());
    }

    @Test void compoundLimitPaysOnly320PointsPerOpponent() {
        var limit = score("22233344455566m", SELF_DRAW);
        assertTrue(limit.score().rawPoints() > 320);
        assertTrue(limit.score().awards().stream().allMatch(award -> award.points() < 320));
        assertEquals(320, limit.score().points());
        assertEquals(List.of(-320, 960, -320, -320), new ZungJungSettlement(limit).deltas());
    }

    @Test void chickenHandScoresOneWithoutAnAward() {
        var meld = new Meld(Meld.Type.SEQUENCE, tiles("123m"), 0, Tile.id(0, 0, false));
        var concealed = tiles("789p456999s11z");
        int winningTile = concealed.get(concealed.size() - 1);
        var context = new ZungJungWinContext(DISCARD, Tile.SOUTH, false, false, false, ZungJungWinContext.Opening.NONE, false);
        var score = ZungJungHandAnalyzer.score(concealed, List.of(meld), winningTile, context);
        assertNotNull(score);
        assertEquals(1, score.points());
        assertTrue(score.awards().isEmpty());
        assertEquals(List.of(-1, 3, -1, -1), new ZungJungSettlement(new ZungJungSettlement.Win(1, 0, 0, winningTile, context, score)).deltas());
    }

    private static ZungJungSettlement.Win score(String notation, ZungJungWinContext.Method method) {
        var hand = tiles(notation);
        int winningTile = hand.get(hand.size() - 1);
        var context = new ZungJungWinContext(method, Tile.SOUTH, false, false, false, ZungJungWinContext.Opening.NONE, false);
        var score = ZungJungHandAnalyzer.score(hand, List.of(), winningTile, context);
        int supplier = method == SELF_DRAW ? -1 : 0;
        return new ZungJungSettlement.Win(1, supplier, supplier, winningTile, context, score);
    }

    private static List<Integer> tiles(String notation) {
        var tiles = new ArrayList<Integer>();
        var count = new int[34];
        for (int kind : ZungJungGameTest.kinds(notation)) tiles.add(Tile.id(kind, count[kind]++, false));
        return tiles;
    }
}
