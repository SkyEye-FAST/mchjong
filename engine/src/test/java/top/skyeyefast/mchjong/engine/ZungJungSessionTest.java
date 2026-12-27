package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZungJungSessionTest {
    private static final UUID TABLE = new UUID(3, 1);

    @Test void fourBotsCompleteSixteenHandsWithConsistentScoresAndReplay() {
        var variant = ZungJungDefinition.ZUNG_JUNG;
        var variants = MahjongVariant.values();
        assertEquals(variant, variants.get(variants.indexOf(HongKongDefinition.HONG_KONG) + 1));
        var session = (ZungJungSession) VariantDefinitions.createDebugSession(TABLE, 31, variant, "");
        assertEquals(PaymentMedium.SCORING_CARDS, session.paymentMedium());
        assertEquals(2, session.diceCount());
        session.configureEquipment(false, session.requiredTiles());
        assertTrue(session.startBotMatch());
        session.configureDebug(fast());
        for (int tick = 0; session.lifecycle() != TableSession.Lifecycle.FINISHED; tick++) {
            assertTrue(tick < 20_000, "A bot match stalled");
            if (tick == 17) {
                session = (ZungJungSession) TableSessionCodec.restore(TableSessionCodec.save(session));
                session.configureDebug(fast());
            }
            session.tick();
        }
        assertEquals(1, session.pendingReplays().size());
        var archive = session.pendingReplays().get(0);
        assertTrue(archive.complete());
        assertEquals(16, archive.handCount());
        ReplayCodec.validate(archive);
        var hands = archive.payload(ZungJungReplay.class).hands();
        assertTrue(hands.stream().anyMatch(hand -> !hand.result().draw()));
        assertEquals(0, archive.header().finalScores().stream().mapToDouble(Double::doubleValue).sum());
        for (int seat = 0; seat < 4; seat++) {
            int position = seat;
            int points = hands.stream().mapToInt(hand -> hand.result().deltas().get(position)).sum();
            assertEquals(points, archive.header().score(seat).intValue());
            assertEquals(session.startingPaymentBalance() + points, session.paymentBalance(seat));
            var stats = VariantDefinitions.summarize(archive, seat);
            assertEquals(4, stats.dealerHands());
            assertEquals(points, stats.finalPoints());
            assertEquals(archive.header().finalRanks().get(seat), stats.rank());
        }
        var restored = (ZungJungSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        assertEquals(session.pendingReplays(), restored.pendingReplays());
    }

    @Test void mountedSeatAndExitVoteRemainAuthoritativeAcrossTableRestore() {
        var roster = List.of(new TableParticipant(new UUID(4, 1), "East"), new TableParticipant(new UUID(4, 2), "South"),
            new TableParticipant(new UUID(4, 3), "West"), new TableParticipant(new UUID(4, 4), "North"));
        var mounts = Map.of(roster.get(0).id(), 0, roster.get(1).id(), 1, roster.get(2).id(), 2, roster.get(3).id(), 3);
        var host = roster.get(0).id();
        var session = new ZungJungSession(TABLE, 11);
        for (int seat = 0; seat < 4; seat++) assertTrue(session.join(roster.get(seat).id(), roster.get(seat).name(), seat));
        session.seating.positioned(4);
        session.configureEquipment(false, ZungJungWall.STOCK);
        session.startMatch();
        session.synchronizeSeats(mounts);
        var before = session.view(host);
        assertEquals(0, before.game().viewerSeat());
        assertEquals(before, ZungJungCodec.decodeSessionView(ZungJungCodec.encodeSessionView(before)));
        for (int seat = 1; seat < 4; seat++)
            assertTrue(before.game().seats().get(seat).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
        assertTrue(session.requestExit(host));
        assertTrue(session.view(host).paused());
        assertFalse(session.act(host, TABLE, before.incarnation(), before.game().decision(), 0));

        var saved = TableSessionCodec.save(session);
        var corrupt = JsonParser.parseString(saved).getAsJsonObject();
        corrupt.getAsJsonObject("state").remove("age");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(corrupt.toString()));
        var restored = (ZungJungSession) TableSessionCodec.restore(saved);
        assertEquals(-1, restored.view(host).game().viewerSeat());
        restored.synchronizeSeats(mounts);
        var vote = restored.roomView(host).exitVote();
        assertNotNull(vote);
        assertTrue(restored.answerExit(roster.get(1).id(), vote.id(), false));
        var now = restored.view(host);
        assertEquals(before.game().seats(), now.game().seats());
        assertFalse(restored.act(host, TABLE, before.incarnation(), before.game().decision(), 0));
        assertTrue(restored.act(host, TABLE, now.incarnation(), now.game().decision(), 0));
    }

    private static TableDebugSettings fast() {
        var debug = new TableDebugSettings();
        debug.paceMillis = 1;
        debug.resultDelayMillis = 1;
        return debug;
    }
}
