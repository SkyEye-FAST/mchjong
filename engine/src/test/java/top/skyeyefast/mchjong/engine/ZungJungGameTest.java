package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.ZungJungAction.Type.*;

class ZungJungGameTest {
    private static final ZungJungOpening OPENING = new ZungJungOpening(0, 4, 3);
    private static final String EAST_DISCARD = "279m147p258s2345z5m";

    @Test void pungAndKongOutrankChowAndSupplementComesFromTheDeadWall() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "46m123456p789s11z")
            .hand(2, "555m124578p146s6z").tail(0, "8s").game(false);
        assertEquals(2, OPENING.wallBreaker());
        assertEquals(ZungJungWallLayout.slot(2, 9, ZungJungWallLayout.Layer.UPPER), ZungJungWallLayout.drawSlot(OPENING, 0));
        discard(game, 0, "5m");
        int remaining = game.remaining();
        play(game, 1, CHOW);
        assertTrue(game.actions(2).stream().anyMatch(action -> action.type() == PUNG));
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

    @Test void addedKongCanBeRobbedOrCompletedAfterPass() {
        var game = addedKongPosition();
        int tile = game.drawn(1);
        int remaining = game.remaining();
        var river = game.river(1);
        play(game, 1, ADDED_KONG);
        assertTrue(game.view(-1).focus().addedKong());
        assertEquals(List.of(WIN, PASS), game.actions(2).stream().map(ZungJungAction::type).toList());
        assertEquals(Meld.Type.TRIPLET, game.melds(1).get(0).type());

        var resumed = ZungJungCodec.restore(ZungJungCodec.save(game));
        play(resumed, 2, WIN);
        pass(resumed);
        assertEquals(remaining, resumed.remaining());
        assertEquals(0, resumed.replacementsTaken());
        assertEquals(2, resumed.result().win().winner());
        assertEquals(1, resumed.result().win().fromSeat());
        assertEquals(1, resumed.result().win().responsibleSeat());
        assertEquals(ZungJungWinContext.Method.ROBBING_KONG, resumed.result().win().context().method());
        assertTrue(hasAward(resumed.result().win().score(), "robbing_a_kong"));
        var input = CalculatorImports.fromLive(resumed.view(-1)).getFirst();
        var calculated = assertInstanceOf(CalculatorResult.Complete.class, HandCalculators.get(input.variant()).orElseThrow().evaluate(input));
        assertEquals(resumed.result().win().score(), calculated.score().nativeScore());
        assertEquals(resumed.result().deltas().stream().map(Integer::longValue).toList(), calculated.score().deltas());
        assertEquals(Meld.Type.TRIPLET, resumed.melds(1).get(0).type());
        assertEquals(river, resumed.river(1));
        assertTrue(resumed.hand(2).contains(tile));
        assertConserved(resumed);

        pass(game);
        assertEquals(Meld.Type.ADDED_QUAD, game.melds(1).get(0).type());
        assertEquals(0, game.melds(1).get(0).fromSeat());
        assertEquals(remaining - 1, game.remaining());
        assertEquals(Tile.parseKind("9s"), Tile.kind(game.drawn(1)));
        assertConserved(game);
    }

    @Test void robbedKongKeepsItsOwnerAsSupplierWhenAnEarlierDiscardSetsResponsibility() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(2, "123456789p11s46m")
            .hand(3, "55m268m666s123p12z").at(53, "6s").tail(0, "5m").game(false);
        discard(game, 0, "5m");
        play(game, 3, PUNG);
        pass(game);
        discard(game, 3, "1z");
        pass(game);
        play(game, 0, DRAW);
        discardDrawn(game);
        play(game, 3, OPEN_KONG);
        pass(game);
        play(game, 3, ADDED_KONG);
        play(game, 2, WIN);
        pass(game);

        var win = game.result().win();
        assertEquals(ZungJungWinContext.Method.ROBBING_KONG, win.context().method());
        assertEquals(3, win.fromSeat());
        assertEquals(0, win.responsibleSeat());
        assertEquals(List.of(-130, -25, 180, -25), game.result().deltas());
    }

    @Test void savedPartialResponsesKeepInterceptionAndInvalidateOldTokens() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "123456789p11s46m")
            .hand(2, "123456789s22p46m").hand(3, "555m123789m123p1z").game(false);
        discard(game, 0, "5m");
        play(game, 2, WIN);
        var saved = ZungJungCodec.save(game);
        var restored = ZungJungCodec.restore(saved);
        assertEquals(game.hand(1), restored.hand(1));
        assertTrue(restored.view(2).responded());
        assertTrue(restored.actions(2).isEmpty());
        assertFalse(restored.act(1, game.decision(), 0));
        assertFalse(restored.act(1, restored.decision(), 100));
        play(restored, 1, WIN);
        play(restored, 3, PUNG);
        assertEquals(1, restored.result().win().winner());
        assertEquals(ZungJungWinContext.Opening.EAST_FIRST_DISCARD, restored.result().win().context().opening());
        assertTrue(hasAward(restored.result().win().score(), "blessing_of_earth"));
        assertTrue(restored.melds(3).isEmpty());
        assertConserved(restored);
    }

    @Test void firstMatchingDiscardInTheRoundPaysTheBalance() {
        var result = sameRoundWin("3z", "5m");
        assertEquals(3, result.win().fromSeat());
        assertEquals(2, result.win().responsibleSeat());
        assertEquals(List.of(-25, 150, -100, -25), result.deltas());
    }

    @Test void winnersOwnMatchingDiscardMakesAllOpponentsPayEqually() {
        var result = sameRoundWin("5m", "5m");
        assertEquals(3, result.win().fromSeat());
        assertEquals(-1, result.win().responsibleSeat());
        assertEquals(List.of(-50, 150, -50, -50), result.deltas());
    }

    @Test void discardBeforeTheWinnersLastDiscardDoesNotTransferResponsibility() {
        var result = sameRoundWin("3z", "6z");
        assertEquals(3, result.win().fromSeat());
        assertEquals(3, result.win().responsibleSeat());
        assertEquals(List.of(-25, 150, -25, -100), result.deltas());
    }

    private static ZungJungSettlement sameRoundWin(String winnerDiscard, String nextDiscard) {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "123456789p11s46m")
            .at(53, winnerDiscard).at(54, nextDiscard).at(55, "5m").game(false);
        discard(game, 0, "5m");
        pass(game);
        for (int seat = 1; seat <= 3; seat++) {
            play(game, seat, DRAW);
            discardDrawn(game);
            if (seat == 3) play(game, 1, WIN);
            pass(game);
        }
        var result = game.result();
        assertEquals(result, ZungJungCodec.restore(ZungJungCodec.save(game)).result());
        assertEquals(result, ZungJungCodec.decodeView(ZungJungCodec.encodeView(game.view(1))).result());
        return result;
    }

    @Test void exhaustiveDrawPaysNothingAndLeavesExactlyFourteenTiles() {
        var game = new ZungJungGame(8);
        while (game.result() == null) {
            if (game.phase() == ZungJungGame.Phase.DRAW) play(game, game.turn(), DRAW);
            if (game.remaining() == 0) {
                assertFalse(game.actions(game.turn()).stream().anyMatch(action -> action.type() == ADDED_KONG || action.type() == CONCEALED_KONG));
            }
            play(game, game.turn(), DISCARD);
            if (game.remaining() == 0 && game.result() == null)
                for (int seat = 0; seat < 4; seat++)
                    assertTrue(game.actions(seat).stream().allMatch(action -> action.type() == WIN || action.type() == PASS));
            pass(game);
        }
        assertTrue(game.result().draw());
        assertEquals(List.of(0, 0, 0, 0), game.result().deltas());
        assertEquals(14, game.view(-1).wall().stream().filter(tile -> tile == Tile.HIDDEN).count());
        assertConserved(game);
        assertTrue(game.nextHand());
        assertEquals(1, game.dealer());
    }

    @Test void finalLiveTileCanScoreOnDrawOrDiscard() {
        var fixture = new Fixture().hand(0, EAST_DISCARD).hand(1, "123456789p11s46m")
            .hand(2, "123456789s22p46m").at(121, "5m");
        var game = fixture.game(false);
        while (game.remaining() > 0) {
            discardDrawn(game);
            pass(game);
            play(game, game.turn(), DRAW);
        }
        assertEquals(1, game.turn());
        var onDiscard = ZungJungCodec.restore(ZungJungCodec.save(game));
        play(game, 1, WIN);
        assertTrue(game.result().win().context().finalDraw());
        assertTrue(hasAward(game.result().win().score(), "final_draw"));
        assertConserved(game);

        discardDrawn(onDiscard);
        play(onDiscard, 2, WIN);
        pass(onDiscard);
        assertTrue(onDiscard.result().win().context().finalDiscard());
        assertTrue(hasAward(onDiscard.result().win().score(), "final_discard"));
        assertConserved(onDiscard);
    }

    @Test void manualHandlingRestoresDuringPacketsAndReplaysTheCompleteHand() {
        var fixture = new Fixture().hand(0, "1111m123456p78s22z").tail(0, "9s");
        var game = fixture.game(true);
        assertNull(game.opening());
        assertEquals(ZungJungGame.Phase.SHUFFLE, game.phase());
        play(game, 0, SHUFFLE);
        long buildDecision = game.decision();
        for (int seat : new int[]{3, 1, 2, 0}) {
            assertEquals(buildDecision, game.decision());
            play(game, seat, BUILD_WALL);
        }
        play(game, 0, PICK_UP_DICE);
        assertTrue(game.view(0).handling().diceHeld());
        assertNull(game.opening());
        play(game, 0, ROLL_DICE);
        assertEquals(OPENING, game.opening());
        for (int packet = 0; packet < 16; packet++) {
            assertEquals(packet < 12 ? 4 : packet == 12 ? 2 : 1, game.view(game.turn()).handling().packetSize());
            assertTrue(game.view(game.turn()).seats().get(game.turn()).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
            play(game, game.turn(), TAKE_PACKET);
            if (packet == 12) game = ZungJungCodec.restore(ZungJungCodec.save(game));
        }
        var automatic = fixture.game(false);
        assertEquals(automatic.drawn(0), game.drawn(0));
        for (int seat = 0; seat < 4; seat++) assertEquals(automatic.hand(seat), game.hand(seat));
        assertEquals(69, game.remaining());
        play(game, 0, CONCEALED_KONG);
        assertEquals(ZungJungGame.Phase.DRAW, game.phase());
        assertEquals(Meld.Type.CONCEALED_QUAD, game.view(-1).seats().get(0).melds().get(0).type());
        assertEquals(ZungJungWallLayout.replacementSlot(OPENING, 0), game.view(0).handling().sourceSlot());
        play(game, 0, DRAW);
        play(game, 0, WIN);
        var win = game.result().win();
        assertTrue(win.context().eastDeclaredConcealedKong());
        assertTrue(win.context().kongReplacement());
        assertTrue(hasAward(win.score(), "win_on_kong"));
        assertFalse(hasAward(win.score(), "blessing_of_heaven"));
        assertConserved(game);

        var participants = List.of(new ReplayMatch.Participant(new UUID(1, 1), "East", false),
            new ReplayMatch.Participant(new UUID(1, 2), "South", true), new ReplayMatch.Participant(new UUID(1, 3), "West", true),
            new ReplayMatch.Participant(new UUID(1, 4), "North", true));
        var replay = new ReplayMatch(new UUID(2, 1), new UUID(2, 2), 1, 1, participants,
            ZungJungDefinition.ZUNG_JUNG, false, new ZungJungReplay(List.of(game.recordHand())));
        var restored = ReplayCodec.decode(ReplayCodec.encode(replay), ReplayMatch.class);
        assertEquals(replay, restored);
        ReplayCodec.validate(restored);
        var timeline = ZungJungReplayPlayback.timeline(restored, 0);
        assertEquals(ZungJungGame.Phase.SHUFFLE, timeline.get(0).view().phase());
        assertEquals(ROLL_DICE, timeline.get(7).move().action().type());
        assertEquals(game.result(), timeline.get(timeline.size() - 1).view().result());
        assertEquals(game.hand(0), timeline.get(timeline.size() - 1).view().seats().get(0).hand());
    }

    @Test void strictDecodingRejectsWrongTypesDuplicateFieldsAndUnissuedMoves() {
        var game = new Fixture().hand(0, EAST_DISCARD).game(false);
        assertTrue(game.actions(0).stream().noneMatch(action -> action.type() == WIN));
        discard(game, 0, "5m");
        String valid = ZungJungCodec.save(game);
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(valid.replaceFirst("\"manual\":false", "\"manual\":false,\"manual\":false")));
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(valid.replaceFirst("\"manual\":false,", "")));
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(valid.replaceFirst("\"manual\":false", "\"manual\":\"false\"")));
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(valid + "{}"));

        var corrupt = JsonParser.parseString(valid).getAsJsonObject();
        corrupt.getAsJsonArray("moves").get(0).getAsJsonObject().addProperty("seat", 1);
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(corrupt.toString()));
        var wall = corrupt.getAsJsonObject("deal").getAsJsonArray("wall");
        wall.set(0, wall.get(1));
        assertThrows(IllegalArgumentException.class, () -> ZungJungCodec.restore(corrupt.toString()));
    }

    private static ZungJungGame addedKongPosition() {
        var game = new Fixture().hand(0, EAST_DISCARD).hand(1, "55m123456p789s11z").hand(2, "123456s789p22z46m")
            .at(53, "3z").at(54, "6z").at(55, "7z").at(56, "5m").tail(0, "9s").game(false);
        discard(game, 0, "5m");
        play(game, 1, PUNG);
        pass(game);
        discard(game, 1, "9s");
        pass(game);
        for (int seat : new int[]{2, 3, 0}) {
            play(game, seat, DRAW);
            discardDrawn(game);
            pass(game);
        }
        play(game, 1, DRAW);
        return game;
    }

    private static void assertConserved(ZungJungGame game) {
        int outsideWall = 0;
        var owned = new java.util.HashSet<Integer>();
        for (int seat = 0; seat < 4; seat++) {
            var tiles = new ArrayList<>(game.hand(seat));
            game.melds(seat).forEach(meld -> tiles.addAll(meld.tiles()));
            game.river(seat).stream().filter(discard -> !discard.called()).forEach(discard -> tiles.add(discard.tile()));
            for (int tile : tiles) assertTrue(owned.add(tile));
            outsideWall += tiles.size();
        }
        assertEquals(136, outsideWall + game.view(-1).wall().stream().filter(tile -> tile == Tile.HIDDEN).count());
    }

    private static boolean hasAward(ZungJungHandScore score, String id) {
        return score.awards().stream().anyMatch(award -> award.id().equals(id));
    }

    private static void discard(ZungJungGame game, int seat, String kind) {
        for (var action : game.actions(seat)) {
            if (action.type() == DISCARD && Tile.kind(action.tiles().get(0)) == Tile.parseKind(kind)) {
                assertTrue(game.act(seat, game.decision(), game.actions(seat).indexOf(action)));
                return;
            }
        }
        fail("Missing discard " + kind);
    }

    private static void discardDrawn(ZungJungGame game) {
        int seat = game.turn();
        var discard = new ZungJungAction(DISCARD, game.drawn(seat));
        assertTrue(game.act(seat, game.decision(), game.actions(seat).indexOf(discard)));
    }

    private static void play(ZungJungGame game, int seat, ZungJungAction.Type type) {
        var actions = game.actions(seat);
        for (int index = 0; index < actions.size(); index++) if (actions.get(index).type() == type) {
            assertTrue(game.act(seat, game.decision(), index));
            return;
        }
        fail("Missing " + type + " for seat " + seat + " in " + game.phase());
    }

    private static void pass(ZungJungGame game) {
        for (int seat = 0; seat < 4 && game.phase() == ZungJungGame.Phase.REACTION; seat++)
            if (!game.actions(seat).isEmpty()) play(game, seat, PASS);
    }

    static List<Integer> kinds(String notation) {
        var kinds = new ArrayList<Integer>();
        int start = 0;
        for (int index = 0; index < notation.length(); index++) if (Character.isLetter(notation.charAt(index))) {
            for (int digit = start; digit < index; digit++)
                kinds.add(Tile.parseKind("" + notation.charAt(digit) + notation.charAt(index)));
            start = index + 1;
        }
        return kinds;
    }

    private static final class Fixture {
        final List<Integer> stock = new ArrayList<>(ZungJungWall.STOCK);
        final List<Integer> slots = new ArrayList<>(Collections.nCopies(ZungJungWallLayout.SLOTS, Tile.ABSENT));

        Fixture hand(int seat, String notation) {
            var takes = ZungJungWallLayout.initialDeal(OPENING).stream().filter(take -> take.seat() == seat).toList();
            var kinds = kinds(notation);
            assertEquals(takes.size(), kinds.size());
            for (int index = 0; index < kinds.size(); index++) place(takes.get(index).slot(), kinds.get(index));
            return this;
        }

        Fixture at(int offset, String tile) { return place(ZungJungWallLayout.drawSlot(OPENING, offset), Tile.parseKind(tile)); }
        Fixture tail(int offset, String tile) { return place(ZungJungWallLayout.replacementSlot(OPENING, offset), Tile.parseKind(tile)); }

        private Fixture place(int slot, int kind) {
            assertEquals(Tile.ABSENT, slots.get(slot));
            int tile = stock.stream().filter(copy -> Tile.kind(copy) == kind).findFirst().orElseThrow();
            stock.remove(Integer.valueOf(tile));
            slots.set(slot, tile);
            return this;
        }

        ZungJungGame game(boolean manual) {
            var extras = stock.iterator();
            var physical = slots.stream().map(tile -> tile == Tile.ABSENT ? extras.next() : tile).toList();
            return new ZungJungGame(12, physical, OPENING, manual);
        }
    }
}
