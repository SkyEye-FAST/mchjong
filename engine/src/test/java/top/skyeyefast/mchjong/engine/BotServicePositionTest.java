package top.skyeyefast.mchjong.engine;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BotServicePositionTest {
    @Test void humanAdviceUsesOnlyTheSeatedPlayersRecordedObservations() {
        RiichiSession room = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 83);
        room.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        UUID host = UUID.randomUUID();
        assertTrue(room.join(host, "Host", 0));
        GameLifecycleTest.startPositioned(room);
        RiichiGame game = room.game();
        assertFalse(game.advicePositionReady());
        assertNull(game.advicePosition(host));
        for (int tick = 0; tick <= TableSession.DEAL_TICKS; tick++) game.tick();

        assertTrue(game.advicePositionReady());
        BotPosition first = game.advicePosition(host);
        assertNotNull(first);
        assertEquals(13, first.opening().hand().size());
        assertEquals(game.actions(0), first.legalActions());
        assertNull(game.advicePosition(UUID.randomUUID()));
        assertNull(game.advicePosition(game.players[1].member.id));

        for (int move = 0; move < 16; move++) {
            game.tick();
            if (game.advicePosition(host) != null && game.recorder.botEvents(0).stream()
                .anyMatch(event -> event.kind().equals("DRAW") && event.seat() != 0)) break;
            for (int seat = 0; seat < 4; seat++) {
                var actions = game.actions(seat);
                int choice = -1;
                for (int index = 0; index < actions.size(); index++) {
                    var type = actions.get(index).type();
                    if (type == RiichiAction.Type.PASS || type == RiichiAction.Type.DISCARD) {
                        choice = index;
                        break;
                    }
                }
                if (choice >= 0) {
                    assertTrue(game.act(game.players[seat].member.id, game.decision(), choice));
                    break;
                }
            }
        }
        BotPosition later = game.advicePosition(host);
        assertNotNull(later);
        assertEquals(first.sessionId(), later.sessionId());
        assertEquals(first.opening(), later.opening());
        var otherDraws = later.events().stream().filter(event -> event.kind().equals("DRAW") && event.seat() != 0).toList();
        assertFalse(otherDraws.isEmpty());
        assertTrue(otherDraws.stream().allMatch(event -> event.tile() == null));
        assertEquals(game.actions(0), later.legalActions());
        game.recorder = null;
        assertFalse(game.advicePositionReady());
        assertNull(game.advicePosition(host));
    }

    @Test void lobbyOffersOnlyBotsMatchingTheCurrentPreset() {
        var bot = new ExternalBot("mortal-4p", "Mortal 4P", 4, java.util.List.of(RiichiPreset.TENHOU_4));
        RiichiSession game = new RiichiSession(UUID.randomUUID(), RiichiPreset.MAHJONG_SOUL_4, 1);
        game.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        game.configureExternalBots(java.util.List.of(bot));
        UUID host = UUID.randomUUID();
        assertTrue(game.join(host, "Host", 0));
        assertTrue(game.roomView(host).actions().stream().noneMatch(action ->
            action.type() == RoomAction.Type.SET_BOT && action.arguments().get(1) == 2));

        for (boolean forced : new boolean[]{false, true}) {
            assertTrue(game.configureRules(host, game.decision(), RiichiPreset.TENHOU_4.config()));
            var lobby = game.roomView(host);
            int external = lobby.actions().indexOf(new RoomAction(RoomAction.Type.SET_BOT, java.util.List.of(1, 2)));
            assertTrue(game.actRoom(host, lobby.tableId(), lobby.incarnation(), lobby.decision(), external));
            assertEquals(bot.id(), game.externalBotId(1));
            if (forced) game.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, RiichiPreset.WASHIZU));
            else assertTrue(game.configureRules(host, game.decision(), RiichiPreset.WASHIZU.config()));
            assertEquals(RiichiPreset.WASHIZU, game.rules().preset());
            assertFalse(game.occupied(1));
            assertTrue(game.canStartMatch());
        }
    }

    @Test void botPositionKeepsPrivateDrawsAndRejectsStaleOrIllegalResponses() {
        RiichiSession room = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 83);
        room.configureExternalBots(java.util.List.of(new ExternalBot("mortal-4p", "Mortal 4P", 4,
            java.util.List.of(RiichiPreset.TENHOU_4))));
        room.configureWorld(new WorldPolicy(true, false, true, 5_000, false, true, true, true, null));
        UUID host = UUID.randomUUID();
        assertTrue(room.join(host, "Host", 1));
        var lobby = room.roomView(host);
        int external = -1;
        for (int i = 0; i < lobby.actions().size(); i++)
            if (lobby.actions().get(i).type() == RoomAction.Type.SET_BOT
                && lobby.actions().get(i).arguments().equals(java.util.List.of(0, 2))) external = i;
        assertTrue(external >= 0);
        assertTrue(room.actRoom(host, lobby.tableId(), lobby.incarnation(), lobby.decision(), external));
        String saved = TableSessionCodec.save(room);
        assertTrue(saved.contains("\"externalBotId\":\"mortal-4p\""));
        assertFalse(saved.contains("externalBots"));
        RiichiSession restored = (RiichiSession) TableSessionCodec.restore(saved);
        restored.validate();
        assertEquals("mortal-4p", restored.externalBotId(0));
        GameLifecycleTest.startPositioned(room);
        RiichiGame game = room.game();
        assertNotNull(game.replay);
        assertTrue(game.replay.participants().getFirst().bot());
        assertNotNull(game.recorder);

        UUID session = UUID.randomUUID();
        assertNull(game.botPosition(0, session));
        for (int tick = 0; tick <= TableSession.DEAL_TICKS; tick++) game.tick();
        BotPosition position = game.botPosition(0, session);
        assertNotNull(position);
        assertEquals(13, position.opening().hand().size());
        assertEquals(4, position.opening().scores().size());
        assertEquals(game.players[0].drawn, position.events().getLast().tile());
        assertNull(game.recorder.botEvents(1).getLast().tile());
        assertNull(game.botPosition(1, session));
        assertNull(game.botPosition(2, session));
        for (int tick = 0; tick < 24; tick++) game.tick();
        assertEquals(position.decision(), game.botPosition(0, session).decision());

        int discard = -1;
        for (int i = 0; i < position.legalActions().size(); i++)
            if (position.legalActions().get(i).type() == RiichiAction.Type.DISCARD) { discard = i; break; }
        assertTrue(discard >= 0);
        assertFalse(game.actBot(0, position.decision(), -1));
        assertFalse(game.actBot(0, position.decision() - 1, discard));
        assertTrue(game.actBot(0, position.decision(), discard));
        game.validate();
    }
}
