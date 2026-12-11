package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TenpaiHintsTest {
    private static final UUID OWNER = new UUID(1, 1);

    @Test void countsDeduplicateCalledTilesAndIgnoreOtherHandsEvenWhenRevealed() {
        var game = fixture("123456m456p22s78s", RiichiPreset.MAHJONG_SOUL_4.config(), PlayerHandVisibility.ALL);
        var hints = new TenpaiHints();
        int six = Tile.id(23, 0, false);
        game.players[1].river.add(new RiichiDiscard(six, false, false, true));
        game.players[2].melds.add(TestHands.meld(Meld.Type.TRIPLET, "666s"));
        game.players[1].hand.add(Tile.id(23, 3, false));
        var view = game.view(OWNER);
        var waits = hints.waits(view);
        assertEquals(List.of(new TenpaiHints.Wait(23, 1), new TenpaiHints.Wait(26, 4)), waits);
        assertSame(waits, hints.waits(view), "Rendering the same snapshot reuses the complete result");
        game.players[1].river.add(new RiichiDiscard(Tile.id(23, 3, false), false, false, false));
        assertEquals(0, hints.waits(game.view(OWNER)).getFirst().remaining());
        int drawn = Tile.id(Tile.WHITE, 0, false);
        game.players[0].hand.add(drawn);
        game.options.set(0, List.of(new RiichiAction(RiichiAction.Type.DISCARD, drawn)));
        assertTrue(hints.waits(game.view(OWNER)).isEmpty(), "A drawn hand must not offer hypothetical discards");
        assertTrue(hints.waits(game.view(null)).isEmpty());
        game.phase = RiichiGame.Phase.HAND_END;
        assertTrue(hints.waits(game.view(OWNER)).isEmpty());
    }

    @Test void specialAndOpenHandsUseStructuralWaitsWithoutImpossibleFifthCopies() {
        var hints = new TenpaiHints();
        var game = fixture("19m19p19s1234567z",
            RiichiPreset.MAHJONG_SOUL_3.config().with(RiichiRuleOption.MIN_HAN, 4), PlayerHandVisibility.SELF);
        assertEquals(13, hints.waits(game.view(OWNER)).size());
        game.players[0].hand.clear();
        game.players[0].hand.addAll(TestHands.tiles("1122p3344s55667z"));
        assertEquals(List.of(new TenpaiHints.Wait(Tile.RED, 3)), hints.waits(game.view(OWNER)));
        game.players[0].hand.clear();
        game.players[0].hand.addAll(TestHands.tiles("123456p1113s"));
        game.players[0].melds.add(TestHands.meld(Meld.Type.CONCEALED_QUAD, "2222s"));
        assertEquals(List.of(new TenpaiHints.Wait(20, 3)), hints.waits(game.view(OWNER)));
    }

    @Test void sichuanEnforcesVoidSuitWinStatusAndDiscardCounts() {
        var hints = new TenpaiHints();
        var base = new SichuanGame(12).view(0);
        var hand = TestHands.tiles("123456m1114577p");
        var river = List.of(new SichuanPlayerState.Discard(Tile.id(11, 0, false), false));

        var voiding = sichuanView(base, SichuanGame.Phase.VOIDING, hand, -1, false, List.of());
        assertTrue(hints.waits(voiding).isEmpty());

        var holdingVoid = sichuanView(base, SichuanGame.Phase.TURN, hand, 0, false, river);
        assertTrue(hints.waits(holdingVoid).isEmpty());

        var ready = sichuanView(base, SichuanGame.Phase.TURN, hand, 2, false, river);
        assertEquals(List.of(new TenpaiHints.Wait(11, 3), new TenpaiHints.Wait(14, 4)), hints.waits(ready));

        var won = sichuanView(base, SichuanGame.Phase.TURN, hand, 2, true, river);
        assertTrue(hints.waits(won).isEmpty());

        var maskedKong = new Meld(Meld.Type.CONCEALED_QUAD,
            List.of(Tile.HIDDEN, Tile.id(14, 1, false), Tile.id(14, 2, false), Tile.HIDDEN), 1, Tile.ABSENT);
        var seats = new ArrayList<>(ready.seats());
        var other = seats.get(1);
        seats.set(1, new SichuanView.Seat(other.hand(), List.of(maskedKong), other.river(), other.voidSuit(),
            other.won(), other.drawn(), other.firstDiscard()));
        var withKong = new SichuanView(ready.revision(), ready.decision(), ready.rules(), ready.phase(), ready.handNumber(),
            ready.dealer(), ready.scores(), 0, ready.turn(), ready.wall(), seats, ready.focus(), ready.supplier(),
            ready.robbingKong(), false, List.of(), List.of(), List.of(), null, ready.handling());
        assertEquals(List.of(new TenpaiHints.Wait(11, 3), new TenpaiHints.Wait(14, 0)), hints.waits(withKong));
        assertEquals(4, CalculatorImports.fromHand(withKong).seen().stream().filter(t -> Tile.kind(t) == 14).count());
    }

    private static SichuanView sichuanView(SichuanView base, SichuanGame.Phase phase, List<Integer> hand,
                                           int voidSuit, boolean won, List<SichuanPlayerState.Discard> river) {
        var seats = new ArrayList<>(base.seats());
        seats.set(0, new SichuanView.Seat(hand, List.of(), List.of(), voidSuit, won, Tile.ABSENT, Tile.ABSENT));
        var other = seats.get(1);
        seats.set(1, new SichuanView.Seat(other.hand(), other.melds(), river,
            phase == SichuanGame.Phase.VOIDING ? -1 : 1, false, Tile.ABSENT, Tile.ABSENT));
        return new SichuanView(base.revision(), base.decision(), base.rules(), phase, base.handNumber(),
            base.dealer(), base.scores(), 0, base.turn(), base.wall(), seats, base.focus(), base.supplier(),
            base.robbingKong(), false, List.of(), List.of(), List.of(), null, base.handling());
    }

    private static RiichiGame fixture(String hand, RiichiRules rules, PlayerHandVisibility visibility) {
        var session = new RiichiSession(new UUID(0, 1), rules, 1);
        session.join(OWNER, "Player", 0);
        for (int seat = 1; seat < rules.players(); seat++)
            session.join(new UUID(1, seat + 1), "Player " + seat, seat);
        if (visibility != PlayerHandVisibility.SELF)
            session.configureHandVisibility(OWNER, session.decision(), visibility);
        session.startMatch();
        var game = session.game();
        game.phase = RiichiGame.Phase.TURN;
        for (int seat = 0; seat < rules.players(); seat++) game.players[seat].resetHand();
        game.wall = null;
        game.players[0].hand.addAll(TestHands.tiles(hand));
        return game;
    }
}
