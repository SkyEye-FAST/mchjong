package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TableControlTest {
    @Test void simultaneousBotRepliesKeepTheirClocksAndResumeAfterSaving() {
        var game = McrGameTest.fixed(4, new McrGameTest.Fixture().hand(0, "279m147p258s2345z5m")
            .hand(1, "123456789p11s46m").hand(2, "123456789s22p46m")
            .hand(3, "555m123789m123p1z").build());
        McrGameTest.discardKind(game, 0, "5m");
        UUID human = id(0);
        var session = activeMcr(game, human, 1);
        for (int i = 0; i < 6; i++) session.tick();
        var clocks = session.save().clocks();
        session = (McrSession) TableSessionCodec.restore(TableSessionCodec.save(session));
        long decision = session.view(null).game().decision();
        for (int i = 0; i < 20; i++) session.tick();
        assertEquals(decision, session.view(null).game().decision(), "No seated human pauses bots too");
        session.synchronizeSeats(java.util.Map.of(human, 0));
        for (int i = 0; i < 5; i++) session.tick();
        assertEquals(McrGame.Phase.REACTION, session.view(human).game().phase());
        session.tick();
        assertEquals(1, assertInstanceOf(McrSettlement.Win.class, session.view(human).game().result()).winner());
        assertEquals(clocks, session.save().clocks());
        var end = session.view(human);
        assertEquals(SettlementTiming.Stage.PRESENTATION, session.roomView(human).settlement().stage());
        assertFalse(session.confirmNextHand(human, session.tableId(), end.incarnation(), end.game().decision()));
        assertTrue(session.acknowledgeSettlement(human, session.tableId(), end.incarnation(), end.game().decision()));
        assertTrue(session.confirmNextHand(human, session.tableId(), end.incarnation(), end.game().decision()));
        assertEquals(2, session.view(human).game().handNumber());
    }

    static McrSession activeMcr(McrGame game, UUID human, int humans) {
        var roster = new java.util.ArrayList<TableParticipant>();
        for (int seat = 0; seat < 4; seat++) roster.add(new TableParticipant(seat == 0 ? human : new UUID(71, seat + 1),
            "Seat " + seat, seat >= humans, false, BotDifficulty.EASY, null, true));
        var seating = new RoomSeating();
        seating.positioned(4);
        var room = new TableSession.State(new UUID(71, 0), MahjongVariant.MCR, 4, human, roster, seating.save(),
            TableSession.Lifecycle.PLAYING, 1, 1, 711, false, null, null, 0, 0, false, java.util.Collections.nCopies(4, MatchAutomation.DEFAULT), null);
        var control = TimeControl.DEFAULT;
        var clocks = java.util.Collections.nCopies(4, new TimeControl.Clock(control.moveSeconds() * 20, control.reserveSeconds() * 20, false));
        var session = McrSession.restore(new McrSession.State(McrSession.State.FORMAT, room, Tile.standard144Set(),
            control, clocks, 0, game.save(), false, null, null, java.util.List.of()));
        session.synchronizeSeats(java.util.Map.of(human, 0));
        return session;
    }

    private static UUID id(int seat) { return new UUID(42, seat); }

    @Test void nearbyLobbyHostCanChangeRiichiRulesWhileRelocating() {
        var lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        assertTrue(lobby.join(id(0), "Host", 0));
        lobby.synchronizeSeats(java.util.Map.of(), java.util.Set.of(id(0)));
        var room = lobby.roomView(id(0));
        assertEquals(0, room.viewerSeat());
        assertNull(lobby.view(id(0)));
        assertTrue(lobby.configureRules(id(0), room.decision(), RiichiPreset.WRC.config()));
        assertEquals(RiichiPreset.WRC, lobby.rules().preset());
    }

    @Test void customRulesAreAtomicHostOnlyAndPersistWithCompletedHands() {
        var json = new Gson();
        for (var preset : RiichiPreset.values()) {
            var rules = preset.config();
            assertFalse(rules.custom());
            assertEquals(rules, json.fromJson(json.toJson(rules), RiichiRules.class));
            assertEquals(1, rules.minHan());
            assertEquals(2, rules.matchLength());
            var variant = rules.with(RiichiRuleOption.KUITAN, 0).with(RiichiRuleOption.RED_FIVES, RedFives.FOUR.ordinal())
                .with(RiichiRuleOption.MIN_HAN, 4).with(RiichiRuleOption.MATCH_LENGTH, 1);
            assertEquals(!(preset.tenhou() || preset.mahjongSoul()), variant.custom());
            assertEquals(4, variant.withPreset(RiichiPreset.TENHOU_4).minHan());
            assertEquals(1, variant.withPreset(RiichiPreset.TENHOU_4).matchLength());
            assertEquals(1, variant.withPreset(RiichiPreset.WRC).minHan());
            assertEquals(2, variant.withPreset(RiichiPreset.WRC).matchLength());
            assertTrue(variant.with(RiichiRuleOption.STARTING_POINTS, rules.startingPoints() + 100).custom());
        }
        var washizu = RiichiPreset.WASHIZU.config();
        var old = json.toJsonTree(washizu).getAsJsonObject();
        for (var option : RiichiRuleOption.values()) {
            if (option.group() != RiichiRuleOption.Group.PAYMENTS && option != RiichiRuleOption.ROB_NORTH_WITHOUT_KOKUSHI) continue;
            assertFalse(option.visible(washizu));
            old.getAsJsonObject("settings").addProperty(option.name(), 1);
            assertEquals(washizu, washizu.with(option, 1));
            assertThrows(IllegalArgumentException.class, () -> washizu.with(option, 2));
        }
        assertEquals(washizu, json.fromJson(old, RiichiRules.class));
        var custom = RiichiPreset.M_LEAGUE.config().with(RiichiRuleOption.STARTING_POINTS, 28000)
            .with(RiichiRuleOption.RETURN_POINTS, 35000).with(RiichiRuleOption.TARGET_POINTS, 40000)
            .with(RiichiRuleOption.UMA_1, 25600).with(RiichiRuleOption.IPPATSU, 0).with(RiichiRuleOption.RED_FIVES, RedFives.NONE.ordinal())
            .with(RiichiRuleOption.MIN_HAN, 2).with(RiichiRuleOption.MATCH_LENGTH, 1).with(RiichiRuleOption.BANKRUPTCY, 1);
        assertTrue(custom.custom());
        assertThrows(IllegalArgumentException.class, () -> custom.with(RiichiRuleOption.IPPATSU, 2));
        assertThrows(IllegalArgumentException.class, () -> custom.with(RiichiRuleOption.STARTING_POINTS, 28001));
        assertThrows(IllegalArgumentException.class, () -> new RiichiRules(RiichiPreset.WRC, java.util.Map.of(), YakuSelection.defaults(MahjongVariant.RIICHI)));
        assertThrows(UnsupportedOperationException.class, () -> custom.settings().put(RiichiRuleOption.IPPATSU, 1));
        RiichiSession lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.M_LEAGUE, 1);
        lobby.join(id(0), "Host", 0); lobby.join(id(1), "Guest", 1);
        lobby.participants[1].ready = true;
        long token = lobby.decision;
        var before = json.toJson(lobby);
        assertFalse(lobby.configureRules(id(1), token, custom));
        assertFalse(lobby.configureRules(id(3), token, custom));
        assertFalse(lobby.configureRules(id(0), token - 1, custom));
        assertEquals(before, json.toJson(lobby));
        assertTrue(lobby.configureRules(id(0), token, custom));
        assertFalse(lobby.participants[1].ready);
        assertEquals(28000, lobby.roomSettings().rules().startingPoints());
        assertNull(lobby.view(null));
        assertFalse(lobby.equipped(), "Changing rules cannot recolor the physical tiles");
        assertFalse(lobby.configureRules(id(0), token, RiichiPreset.M_LEAGUE.config()));
        lobby = GameLifecycleTest.reloadMounted(lobby);
        assertEquals(custom, lobby.rules());
        assertTrue(lobby.join(id(3), "Fourth seat", 3));
        assertFalse(lobby.configureRules(id(0), lobby.decision, RiichiPreset.TENHOU_3.config()));
        var room = lobby.roomView(id(3));
        int leave = room.actions().indexOf(new RoomAction(RoomAction.Type.LEAVE_ROOM));
        assertTrue(lobby.actRoom(id(3), room.tableId(), room.incarnation(), room.decision(), leave));
        assertTrue(lobby.configureEquipment(false, Tile.set(false, RedFives.NONE)));
        GameLifecycleTest.startPositioned(lobby);
        assertFalse(lobby.configureRules(id(0), lobby.decision, RiichiPreset.M_LEAGUE.config()));
        assertEquals(custom, lobby.game().replay.payload(RiichiReplay.class).rules());
        RiichiSettlement.abort(lobby.game(), "nine_terminals");
        var replay = lobby.pendingReplays().getFirst();
        assertEquals(custom, json.fromJson(json.toJson(replay), ReplayMatch.class).payload(RiichiReplay.class).rules());
        lobby.validate();
    }

    private static RiichiGame game(int humans, RiichiPreset rules, boolean openHands, PlayerHandVisibility visibility) {
        RiichiSession session = new RiichiSession(UUID.randomUUID(), rules, 123);
        for (int seat = 0; seat < humans; seat++) assertTrue(session.join(id(seat), "Player " + seat, seat));
        if (openHands) assertTrue(session.configureOpenHands(id(0), session.decision, true));
        if (visibility != PlayerHandVisibility.SELF)
            assertTrue(session.configureHandVisibility(id(0), session.decision, visibility));
        GameLifecycleTest.startPositioned(session);
        RiichiGame game = session.game();
        assertEquals(RiichiGame.Phase.TURN, game.phase());
        return game;
    }

    @Test void handVisibilityIsHostOnlyClearsReadinessAndPersistsPerRoom() {
        assertArrayEquals(new PlayerHandVisibility[]{PlayerHandVisibility.SELF, PlayerHandVisibility.RIICHI,
            PlayerHandVisibility.ALL}, PlayerHandVisibility.values());
        RiichiSession lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        lobby.join(id(0), "Host", 0); lobby.join(id(1), "Guest", 1);
        lobby.participants[1].ready = true;
        long token = lobby.decision;
        assertFalse(lobby.configureHandVisibility(id(1), token, PlayerHandVisibility.ALL));
        assertFalse(lobby.configureHandVisibility(null, token, PlayerHandVisibility.ALL));
        assertFalse(lobby.configureHandVisibility(id(0), token - 1, PlayerHandVisibility.ALL));
        assertTrue(lobby.participants[1].ready);
        assertTrue(lobby.configureHandVisibility(id(0), token, PlayerHandVisibility.ALL));
        assertFalse(lobby.participants[1].ready);
        assertNotEquals(token, lobby.decision);
        assertTrue(lobby.configureRules(id(0), lobby.decision, RiichiPreset.WRC.config()));
        assertEquals(PlayerHandVisibility.ALL, lobby.playerHandVisibility);
        assertTrue(lobby.configureOpenHands(id(0), lobby.decision, true));
        var saved = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(lobby));
        assertEquals(PlayerHandVisibility.ALL, saved.playerHandVisibility);
        assertTrue(saved.openHands);
        assertEquals(PlayerHandVisibility.SELF, new RiichiSession(UUID.randomUUID(), RiichiPreset.WRC, 2).playerHandVisibility);
        assertFalse(new RiichiSession(UUID.randomUUID(), RiichiPreset.WRC, 2).openHands);
    }

    @Test void manualTimeoutIsHostOnlyClearsReadinessAndPersistsOnlyForOrdinaryTables() {
        var lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        assertTrue(lobby.join(id(0), "Host", 0));
        assertTrue(lobby.join(id(1), "Guest", 1));
        assertFalse(lobby.manualTimeout());
        assertFalse(lobby.configureManualTimeout(id(0), lobby.decision, true));
        assertTrue(lobby.configureEquipment(true, Tile.set(false, RedFives.THREE)));
        lobby.participants[1].ready = true;
        long token = lobby.decision;
        long revision = lobby.revision;
        assertFalse(lobby.configureManualTimeout(id(1), token, true));
        assertFalse(lobby.configureManualTimeout(null, token, true));
        assertFalse(lobby.configureManualTimeout(id(0), token - 1, true));
        assertTrue(lobby.participants[1].ready);
        assertTrue(lobby.configureManualTimeout(id(0), token, true));
        assertFalse(lobby.participants[1].ready);
        assertNotEquals(token, lobby.decision);
        assertTrue(lobby.revision > revision);
        assertTrue(lobby.roomSettings().manualTimeout());
        assertFalse(lobby.configureManualTimeout(id(0), token, false));
        var saved = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(lobby));
        assertTrue(saved.manualTimeout());
        assertTrue(saved.roomSettings().manualTimeout());
        var oldSave = new Gson().fromJson(TableSessionCodec.save(lobby), com.google.gson.JsonObject.class);
        oldSave.getAsJsonObject("state").addProperty("format", 7);
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(oldSave.toString()));
        assertTrue(lobby.configureEquipment(false, Tile.set(false, RedFives.THREE)));
        assertFalse(lobby.manualTimeout());
        assertFalse(lobby.roomSettings().manualTimeout());
        assertFalse(lobby.configureManualTimeout(id(0), lobby.decision, true));
        assertTrue(lobby.configureEquipment(true, Tile.set(false, RedFives.THREE)));
        assertFalse(lobby.manualTimeout());
        GameLifecycleTest.startPositioned(lobby);
        assertFalse(lobby.configureManualTimeout(id(0), lobby.decision, true));
        assertTrue(lobby.requestExit(id(0)));
        assertFalse(lobby.configureManualTimeout(id(0), lobby.decision, true));
    }

    @Test void convenienceHintsAreControlledByTheLobbyHostAndPersistWithTheRoom() {
        var lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        lobby.join(id(0), "Host", 0);
        lobby.join(id(1), "Guest", 1);
        long token = lobby.decision;
        assertFalse(lobby.convenienceHints());
        assertFalse(lobby.configureConvenienceHints(id(1), token, true));
        assertFalse(lobby.configureConvenienceHints(id(0), token - 1, true));
        assertTrue(lobby.configureConvenienceHints(id(0), token, true));
        assertTrue(lobby.convenienceHints());
        assertFalse(lobby.configureConvenienceHints(id(0), token, true));
        var saved = (RiichiSession) TableSessionCodec.restore(TableSessionCodec.save(lobby));
        assertTrue(saved.convenienceHints());
        GameLifecycleTest.startPositioned(lobby);
        assertFalse(lobby.configureConvenienceHints(id(0), lobby.decision, false));
    }

    @Test void worldPolicyInvalidatesLobbyActionsWhenTheirAvailabilityChanges() {
        var lobby = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        assertTrue(lobby.join(id(0), "Host", 0));
        var before = lobby.roomView(id(0));
        int fillBots = java.util.stream.IntStream.range(0, before.actions().size())
            .filter(index -> before.actions().get(index).type() == RoomAction.Type.FILL_BOTS).findFirst().orElseThrow();

        lobby.configureWorld(new WorldPolicy(true, false, true, 5_000, true, false, true, true, null));

        assertNotEquals(before.decision(), lobby.decision);
        assertTrue(lobby.roomView(id(0)).actions().stream().noneMatch(action -> action.type() == RoomAction.Type.FILL_BOTS
            || action.type() == RoomAction.Type.SET_BOT));
        assertFalse(lobby.actRoom(id(0), before.tableId(), before.incarnation(), before.decision(), fillBots));
    }

    @Test void stockCompositionChangeClearsLobbyReadinessAndRespectsPreset() {
        var rules = RiichiPreset.MAHJONG_SOUL_4.config().with(RiichiRuleOption.RED_FIVES, RedFives.NONE.ordinal());
        var lobby = new RiichiSession(UUID.randomUUID(), rules, 1);
        lobby.join(id(0), "Host", 0);
        lobby.participants[0].ready = true;
        long token = lobby.decision;
        assertTrue(lobby.configureStockRedFives(RedFives.THREE));
        assertEquals(RedFives.THREE, lobby.rules().redFives());
        assertFalse(lobby.participants[0].ready);
        assertNotEquals(token, lobby.decision);
        assertFalse(lobby.configureStockRedFives(RedFives.THREE));

        var fixed = new RiichiSession(UUID.randomUUID(), RiichiPreset.WRC, 1);
        assertFalse(fixed.configureStockRedFives(RedFives.THREE));
        assertEquals(RedFives.NONE, fixed.rules().redFives());
    }

    @Test void participantAndSpectatorVisibilityAreRedactedIndependentlyBeforeSerialization() {
        for (var mode : PlayerHandVisibility.values()) {
            RiichiGame game = game(2, RiichiPreset.MAHJONG_SOUL_3, false, mode);
            assertFalse(game.session.configureHandVisibility(id(0), game.decision(), mode));
            game.players[1].riichi = true;
            for (int viewer : new int[]{0, 1}) {
                var view = game.view(id(viewer));
                for (int seat = 0; seat < game.rules.players(); seat++) {
                    boolean visible = seat == viewer || mode == PlayerHandVisibility.ALL
                        || mode == PlayerHandVisibility.RIICHI && viewer == 1;
                    var hand = view.seats().get(seat);
                    assertTrue(hand.hand().stream().allMatch(tile -> visible ? tile >= 0 : tile == Tile.HIDDEN));
                    if (game.players[seat].drawn >= 0) assertEquals(visible ? game.players[seat].drawn : Tile.HIDDEN, hand.drawn());
                }
            }
            for (var spectator : SpectatorHandVisibility.values()) {
                var view = game.spectatorView(spectator);
                boolean visible = spectator == SpectatorHandVisibility.ALL
                    || spectator == SpectatorHandVisibility.FOLLOW_PLAYERS && mode == PlayerHandVisibility.ALL;
                assertTrue(view.actions().isEmpty());
                for (var hand : view.seats())
                    assertTrue(hand.hand().stream().allMatch(tile -> visible ? tile >= 0 : tile == Tile.HIDDEN));
            }
            game.exposed[2] = true;
            assertTrue(game.spectatorView(SpectatorHandVisibility.HIDDEN).seats().get(2).hand().stream().allMatch(tile -> tile >= 0));
        }
        RiichiGame open = game(2, RiichiPreset.MAHJONG_SOUL_3, true, PlayerHandVisibility.SELF);
        assertTrue(open.spectatorView(SpectatorHandVisibility.HIDDEN).seats().stream()
            .flatMap(seat -> seat.hand().stream()).allMatch(tile -> tile >= 0));
    }

    @Test void hiddenSpectatorViewKeepsPublicTableWithoutFollowingRevealedPlayerHands() {
        RiichiGame game = game(4, RiichiPreset.TENHOU_4, false, PlayerHandVisibility.ALL);
        int dealer = game.dealer;
        int discard = RiichiGame.indexOf(game.actions(dealer), RiichiAction.Type.DISCARD);
        assertTrue(game.act(id(dealer), game.decision(), discard));
        var permitted = game.session.spectatorView(SpectatorHandVisibility.FOLLOW_PLAYERS);
        assertTrue(permitted.seats().stream().flatMap(seat -> seat.hand().stream()).anyMatch(value -> value >= 0));
        var hidden = game.session.spectatorView(SpectatorHandVisibility.HIDDEN);
        var decoded = new Gson().fromJson(new Gson().toJson(hidden), RiichiView.class);
        assertEquals(-1, decoded.viewerSeat());
        assertTrue(decoded.actions().isEmpty());
        assertTrue(decoded.seats().stream().flatMap(seat -> seat.hand().stream()).allMatch(value -> value == Tile.HIDDEN));
        assertEquals(permitted.wall(), decoded.wall());
        assertFalse(decoded.seats().get(dealer).river().isEmpty());
        assertEquals(permitted.seats().get(dealer).river(), decoded.seats().get(dealer).river());
    }

    @Test void reloadPreservesVoteAndExitDoesNotDiscardCompletedReplayQueue() {
        RiichiGame game = game(2, RiichiPreset.TENHOU_4, true, PlayerHandVisibility.SELF);
        RiichiSettlement.abort(game, "nine_terminals");
        assertFalse(game.session.pendingReplays().isEmpty());
        var replays = game.session.pendingReplays();
        game.session.requestExit(id(0));
        game = GameLifecycleTest.reloadMounted(game);
        assertTrue(game.openHands);
        assertTrue(game.session.answerExit(id(1), game.session.exitVote.id(), true));
        assertEquals(replays, game.session.pendingReplays());
        game.session.validate();
    }

    @Test void washizuProjectionShowsGlassTilesAndKeepsOpaqueTilesAtRightEnd() {
        RiichiGame game = game(4, RiichiPreset.WASHIZU, false, PlayerHandVisibility.SELF);
        int target = game.dealer;
        int other = (target + 1) % 4;
        var ownerView = game.view(id(target));
        var otherView = game.view(id(other));
        var spectatorView = game.spectatorView(SpectatorHandVisibility.HIDDEN);
        var ownerSeat = ownerView.seats().get(target);
        var otherSeat = otherView.seats().get(target);
        var spectatorSeat = spectatorView.seats().get(target);
        assertEquals(14, ownerSeat.hand().size());
        assertEquals(ownerSeat.drawn(), ownerSeat.hand().getLast());
        // With auto-sort on, glass tiles precede opaque tiles before the drawn tile.
        boolean seenOpaque = false;
        int previous = -1;
        for (int i = 0; i < 13; i++) {
            int tile = ownerSeat.hand().get(i);
            boolean glass = game.rules.glassTile(tile);
            if (!glass) seenOpaque = true;
            else assertFalse(seenOpaque, "Glass tile must precede opaque tiles");
            if (i > 0 && game.rules.glassTile(previous) == glass) {
                assertTrue(Tile.ORDER.compare(previous, tile) < 0);
            }
            previous = tile;
        }
        // Other players and hidden spectators see glass tiles in the same positions and HIDDEN for opaque tiles.
        for (var projected : java.util.List.of(otherSeat, spectatorSeat)) {
            assertEquals(ownerSeat.hand().size(), projected.hand().size());
            for (int i = 0; i < ownerSeat.hand().size(); i++) {
                int tile = ownerSeat.hand().get(i);
                assertEquals(game.rules.glassTile(tile) ? tile : Tile.HIDDEN, projected.hand().get(i));
            }
            assertEquals(game.rules.glassTile(ownerSeat.drawn()) ? ownerSeat.drawn() : Tile.HIDDEN, projected.drawn());
        }
        var counts = VisibleTiles.counts(otherView);
        var expectedCounts = new int[34];
        for (int seat = 0; seat < 4; seat++) {
            for (int tile : otherView.seats().get(seat).hand()) if (tile >= 0) expectedCounts[Tile.kind(tile)]++;
        }
        for (int tile : otherView.wall()) if (tile >= 0) expectedCounts[Tile.kind(tile)]++;
        assertArrayEquals(expectedCounts, counts);
        // Turning auto-sort off preserves the glass-then-opaque order and manual reorders match for every viewer.
        assertTrue(game.configureAutoPlay(id(target), game.decision(), RiichiAutoPlay.Option.SORT, false));
        int moved = ownerSeat.hand().getLast();
        int anchor = ownerSeat.hand().getFirst();
        assertTrue(game.reorderHand(id(target), game.decision(), moved, anchor, false));
        var manualOwner = game.view(id(target)).seats().get(target);
        var manualOther = game.view(id(other)).seats().get(target);
        var manualSpectator = game.spectatorView(SpectatorHandVisibility.HIDDEN).seats().get(target);
        assertEquals(moved, manualOwner.hand().getFirst());
        assertEquals(moved, manualOwner.drawn());
        assertEquals(Tile.ABSENT, manualOther.drawn());
        assertEquals(Tile.ABSENT, manualSpectator.drawn());
        for (int i = 0; i < manualOwner.hand().size(); i++) {
            int tile = manualOwner.hand().get(i);
            assertEquals(game.rules.glassTile(tile) ? tile : Tile.HIDDEN, manualOther.hand().get(i));
        }
        assertTrue(game.reorderHand(id(target), game.decision(), moved, manualOwner.hand().getLast(), true));
        int expectedOtherDrawn = game.rules.glassTile(moved) ? moved : Tile.HIDDEN;
        assertEquals(moved, game.view(id(target)).seats().get(target).drawn());
        assertEquals(expectedOtherDrawn, game.view(id(other)).seats().get(target).drawn());
        assertEquals(expectedOtherDrawn, game.spectatorView(SpectatorHandVisibility.HIDDEN).seats().get(target).drawn());
    }

    @Test void strictJsonFillsMissingRiichiRuleOptionsWithPresetDefaults() {
        var json = new Gson();
        for (var preset : java.util.List.of(RiichiPreset.TENHOU_4, RiichiPreset.WASHIZU)) {
            var expected = preset.config();
            var tree = com.google.gson.JsonParser.parseString(json.toJson(expected)).getAsJsonObject();
            var settings = tree.getAsJsonObject("settings");
            settings.remove(RiichiRuleOption.WASHIZU_HANCHAN.name());
            settings.remove(RiichiRuleOption.WASHIZU_CHALLENGER_STAKE.name());
            settings.remove(RiichiRuleOption.WASHIZU_DEFENDER_STAKE.name());
            assertEquals(expected, StrictJson.decode(tree.toString(), RiichiRules.class, 262_144));
        }
        var session = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 77);
        var saved = com.google.gson.JsonParser.parseString(TableSessionCodec.save(session)).getAsJsonObject();
        var state = saved.getAsJsonObject("state");
        state.remove("washizuSeries");
        var settings = state.getAsJsonObject("rules").getAsJsonObject("settings");
        settings.remove(RiichiRuleOption.WASHIZU_HANCHAN.name());
        settings.remove(RiichiRuleOption.WASHIZU_CHALLENGER_STAKE.name());
        settings.remove(RiichiRuleOption.WASHIZU_DEFENDER_STAKE.name());
        var restored = (RiichiSession) TableSessionCodec.restore(saved.toString());
        assertEquals(session.rules(), restored.rules());
        assertNull(restored.washizuSeries());
    }
}
