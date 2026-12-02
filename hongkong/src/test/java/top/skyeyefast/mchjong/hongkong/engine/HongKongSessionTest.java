package top.skyeyefast.mchjong.hongkong.engine;

import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableDebugSettings;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TableSessionCodec;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.hongkong.engine.HongKongAction.Type.*;
import static top.skyeyefast.mchjong.hongkong.engine.HongKongGameTest.*;

class HongKongSessionTest {
    private static final UUID TABLE = new UUID(3, 1);
    private static final UUID HOST = new UUID(4, 1);

    @BeforeAll static void registerDefinition() {
        var definition = new HongKongDefinition();
        VariantDefinitions.register(definition);
        assertThrows(IllegalStateException.class, () -> VariantDefinitions.register(definition));
        assertSame(definition.variant(), MahjongVariant.declare("HONG_KONG"));
        assertThrows(IllegalStateException.class, () -> VariantDefinitions.register(new HongKongDefinition()));
    }

    @Test void theRegistryFreezesAtItsFirstRead() {
        var names = MahjongVariant.values().stream().map(MahjongVariant::name).toList();
        assertEquals(List.of("RIICHI", "MCR", "SICHUAN", "TAIWAN", "ZUNG_JUNG", "HONG_KONG"), names);
        var failure = assertThrows(IllegalStateException.class, () -> VariantDefinitions.register(new HongKongDefinition()));
        assertEquals("Variant definitions are frozen", failure.getMessage());
        assertSame(HongKongDefinition.HONG_KONG, MahjongVariant.valueOf("HONG_KONG"));
        assertThrows(IllegalArgumentException.class, () -> MahjongVariant.valueOf("hong_kong"));
    }

    @Test void botMatchFinishesWithFlowers() { completeBotMatch(true); }
    @Test void botMatchFinishesWithoutFlowers() { completeBotMatch(false); }

