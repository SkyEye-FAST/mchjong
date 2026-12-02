package top.skyeyefast.mchjong.hongkong.engine;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.hongkong.engine.HongKongAction.Type.*;
import static top.skyeyefast.mchjong.hongkong.engine.HongKongGameTest.*;

class HongKongLiabilityTest {
    @Test void bigThreeDragonsChargesTheThirdSupplierAndTheLaterFourthSetTakesOver() {
        var threeSets = threeSets(true, false, "9p");
        var fourSets = HongKongCodec.restore(HongKongCodec.save(threeSets));
        drawAndPass(threeSets, 2, 3, 0);
        play(threeSets, 1, DRAW);
        play(threeSets, 1, WIN);
        assertTrue(hasAward(threeSets.result().win(), "big_three_dragons"));
        assertEquals(2, threeSets.result().win().responsibleSeat());
        assertEquals(List.of(0, 768, -768, 0), threeSets.result().deltas());

        drawAndPass(fourSets, 2);
        drawDiscard(fourSets, 3);
        play(fourSets, 1, PUNG);
        pass(fourSets);
        discard(fourSets, 1, "4m");
        pass(fourSets);
        var discardWin = HongKongCodec.restore(HongKongCodec.save(fourSets));
        drawDiscard(discardWin, 2);
        play(discardWin, 1, WIN);
        pass(discardWin);
        assertEquals(2, discardWin.result().win().responsibleSeat());
        assertEquals(List.of(0, 512, -512, 0), discardWin.result().deltas());

        drawAndPass(fourSets, 2, 3, 0);
        play(fourSets, 1, DRAW);
        play(fourSets, 1, WIN);
        assertEquals(3, fourSets.result().win().responsibleSeat());
        assertEquals(List.of(0, 768, 0, -768), fourSets.result().deltas());
        assertConserved(fourSets);
    }

    @Test void twelveMeldLiabilityAppliesWithoutDragonSets() {
        var game = threeSets(false, false, "9p");
        drawAndPass(game, 2);
        drawDiscard(game, 3);
        play(game, 1, PUNG);
        pass(game);
        discard(game, 1, "4m");
        pass(game);
        drawAndPass(game, 2, 3, 0);
        play(game, 1, DRAW);
        play(game, 1, WIN);
        assertFalse(hasAward(game.result().win(), "big_three_dragons"));
        assertEquals(3, game.result().win().responsibleSeat());
        int payment = game.result().deltas().get(1);
        assertEquals(List.of(0, payment, 0, -payment), game.result().deltas());
    }

    @Test void aKongSupplementSelfDrawExemptsBothLiabilities() {
        var game = threeSets(true, true, "9p");
        drawAndPass(game, 2);
        drawDiscard(game, 3);
        play(game, 1, OPEN_KONG);
        pass(game);
        play(game, 1, WIN);
        assertTrue(hasAward(game.result().win(), "kong_replacement"));
        assertEquals(-1, game.result().win().responsibleSeat());
        assertEquals(List.of(-256, 768, -256, -256), game.result().deltas());
        assertConserved(game);
    }

    @Test void passingAPongBlocksTheSamePongOnlyWhenItWouldCreateLiability() {
        var game = threeSets(true, false, "1z");
        drawDiscard(game, 2);
        assertTrue(offered(game, 1, PUNG));
        pass(game);
        drawDiscard(game, 3);
        assertFalse(offered(game, 1, PUNG));
    }

    @Test void robbingAKongOverridesAnExistingLiability() {
        var game = new Fixture().hand(0, "279m147p258s2345z5m").hand(1, "12345m11556677z")
            .hand(3, "66m2345p123s1234z").at(53, "6z").at(54, "7z").at(55, "6m")
            .at(56, "8p").at(57, "8s").at(58, "9p").at(59, "6m").game(false);
        claimFirstThree(game, "5z");
        drawDiscard(game, 2);
        assertTrue(offered(game, 1, WIN));
        play(game, 3, PUNG);
        pass(game);
        discard(game, 3, "2p");
        pass(game);
        drawAndPass(game, 0, 1, 2);
        play(game, 3, DRAW);
        play(game, 3, ADDED_KONG);
        play(game, 1, WIN);
        pass(game);
        assertEquals(3, game.result().win().responsibleSeat());
        assertTrue(hasAward(game.result().win(), "robbing_a_kong"));
        assertEquals(List.of(0, 768, 0, -768), game.result().deltas());
        assertConserved(game);
    }

    private static HongKongGame threeSets(boolean dragons, boolean kong, String previousDraw) {
        var first = dragons ? "5z" : "2z";
        var second = dragons ? "6z" : "3z";
        var third = dragons ? "7z" : "4z";
        var hand = dragons ? kong ? "1234m111556677z" : "12345m11556677z" : "12345m11223344z";
        var game = new Fixture().hand(0, "279m147p258s2345z5m").hand(1, hand)
            .at(53, second).at(54, third).at(55, previousDraw).at(56, "1z")
            .at(57, "5m").at(58, "6m").at(59, "8s").at(60, "5m").tail(0, "4m").game(false);
        claimFirstThree(game, first);
        return game;
    }

    private static void claimFirstThree(HongKongGame game, String first) {
        discard(game, 0, first);
        for (int number = 1; number <= 3; number++) {
            play(game, 1, PUNG);
            pass(game);
            discard(game, 1, number + "m");
            pass(game);
            if (number < 3) drawDiscard(game, 2);
        }
    }

    private static void drawAndPass(HongKongGame game, int... seats) {
        for (int seat : seats) {
            drawDiscard(game, seat);
            pass(game);
        }
    }
}
