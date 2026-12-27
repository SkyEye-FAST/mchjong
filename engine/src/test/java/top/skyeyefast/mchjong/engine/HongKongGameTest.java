package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.HongKongAction.Type.*;

class HongKongGameTest {
    static final HongKongOpening OPENING = new HongKongOpening(0, 4, 3, 2);
    private static final String EAST_DISCARD = "279m147p258s2345z5m";
    private static final String MIXED_WAIT = "123456s789p22z46m";
    private static final String HALF_FLUSH_WAIT = "123789m111z22z46m";

    @Test void pongAndExposedKongOutrankChow() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "46m123456p789s11z")
            .hand(2, "555m124578p146s6z").tail(0, "8s").game(false);
        assertEquals(0, OPENING.wallBreaker());
        assertEquals(HongKongWallLayout.slot(136, 0, 7, HongKongWallLayout.Layer.UPPER),
            HongKongWallLayout.drawSlot(136, OPENING, 0));
        discard(game, 0, "5m");
        int remaining = game.remaining();
        var pong = HongKongCodec.restore(HongKongCodec.save(game));
        play(pong, 1, CHOW);
        play(pong, 2, PUNG);
        pass(pong);
        assertEquals(Meld.Type.TRIPLET, pong.melds(2).get(0).type());
        assertTrue(pong.melds(1).isEmpty());
        assertEquals(remaining, pong.remaining());

        play(game, 1, CHOW);
        assertTrue(offered(game, 2, PUNG));
        play(game, 2, OPEN_KONG);
        pass(game);
        assertTrue(game.melds(1).isEmpty());
        assertEquals(Meld.Type.OPEN_QUAD, game.melds(2).get(0).type());
        assertEquals(0, game.melds(2).get(0).fromSeat());
        assertTrue(game.river(0).get(0).called());
        assertEquals(Tile.parseKind("8s"), Tile.kind(game.drawn(2)));
        assertEquals(remaining - 1, game.remaining());
        assertEquals(1, game.replacementsTaken());
        assertConserved(game);
    }

    @Test void onlyNearestWinnerScoresAndPartialResponsesSurviveRestore() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "123456789p11s46m")
            .hand(2, "123456789s22p46m").hand(3, "555m123789m123p1z").game(false);
        discard(game, 0, "5m");
        play(game, 2, WIN);
        var restored = HongKongCodec.restore(HongKongCodec.save(game));
        assertTrue(restored.view(2).responded());
        assertTrue(restored.actions(2).isEmpty());
        assertFalse(restored.act(1, game.decision(), 0));
        play(restored, 3, PUNG);
        play(restored, 1, WIN);
        assertEquals(1, restored.result().win().winner());
        assertEquals(HongKongWinContext.Opening.EAST_FIRST_DISCARD, restored.result().win().context().opening());
        assertEquals(List.of(-512, 512, 0, 0), restored.result().deltas());
        assertTrue(restored.melds(3).isEmpty());
        assertConserved(restored);
    }

    @Test void twoFaanCannotClaimButTheSameHandCanSelfDrawAtThree() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(2, MIXED_WAIT)
            .at(53, "5m").at(54, "5m").game(false);
        discard(game, 0, "9m");
        pass(game);
        drawDiscard(game, 1);
        assertFalse(offered(game, 2, WIN));
        pass(game);
        play(game, 2, DRAW);
        play(game, 2, WIN);
        assertEquals(3, game.result().win().score().faan());
        assertEquals(List.of(-16, -16, 48, -16), game.result().deltas());
        var input = CalculatorImports.fromLive(game.view(-1)).getFirst();
        var calculated = assertInstanceOf(CalculatorResult.Complete.class, HandCalculators.get(input.variant()).orElseThrow().evaluate(input));
        assertEquals(game.result().win().score(), calculated.score().nativeScore());
        assertEquals(game.result().deltas().stream().map(Integer::longValue).toList(), calculated.score().deltas());
        assertConserved(game);
    }

    @Test void aPassedWinBlocksOnlyTheSameKindUntilThePlayersNextDraw() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(3, HALF_FLUSH_WAIT)
            .at(53, "5m").at(54, "9s").at(55, "3p").at(56, "5m").game(false);
        discard(game, 0, "5m");
        assertTrue(offered(game, 3, WIN));
        pass(game);
        drawDiscard(game, 1);
        assertFalse(offered(game, 3, WIN));
        pass(game);
        drawDiscard(game, 2);
        pass(game);
        drawDiscard(game, 3);
        pass(game);
        drawDiscard(game, 0);
        play(game, 3, WIN);
        pass(game);
        var win = game.result().win();
        assertEquals(HongKongWinContext.Method.DISCARD, win.context().method());
        assertEquals(0, win.responsibleSeat());
        assertEquals(0, game.result().deltas().get(1));
        assertEquals(0, game.result().deltas().get(2));
        assertConserved(game);
    }

    @Test void pongAndChowDisallowSwapDiscardsAndKongs() {
        var pong = new Fixture().hand(0, EAST_DISCARD).hand(1, "555m123456p678s1z").game(false);
        discard(pong, 0, "5m");
        play(pong, 1, PUNG);
        pass(pong);
        assertTrue(pong.actions(1).stream().allMatch(action -> action.type() == DISCARD));
        assertFalse(pong.actions(1).stream().anyMatch(action -> Tile.kind(action.tiles().get(0)) == Tile.parseKind("5m")));

        var chow = new Fixture().hand(0, EAST_DISCARD).hand(1, "5678m123456p111s").game(false);
        discard(chow, 0, "5m");
        var actions = chow.actions(1);
        var chosen = actions.stream().filter(action -> action.type() == CHOW
            && action.tiles().stream().map(Tile::kind).toList().equals(List.of(Tile.parseKind("6m"), Tile.parseKind("7m")))).findFirst().orElseThrow();
        assertTrue(chow.act(1, chow.decision(), actions.indexOf(chosen)));
        pass(chow);
        var discards = chow.actions(1);
        assertTrue(discards.stream().allMatch(action -> action.type() == DISCARD));
        assertFalse(discards.stream().map(action -> Tile.kind(action.tiles().get(0)))
            .anyMatch(kind -> kind == Tile.parseKind("5m") || kind == Tile.parseKind("8m")));
    }

    @Test void addedKongCanBeRobbedForFullSelfDrawPaymentOrCompletedAfterPass() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "55m123456p789s11z").hand(2, MIXED_WAIT)
            .at(53, "3z").at(54, "6z").at(55, "7z").at(56, "5m").tail(0, "9s").game(false);
        discard(game, 0, "5m");
        play(game, 1, PUNG);
        pass(game);
        discard(game, 1, "9s");
        pass(game);
        for (int seat : new int[]{2, 3, 0}) {
            drawDiscard(game, seat);
            pass(game);
        }
        play(game, 1, DRAW);
        int robbed = game.drawn(1);
        play(game, 1, ADDED_KONG);
        assertEquals(HongKongGame.Claim.ADDED_KONG, game.view(-1).focus().claim());
        var resumed = HongKongCodec.restore(HongKongCodec.save(game));
        play(resumed, 2, WIN);
        pass(resumed);
        var win = resumed.result().win();
        assertEquals(HongKongWinContext.Method.ROB_ADDED_KONG, win.context().method());
        assertEquals(1, win.responsibleSeat());
        assertTrue(hasAward(win, "robbing_a_kong"));
        assertEquals(List.of(0, -48, 48, 0), resumed.result().deltas());
        assertTrue(resumed.hand(2).contains(robbed));
        assertEquals(0, resumed.replacementsTaken());
        assertConserved(resumed);

        pass(game);
        assertEquals(Meld.Type.ADDED_QUAD, game.melds(1).get(0).type());
        assertEquals(Tile.parseKind("9s"), Tile.kind(game.drawn(1)));
        assertEquals(1, game.replacementsTaken());
        assertConserved(game);
    }

    @Test void onlyThirteenOrphansCanRobAConcealedKong() {
        var game = new Fixture().hand(0, "1111m234567p567s6z")
            .hand(1, "99m19p19s1234567z").hand(2, "23m234p567s111z22z").game(false);
        play(game, 0, CONCEALED_KONG);
        assertEquals(HongKongGame.Claim.CONCEALED_KONG, game.view(-1).focus().claim());
        assertFalse(offered(game, 2, WIN));
        play(game, 1, WIN);
        assertEquals(HongKongWinContext.Method.ROB_CONCEALED_KONG, game.result().win().context().method());
        assertEquals(List.of(-768, 768, 0, 0), game.result().deltas());
        assertTrue(game.melds(0).isEmpty());
        assertConserved(game);
    }

    @Test void wallExhaustionPaysNothingAndDealerPasses() {
        var game = new HongKongGame(8, new HongKongRules(false));
        while (game.result() == null) {
            if (game.phase() == HongKongGame.Phase.DRAW) play(game, game.turn(), DRAW);
            if (game.remaining() == 0)
                assertFalse(offered(game, game.turn(), CONCEALED_KONG) || offered(game, game.turn(), ADDED_KONG));
            play(game, game.turn(), DISCARD);
            if (game.remaining() == 0 && game.result() == null)
                for (int seat = 0; seat < 4; seat++)
                    assertTrue(game.actions(seat).stream().allMatch(action -> action.type() == WIN || action.type() == PASS));
            pass(game);
        }
        assertTrue(game.result().draw());
        assertEquals(0, game.remaining());
        assertEquals(List.of(0, 0, 0, 0), game.result().deltas());
        assertConserved(game);
        assertTrue(game.nextHand());
        assertEquals(1, game.dealer());
    }

    @Test void dealFlowerReplacementsRotateInRoundsAndWorkInManualHandling() {
        var fixture = new Fixture(true).hand(0, "279m147p258s234z1f3f").hand(1, "123456789p11s4m2f")
            .tail(0, "4f").tail(1, "9s").tail(2, "2m").tail(3, "6m");
        var game = fixture.game(true);
        assertEquals(HongKongGame.Phase.SHUFFLE, game.phase());
        play(game, 0, SHUFFLE);
        var buildDecision = game.decision();
        for (int seat : new int[]{3, 1, 2, 0}) {
            assertEquals(buildDecision, game.decision());
            play(game, seat, BUILD_WALL);
        }
        play(game, 0, PICK_UP_DICE);
        assertTrue(game.view(0).handling().diceHeld());
        assertNull(game.opening());
        play(game, 0, ROLL_DICE);
        assertEquals(OPENING, game.opening());
        assertEquals(2, game.view(0).handling().diceThree());
        for (int packet = 0; packet < 16; packet++) {
            assertEquals(packet < 12 ? 4 : packet == 12 ? 2 : 1, game.view(game.turn()).handling().packetSize());
            assertTrue(game.view(game.turn()).seats().get(game.turn()).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
            play(game, game.turn(), TAKE_PACKET);
            if (packet == 12) game = HongKongCodec.restore(HongKongCodec.save(game));
        }
        for (int[] replacement : new int[][]{{0, 0}, {0, 1}, {1, 2}, {0, 3}}) {
            assertTrue(game.view(-1).dealingFlowers());
            assertEquals(replacement[0], game.turn());
            assertEquals(game.hand(game.turn()), game.view(game.turn()).seats().get(game.turn()).hand());
            assertTrue(game.view(-1).seats().get(game.turn()).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
            assertEquals(HongKongWallLayout.replacementSlot(144, OPENING, replacement[1]), game.view(0).handling().sourceSlot());
            play(game, game.turn(), DRAW);
        }
        assertEquals(HongKongGame.Phase.TURN, game.phase());
        assertEquals(List.of(FlowerTile.SPRING, FlowerTile.AUTUMN, FlowerTile.WINTER), game.flowers(0));
        assertEquals(List.of(FlowerTile.SUMMER), game.flowers(1));
        assertEquals(4, game.replacementsTaken());
        assertConserved(game);

        var automatic = fixture.game(false);
        finishDeal(automatic);
        for (int seat = 0; seat < 4; seat++) assertEquals(automatic.hand(seat), game.hand(seat));
    }

    @Test void dealtSevenMustWaitForFirstDrawAndCanBeForfeited() {
        var game = new Fixture(true).hand(0, EAST_DISCARD).hand(1, "123456p1234567f")
            .tail(7, "8f").game(false);
        while (game.dealingFlowers()) {
            assertFalse(offered(game, 1, FLOWER_WIN));
            play(game, game.turn(), DRAW);
        }
        assertEquals(7, game.flowers(1).size());
        assertFalse(offered(game, 1, FLOWER_WIN));
        discard(game, 0, "5m");
        pass(game);
        var deferred = HongKongCodec.restore(HongKongCodec.save(game));
        play(deferred, 1, FLOWER_WIN);
        assertEquals(List.of(-16, 48, -16, -16), deferred.result().deltas());
        assertEquals(List.of("small_flower_win"), deferred.result().win().score().awards().stream().map(HongKongHandScore.Award::id).toList());
        assertConserved(deferred);

        play(game, 1, DRAW);
        assertEquals(HongKongGame.Phase.TURN, game.phase());
        assertFalse(offered(game, 1, FLOWER_WIN));
    }

    @Test void playFlowersOfferSevenAndEightBeforeTheReplacement() {
        var game = new Fixture(true).hand(0, "12345678m123456f").at(56, "7f").tail(6, "8f").game(false);
        finishDeal(game);
        play(game, 0, DISCARD);
        pass(game);
        for (int seat : new int[]{1, 2, 3}) {
            drawDiscard(game, seat);
            pass(game);
        }
        play(game, 0, DRAW);
        assertEquals(7, game.flowers(0).size());
        assertEquals(6, game.replacementsTaken());
        var small = HongKongCodec.restore(HongKongCodec.save(game));
        play(small, 0, FLOWER_WIN);
        assertTrue(hasAward(small.result().win(), "small_flower_win"));
        assertEquals(3, small.result().win().score().faan());
        assertConserved(small);

        play(game, 0, DRAW);
        assertEquals(8, game.flowers(0).size());
        assertEquals(7, game.replacementsTaken());
        play(game, 0, FLOWER_WIN);
        assertTrue(hasAward(game.result().win(), "big_flower_win"));
        assertEquals(List.of(768, -256, -256, -256), game.result().deltas());
        assertConserved(game);
    }

    @Test void strictDecodingRejectsMalformedDocumentsAndImpossibleMoves() {
        var game = new Fixture().hand(0, EAST_DISCARD).game(false);
        discard(game, 0, "5m");
        String valid = HongKongCodec.save(game);
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(valid.replaceFirst("\"manual\":false", "\"manual\":false,\"manual\":false")));
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(valid.replaceFirst("\"manual\":false,", "")));
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(valid.replaceFirst("\"manual\":false", "\"manual\":\"false\"")));
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(valid + "{}"));
        var corrupt = JsonParser.parseString(valid).getAsJsonObject();
        var firstMove = corrupt.getAsJsonArray("moves").get(0).getAsJsonObject();
        firstMove.addProperty("seat", 1);
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(corrupt.toString()));
        firstMove.addProperty("seat", 0);
        var wall = corrupt.getAsJsonObject("deal").getAsJsonArray("wall");
        wall.set(0, wall.get(1));
        assertThrows(IllegalArgumentException.class, () -> HongKongCodec.restore(corrupt.toString()));
    }

    private static void finishDeal(HongKongGame game) {
        while (game.view(-1).dealingFlowers()) play(game, game.turn(), DRAW);
    }

    static void assertConserved(HongKongGame game) {
        var outsideWall = new HashSet<Integer>();
        for (int seat = 0; seat < 4; seat++) {
            var tiles = new ArrayList<>(game.hand(seat));
            game.melds(seat).forEach(meld -> tiles.addAll(meld.tiles()));
            game.flowers(seat).forEach(flower -> tiles.add(flower.id()));
            game.river(seat).stream().filter(discard -> !discard.called()).forEach(discard -> tiles.add(discard.tile()));
            for (int tile : tiles) assertTrue(outsideWall.add(tile));
        }
        assertEquals(game.rules().requiredTiles().size(), outsideWall.size() + game.remaining());
        assertEquals(game.remaining(), game.view(-1).wall().stream().filter(tile -> tile == Tile.HIDDEN).count());
    }

    static boolean hasAward(HongKongSettlement.Win win, String id) {
        return win.score().awards().stream().anyMatch(award -> award.id().equals(id));
    }

    static boolean offered(HongKongGame game, int seat, HongKongAction.Type type) {
        return game.actions(seat).stream().anyMatch(action -> action.type() == type);
    }

    static void discard(HongKongGame game, int seat, String notation) {
        int kind = Tile.parseKind(notation);
        var actions = game.actions(seat);
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == DISCARD && Tile.kind(action.tiles().get(0)) == kind) {
                assertTrue(game.act(seat, game.decision(), index));
                return;
            }
        }
        fail("Missing discard " + notation);
    }

    static void drawDiscard(HongKongGame game, int seat) {
        play(game, seat, DRAW);
        assertTrue(game.act(seat, game.decision(), game.actions(seat).indexOf(new HongKongAction(DISCARD, game.drawn(seat)))));
    }

    static void play(HongKongGame game, int seat, HongKongAction.Type type) {
        var actions = game.actions(seat);
        for (int index = 0; index < actions.size(); index++) if (actions.get(index).type() == type) {
            assertTrue(game.act(seat, game.decision(), index));
            return;
        }
        fail("Missing " + type + " for seat " + seat + " in " + game.phase() + " with " + actions);
    }

    static void pass(HongKongGame game) {
        for (int seat = 0; seat < 4 && game.phase() == HongKongGame.Phase.REACTION; seat++)
            if (!game.actions(seat).isEmpty()) play(game, seat, PASS);
    }

    static final class Fixture {
        final HongKongRules rules;
        final List<Integer> stock;
        final List<Integer> slots;

        Fixture() { this(false); }
        Fixture(boolean flowers) {
            rules = new HongKongRules(flowers);
            stock = new ArrayList<>(rules.requiredTiles());
            slots = new ArrayList<>(Collections.nCopies(stock.size(), Tile.ABSENT));
        }

        Fixture hand(int seat, String notation) {
            var takes = HongKongWallLayout.initialDeal(slots.size(), OPENING).stream().filter(take -> take.seat() == seat).toList();
            var tiles = new ArrayList<String>();
            int start = 0;
            for (int index = 0; index < notation.length(); index++) if (Character.isLetter(notation.charAt(index))) {
                for (int digit = start; digit < index; digit++) tiles.add("" + notation.charAt(digit) + notation.charAt(index));
                start = index + 1;
            }
            assertEquals(takes.size(), tiles.size());
            for (int index = 0; index < tiles.size(); index++) place(takes.get(index).slot(), tiles.get(index));
            return this;
        }

        Fixture at(int offset, String tile) { return place(HongKongWallLayout.drawSlot(slots.size(), OPENING, offset), tile); }
        Fixture tail(int offset, String tile) { return place(HongKongWallLayout.replacementSlot(slots.size(), OPENING, offset), tile); }

        private Fixture place(int slot, String notation) {
            assertEquals(Tile.ABSENT, slots.get(slot));
            int tile;
            if (notation.charAt(1) == 'f') tile = 135 + Character.getNumericValue(notation.charAt(0));
            else {
                int kind = Tile.parseKind(notation);
                tile = stock.stream().filter(copy -> !Tile.isFlower(copy) && Tile.kind(copy) == kind).findFirst().orElseThrow();
            }
            assertTrue(stock.remove(Integer.valueOf(tile)));
            slots.set(slot, tile);
            return this;
        }

        HongKongGame game(boolean manual) {
            var physical = new ArrayList<>(slots);
            var extras = new ArrayList<>(stock);
            int offset = 100;
            for (int tile : stock) if (Tile.isFlower(tile)) {
                int slot;
                do { slot = HongKongWallLayout.drawSlot(slots.size(), OPENING, offset++); }
                while (physical.get(slot) != Tile.ABSENT);
                physical.set(slot, tile);
                extras.remove(Integer.valueOf(tile));
            }
            Collections.shuffle(extras, new Random(17));
            var remaining = extras.iterator();
            return new HongKongGame(12, rules, physical.stream().map(tile -> tile == Tile.ABSENT ? remaining.next() : tile).toList(), OPENING, manual);
        }
    }
}