    private static void completeBotMatch(boolean flowers) {
        var session = newSession(31);
        assertEquals(PaymentMedium.SCORING_CARDS, session.paymentMedium());
        assertEquals(3, session.diceCount());
        assertEquals(HongKongRules.DEFAULT, session.rules());
        assertFalse(session.allowsCompanionPlayers());
        assertTrue(session.configureEquipment(false, session.requiredTiles()));
        if (!flowers) {
            assertTrue(session.join(HOST, "Host", 0));
            assertFalse(session.configureRules(HOST, session.decision() - 1, new HongKongRules(false)));
            assertTrue(session.configureRules(HOST, session.decision(), new HongKongRules(false)));
            assertFalse(session.equipped());
            assertEquals(136, session.requiredTiles().size());
            assertTrue(session.configureEquipment(false, session.requiredTiles()));
            assertTrue(session.requestExit(HOST));
        }
        assertTrue(session.startBotMatch());
        for (int seat = 0; seat < 4; seat++) assertEquals(0, session.view(null).game().seats().get(seat).points());
        session.configureDebug(fast());
        for (int tick = 0; session.lifecycle() != TableSession.Lifecycle.FINISHED; tick++) {
            assertTrue(tick < 20_000, "A bot match stalled");
            if (tick == 31) {
                var before = session.view(null);
                session = (HongKongSession) TableSessionCodec.restore(TableSessionCodec.save(session));
                session.configureDebug(fast());
                assertEquals(before.game().seats(), session.view(null).game().seats());
            }
            session.tick();
        }

        assertEquals(1, session.pendingReplays().size());
        var archive = session.pendingReplays().get(0);
        assertTrue(archive.complete());
        assertEquals(16, archive.handCount());
        var encoded = ReplayCodec.encode(archive);
        var decoded = ReplayCodec.decode(encoded, ReplayMatch.class);
        assertEquals(archive, decoded);
        ReplayCodec.validate(decoded);
        assertEquals(new HongKongRules(flowers), archive.header().rules(HongKongRules.class));
        assertEquals(0, archive.header().finalScores().stream().mapToDouble(Double::doubleValue).sum());
        var hands = archive.payload(HongKongReplay.class).hands();
        assertTrue(hands.stream().anyMatch(hand -> !hand.result().draw()));
        for (int hand = 0; hand < 16; hand++) {
            assertEquals(hand % 4, hands.get(hand).deal().opening().dealer());
            assertEquals(0, hands.get(hand).result().deltas().stream().mapToInt(Integer::intValue).sum());
        }
        var timeline = HongKongReplayPlayback.timeline(decoded, 8);
        assertEquals(Tile.WEST, timeline.get(0).view().prevailingWind());
        assertEquals(hands.get(8).result(), timeline.get(timeline.size() - 1).view().result());
        assertEquals(hands.get(8).moves().size() + 1, timeline.size());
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
        var restored = (HongKongSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        assertEquals(session.pendingReplays(), restored.pendingReplays());
    }

    @Test void exitVoteAndRecipientAuthoritySurviveTableRestore() {
        var south = new UUID(4, 2);
        var mounts = Map.of(HOST, 0, south, 1);
        var lobby = newSession(11);
        assertTrue(lobby.join(HOST, "East", 0));
        assertTrue(lobby.join(south, "South", 1));
        assertEquals(0, lobby.host());

        var session = newSession(11);
        assertTrue(session.configureEquipment(false, session.requiredTiles()));
        assertTrue(session.startSeatedMatch(lobby));
        session.synchronizeSeats(mounts);
        var before = session.view(HOST);
        assertEquals(0, before.game().viewerSeat());
        assertEquals(before, HongKongCodec.decodeSessionView(HongKongCodec.encodeSessionView(before)));
        for (int seat = 1; seat < 4; seat++)
            assertTrue(before.game().seats().get(seat).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
        assertTrue(session.requestExit(HOST));
        assertTrue(session.view(HOST).paused());
        assertFalse(session.act(HOST, TABLE, before.incarnation(), before.game().decision(), 0));

        var saved = TableSessionCodec.save(session);
        var malformed = JsonParser.parseString(saved).getAsJsonObject();
        malformed.getAsJsonObject("state").getAsJsonObject("rules").addProperty("flowers", "true");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(malformed.toString()));
        var restored = (HongKongSession) TableSessionCodec.restore(saved);
        assertEquals(-1, restored.view(HOST).game().viewerSeat());
        restored.synchronizeSeats(mounts);
        var vote = restored.roomView(HOST).exitVote();
        assertNotNull(vote);
        assertTrue(restored.answerExit(south, vote.id(), false));
        var now = restored.view(HOST);
        assertEquals(before.game().seats(), now.game().seats());
        assertFalse(restored.act(HOST, TABLE, before.incarnation(), before.game().decision(), 0));
    }

    @Test void manualReplayRebuildsDealingAndBothKindsOfReplacement() {
        var game = new Fixture(true).hand(0, "1111m123456p78s2z1f").tail(0, "9s").tail(1, "2z").game(true);
        play(game, 0, SHUFFLE);
        for (int seat = 0; seat < 4; seat++) play(game, seat, BUILD_WALL);
        play(game, 0, PICK_UP_DICE);
        play(game, 0, ROLL_DICE);
        for (int packet = 0; packet < 16; packet++) play(game, game.turn(), TAKE_PACKET);
        play(game, 0, DRAW);
        play(game, 0, CONCEALED_KONG);
        pass(game);
        play(game, 0, DRAW);
        play(game, 0, WIN);

        var players = List.of(new ReplayMatch.Participant(HOST, "East", false),
            new ReplayMatch.Participant(new UUID(4, 2), "South", true),
            new ReplayMatch.Participant(new UUID(4, 3), "West", true),
            new ReplayMatch.Participant(new UUID(4, 4), "North", true));
        var match = new ReplayMatch(new UUID(3, 2), TABLE, 1, 1, players, HongKongDefinition.HONG_KONG, false,
            new HongKongReplay(game.rules(), List.of(game.recordHand())));
        var decoded = ReplayCodec.decode(ReplayCodec.encode(match), ReplayMatch.class);
        assertEquals(match, decoded);
        ReplayCodec.validate(decoded);
        var frames = HongKongReplayPlayback.timeline(decoded, 0);
        assertEquals(HongKongGame.Phase.SHUFFLE, frames.get(0).view().phase());
        assertEquals(ROLL_DICE, frames.get(7).move().action().type());
        assertTrue(frames.stream().anyMatch(frame -> frame.view().dealingFlowers()));
        var last = frames.get(frames.size() - 1).view();
        assertEquals(2, last.replacementsTaken());
        assertEquals(game.result(), last.result());
        assertEquals(game.hand(0), last.seats().get(0).hand());
        assertConserved(game);
    }

    private static HongKongSession newSession(long seed) {
        return (HongKongSession) VariantDefinitions.createDebugSession(TABLE, seed, HongKongDefinition.HONG_KONG, null);
    }

    private static TableDebugSettings fast() {
        var debug = new TableDebugSettings();
        debug.paceMillis = 1;
        debug.resultDelayMillis = 1;
        return debug;
    }
}
