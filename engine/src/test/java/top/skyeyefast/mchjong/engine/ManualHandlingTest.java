package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ManualHandlingTest {
    private static final Gson JSON = new Gson();
    private static final List<RiichiPreset> MODES = List.of(RiichiPreset.TENHOU_4, RiichiPreset.MAHJONG_SOUL_3);
    private static UUID id(int seat) { return new UUID(812, seat); }

    private static RiichiGame game(RiichiPreset rules, boolean manual) {
        return game(rules, manual, false);
    }

    private static RiichiGame game(RiichiPreset rules, boolean manual, boolean manualTimeout) {
        return game(rules, manual, manualTimeout, 8192L);
    }

    private static RiichiGame game(RiichiPreset rules, boolean manual, boolean manualTimeout, long seed) {
        RiichiSession session = new RiichiSession(UUID.randomUUID(), rules, seed);
        var debug = new TableDebugSettings();
        debug.seed = seed;
        session.configureDebug(debug);
        assertTrue(session.configureEquipment(manual, Tile.set(rules.sanma(), rules.defaultRedFives())));
        for (int seat = 0; seat < rules.players(); seat++) {
            assertTrue(session.join(id(seat), "Player " + seat, seat));
        }
        if (manualTimeout) assertTrue(session.configureManualTimeout(id(0), session.decision(), true));
        GameLifecycleTest.startPositioned(session);
        return session.game();
    }

    private static void act(RiichiGame game, int seat, RiichiAction.Type action) {
        RiichiView view = game.view(id(seat));
        int index = RiichiGame.indexOf(view.actions(), action);
        assertTrue(index >= 0, () -> action + " is not offered in " + game.phase());
        assertTrue(game.act(id(seat), view.decision(), index));
        assertFalse(game.act(id(seat), view.decision(), index), "Replayed packet changed physical state");
        game.validate();
    }

    private static RiichiGame reload(RiichiGame game) {
        RiichiGame restored = GameLifecycleTest.reloadMounted(game);
        assertEquals(game.view(null).seats(), restored.view(null).seats());
        assertEquals(game.view(null).wall(), restored.view(null).wall());
        assertEquals(game.session.manualTimeout(), restored.session.manualTimeout());
        return restored;
    }

    private static void concealed(RiichiGame game) {
        RiichiView view = game.view(null);
        assertTrue(view.actions().isEmpty());
        assertTrue(view.seats().stream().filter(seat -> !seat.exposed()).flatMap(seat -> seat.hand().stream()).allMatch(tile -> tile == Tile.HIDDEN));
        assertFalse(JSON.toJson(view).contains("suppliedTiles"));
        assertFalse(JSON.toJson(view).contains("seed"));
    }

    @Test void handlingSurvivesReloadAndMatchesTheAutomaticDealForBothPlayerCounts() {
        for (RiichiPreset rules : MODES) {
            RiichiGame game = game(rules, true);
            assertEquals(RiichiGame.Phase.SHUFFLE, game.phase());
            assertNull(game.wall);
            assertFalse(game.session.manualTimeout());
            assertEquals(new ManualHandlingView(0, -1, 0, 0, 0, 0, false), game.view(null).handling());
            var clocks = game.view(id(game.dealer)).clocks();
            assertTrue(clocks.stream().noneMatch(TimeControl.Clock::active));
            for (int tick = 0; tick < 2400; tick++) game.tick();
            assertEquals(clocks, game.view(id(game.dealer)).clocks());
            assertEquals(RiichiGame.Phase.SHUFFLE, game.phase());
            act(game, game.dealer, RiichiAction.Type.SHUFFLE);
            assertTrue(game.view(null).wall().stream().allMatch(tile -> tile == Tile.ABSENT));
            for (int seat = 0; seat < rules.players(); seat++) {
                act(game, seat, RiichiAction.Type.BUILD_WALL);
                assertEquals((1 << (seat + 1)) - 1, game.view(null).handling().builtWalls());
                assertEquals((seat + 1L) * Tile.set(rules.sanma()).size() / rules.players(),
                    game.view(null).wall().stream().filter(tile -> tile == Tile.HIDDEN).count());
                game = reload(game);
            }
            openWall(game);
            assertEquals(RiichiGame.Phase.DEAL, game.phase());
            for (int packet = 0; packet < 4 * rules.players(); packet++) {
                assertTrue(game.view(id(game.next(game.turn))).actions().isEmpty());
                var handling = game.view(id(game.turn)).handling();
                assertEquals(game.wall.cursor, handling.sourceSlot());
                assertEquals(packet < 3 * rules.players() ? 4 : 1, handling.packetSize());
                assertEquals(handling, game.view(null).handling(), "Spectators see positions, never private tile identities");
                act(game, game.turn, RiichiAction.Type.TAKE_PACKET);
                game = reload(game);
                concealed(game);
            }
            assertEquals(RiichiGame.Phase.DRAW, game.phase());
            for (int seat = 0; seat < rules.players(); seat++) assertEquals(13, game.players[seat].hand.size());
            int remaining = game.wall.remaining();
            assertEquals(new ManualHandlingView((1 << rules.players()) - 1, 13 * rules.players(), 1,
                game.wall.diceOne, game.wall.diceTwo, 0, false), game.view(null).handling());
            clocks = game.view(id(game.dealer)).clocks();
            assertTrue(clocks.stream().noneMatch(TimeControl.Clock::active));
            for (int tick = 0; tick < 2400; tick++) game.tick();
            assertEquals(remaining, game.wall.remaining(), "Human draw must not happen on a timeout");
            assertEquals(clocks, game.view(id(game.dealer)).clocks());
            act(game, game.dealer, RiichiAction.Type.DRAW);
            assertEquals(14, game.players[game.dealer].hand.size());
            assertEquals(remaining - 1, game.wall.remaining());
            assertEquals(RiichiGame.Phase.TURN, game.phase());
            concealed(game);
            RiichiGame automatic = game(rules, false);
            assertNull(automatic.view(null).handling());
            for (int seat = 0; seat < rules.players(); seat++) assertEquals(automatic.players[seat].hand, game.players[seat].hand);
            assertEquals(automatic.wall.tiles, game.wall.tiles);
            assertEquals(automatic.wall.breakOffset, game.wall.breakOffset);
            assertFalse(game.session.configureEquipment(false, List.of()), "Cannot unload a set during a match");
        }
    }

    @Test void connectedIdleHandlingTimesOutWhileResponsiveSeatsStopCharging() {
        RiichiGame game = game(RiichiPreset.TENHOU_4, true, true);
        assertTrue(game.session.manualTimeout());
        int dealer = game.dealer;
        assertEquals(TimeControl.MANUAL, game.timeControl);
        assertTrue(game.view(id(dealer)).clocks().get(dealer).active());
        assertFalse(game.view(id(game.next(dealer))).clocks().get(game.next(dealer)).active());
        long revision = game.view(id(dealer)).revision();
        for (int tick = 0; tick < 20; tick++) game.tick();
        assertTrue(game.view(id(dealer)).revision() > revision);
        var clocks = game.view(id(dealer)).clocks();
        game = reload(game);
        assertEquals(clocks, game.view(id(dealer)).clocks());
        for (int tick = 20; tick < 2999; tick++) game.tick();
        assertEquals(RiichiGame.Phase.SHUFFLE, game.phase());
        game.tick();
        assertEquals(RiichiGame.Phase.BUILD_WALL, game.phase());
        assertEquals(0, game.reserveTicks[dealer]);

        for (int tick = 0; tick < 2999; tick++) game.tick();
        int responsive = game.next(dealer);
        assertEquals(1, game.reserveTicks[responsive]);
        act(game, responsive, RiichiAction.Type.BUILD_WALL);
        assertFalse(game.view(id(responsive)).clocks().get(responsive).active());
        game.tick();
        assertEquals(1, game.reserveTicks[responsive], "A completed wall must stop consuming reserve");
        assertEquals(15, game.handling.builtWalls, "Idle connected players must build their walls on expiry");
        assertTrue(game.handling.actions(game, responsive).isEmpty());
        assertEquals(List.of(new RiichiAction(RiichiAction.Type.PICK_UP_DICE)), game.actions(dealer));
        game.validate();
    }

    @Test void concurrentWallBuildingPreservesOtherSeatsDecisionAndRejectsDuplicateBuilds() {
        for (RiichiPreset rules : MODES) {
            RiichiGame game = game(rules, true);
            act(game, game.dealer, RiichiAction.Type.SHUFFLE);
            long token = game.view(id(0)).decision();
            for (int seat = 1; seat < rules.players(); seat++) {
                long revision = game.view(id(0)).revision();
                act(game, seat, RiichiAction.Type.BUILD_WALL);
                assertEquals(token, game.view(id(0)).decision(), "Another wall cancelled the pending local drag");
                assertTrue(game.view(id(0)).revision() > revision);
                assertEquals(List.of(new RiichiAction(RiichiAction.Type.BUILD_WALL)), game.view(id(0)).actions());
                assertTrue(game.view(id(seat)).actions().isEmpty());
                assertFalse(game.act(id(seat), token, 0), "The shared token must not allow rebuilding a completed wall");
                game = reload(game);
                assertFalse(game.act(id(0), token, 0), "A request from before restoration must expire");
                token = game.view(id(0)).decision();
            }
            assertTrue(game.act(id(0), token, 0), "The restored wall action remains available");
            assertEquals(RiichiGame.Phase.BUILD_WALL, game.phase());
            assertNotEquals(token, game.view(id(0)).decision());
            assertFalse(game.act(id(0), token, 0), "A wall action must not replay into packet dealing");
            openWall(game);
            game.validate();
        }
    }

    @Test void practiceBotsCanBuildWhileThePlayerHoldsTheirWall() {
        for (RiichiPreset rules : MODES) {
            RiichiGame game = game(rules, true);
            act(game, game.dealer, RiichiAction.Type.SHUFFLE);
            long token = game.view(id(0)).decision();
            for (int seat = 1; seat < rules.players(); seat++) game.players[seat].member.bot = true;
            for (int tick = 0; tick < 48; tick++) { game.tick(); game.validate(); }
            assertEquals(RiichiGame.Phase.BUILD_WALL, game.phase());
            assertEquals((1 << rules.players()) - 2, game.view(id(0)).handling().builtWalls());
            assertEquals(token, game.view(id(0)).decision());
            assertTrue(game.act(id(0), token, 0));
            openWall(game);
            game.validate();
        }
    }

    @Test void emptyOrInvalidEquipmentCannotStartADeal() {
        RiichiSession game = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        assertTrue(game.configureEquipment(true, List.of()));
        assertTrue(game.join(id(0), "Host", 0));
        assertFalse(game.equipped());
        assertTrue(game.roomView(id(0)).actions().stream().noneMatch(action -> action.type() == RoomAction.Type.READY));
        assertThrows(IllegalArgumentException.class, () -> game.configureEquipment(true, java.util.Collections.nCopies(136, 0)));
        assertThrows(IllegalArgumentException.class, () -> game.configureEquipment(true, Tile.set(true)));
        assertTrue(game.configureEquipment(true, Tile.set(false)));
        assertTrue(game.equipped());
        game.validate();
    }

    @Test void extractingNorthClearsTheDrawBeforeTakingItsReplacement() {
        var game = game(RiichiPreset.MAHJONG_SOUL_3, true, false, 22L);
        act(game, 0, RiichiAction.Type.SHUFFLE);
        for (int seat = 0; seat < 3; seat++) act(game, seat, RiichiAction.Type.BUILD_WALL);
        openWall(game);
        for (int packet = 0; packet < 12; packet++) act(game, game.turn, RiichiAction.Type.TAKE_PACKET);
        act(game, 0, RiichiAction.Type.DRAW);
        int north = game.players[0].drawn;
        act(game, 0, RiichiAction.Type.NUKI);
        for (int seat = 1; seat < 3 && game.phase() == RiichiGame.Phase.REACTION; seat++)
            if (!game.actions(seat).isEmpty()) act(game, seat, RiichiAction.Type.PASS);
        assertEquals(RiichiGame.Phase.DRAW, game.phase());
        assertEquals(List.of(north), game.players[0].norths);
        assertEquals(Tile.ABSENT, game.view(id(0)).seats().get(0).drawn());
        assertEquals(Tile.ABSENT, game.view(null).seats().get(0).drawn());
        game.players[0].drawn = north; // Simulate the stale draw in an older save.
        game = GameLifecycleTest.reloadMounted(game);
        assertEquals(Tile.ABSENT, game.players[0].drawn);
        act(game, 0, RiichiAction.Type.DRAW);
        assertNotEquals(Tile.ABSENT, game.players[0].drawn);
    }

    @Test void replacementDrawWaitsForPlayerAndSurvivesReload() {
        RiichiGame game = game(RiichiPreset.MAHJONG_SOUL_3, true);
        act(game, game.dealer, RiichiAction.Type.SHUFFLE);
        for (int seat = 0; seat < game.rules.players(); seat++) act(game, seat, RiichiAction.Type.BUILD_WALL);
        openWall(game);
        for (int packet = 0; packet < 4 * game.rules.players(); packet++) act(game, game.turn, RiichiAction.Type.TAKE_PACKET);
        game.draw(game.dealer, true, true);
        int remaining = game.wall.remaining();
        assertEquals(0, game.wall.replacementIndex);
        assertEquals(game.wall.nextReplacementSlot(), game.view(null).handling().sourceSlot());
        assertEquals(1, game.view(null).handling().packetSize());
        game = reload(game);
        assertEquals(RiichiGame.Phase.DRAW, game.phase());
        assertTrue(game.handling.replacement);
        assertTrue(game.handling.kan);
        assertEquals(13, game.players[game.dealer].hand.size());
        var source = game.view(id(game.dealer)).handling();
        assertEquals(game.wall.nextReplacementSlot(), source.sourceSlot());
        assertEquals(game.wall.tiles.size() - 1, source.sourceSlot());
        assertEquals(1, source.packetSize());
        int replacementTile = game.wall.tiles.get(source.sourceSlot());
        act(game, game.dealer, RiichiAction.Type.DRAW);
        assertTrue(game.players[game.dealer].hand.contains(replacementTile));
        assertEquals(1, game.wall.replacementIndex);
        assertEquals(remaining - 1, game.wall.remaining());
        assertTrue(game.players[game.dealer].rinshan);
    }

    @Test void manualPracticeBotsAdvanceHandlingAndAWholeHandConservesTilesAndArchives() {
        for (RiichiPreset rules : MODES) {
            RiichiGame game = game(rules, true);
            for (int seat = 1; seat < rules.players(); seat++) game.players[seat].member.bot = true;
            int ticks = 0;
            while (game.session.pendingReplays().isEmpty() && ticks++ < 50_000) {
                if (!game.actions(0).isEmpty()) assertTrue(game.act(id(0), game.decision(), 0));
                game.tick();
                game.validate();
                concealed(game);
            }
            assertFalse(game.session.pendingReplays().isEmpty(), "Manual game never completed: " + rules);
            var replay = game.session.pendingReplays().getFirst();
            assertEquals(1, replay.handCount());
        }
    }

    @Test void washizuDealsPairsWithoutAWallAndTheDealerStartsFromTheLastPacket() {
        RiichiGame game = game(RiichiPreset.WASHIZU, true);
        assertEquals(0, game.session.diceCount());
        int dealer = game.dealer;
        act(game, dealer, RiichiAction.Type.SHUFFLE);
        for (int packet = 0; packet < 28; packet++) {
            assertEquals(RiichiGame.Phase.DEAL, game.phase());
            assertEquals((dealer + packet) % 4, game.turn);
            RiichiView view = game.view(null);
            assertEquals(game.wall.cursor, view.handling().sourceSlot());
            assertEquals(packet <= 24 ? 2 : 1, view.handling().packetSize());
            assertTrue(view.wall().stream().allMatch(tile -> tile < 0), "The indicator stays hidden during the deal");
            act(game, game.turn, RiichiAction.Type.TAKE_PACKET);
            game = reload(game);
        }
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        assertEquals(dealer, game.turn);
        for (int seat = 0; seat < 4; seat++) assertEquals(seat == dealer ? 14 : 13, game.players[seat].hand.size());
        int firstDraw = game.players[dealer].drawn;
        assertEquals(game.wall.initialTiles.get(49), firstDraw);
        assertEquals(69, game.wall.remaining());
        RiichiView spectator = game.view(null);
        assertEquals(1, spectator.wall().stream().filter(tile -> tile >= 0).count());
        assertTrue(spectator.seats().stream().flatMap(seat -> seat.hand().stream())
            .allMatch(tile -> tile == Tile.HIDDEN || spectator.rules().glassTile(tile)));

        for (int seat = 1; seat < 4; seat++) game.players[seat].member.bot = true;
        for (int tick = 0; tick < 50_000 && game.session.pendingReplays().isEmpty(); tick++) {
            if (!game.actions(0).isEmpty()) assertTrue(game.act(id(0), game.decision(), 0));
            game.tick();
            game.validate();
        }
        var replay = game.session.pendingReplays().getFirst();
        ReplayCodec.validate(replay);
        var hand = replay.payload(RiichiReplay.class).hands().getFirst();
        assertTrue(hand.initialHands().stream().allMatch(tiles -> tiles.size() == 13));
        assertEquals(ReplayHand.Kind.DRAW, hand.events().getFirst().kind());
        assertEquals(firstDraw, hand.events().getFirst().tile());

        var bots = new RiichiSession(UUID.randomUUID(), RiichiPreset.WASHIZU, 1);
        assertTrue(bots.configureEquipment(true, Tile.set(false, RedFives.NONE)));
        assertTrue(bots.startBotMatch(), "Fixed seats need no wind lottery on an ordinary table");
        assertEquals(RiichiGame.Phase.SHUFFLE, bots.game().phase());
    }

    private static void openWall(RiichiGame game) {
        assertEquals(0, game.wall.diceOne);
        assertEquals(0, game.wall.cursor);
        for (int seat = 0; seat < game.rules.players(); seat++) if (seat != game.dealer)
            assertTrue(game.view(id(seat)).actions().isEmpty());
        act(game, game.dealer, RiichiAction.Type.PICK_UP_DICE);
        assertTrue(game.view(null).handling().diceHeld());
        reload(game);
        act(game, game.dealer, RiichiAction.Type.ROLL_DICE);
        assertFalse(game.view(null).handling().diceHeld());
        assertTrue(game.wall.diceOne >= 1 && game.wall.diceOne <= 6);
        assertTrue(game.wall.diceTwo >= 1 && game.wall.diceTwo <= 6);
        assertEquals(WallLayout.breakOffset(game.dealer, game.wall.diceOne + game.wall.diceTwo,
            game.wall.tiles.size(), game.rules.players()), game.wall.breakOffset);
    }
}
