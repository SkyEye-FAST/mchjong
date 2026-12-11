package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BotScenarioTest {
    @Test void companionsCanOpenAHandAndLeaveAResumableMatchInEachVariant() {
        var tableId = new UUID(0, 1);
        var owner = new UUID(0, 2);
        var companion = new UUID(0, 3);
        var companionsOnly = new WorldPolicy(true, false, true, 5000, true, false, true, true, null);
        var noCompanions = new WorldPolicy(true, false, true, 5000, true, true, false, true, null);
        for (var variant : MahjongVariant.values()) {
            String name = variant.name();
            var lobby = VariantDefinitions.createDebugSession(tableId, 42, variant, null);
            lobby.configureWorld(companionsOnly);
            if (!lobby.allowsCompanionPlayers()) continue;
            assertTrue(lobby.join(owner, "Owner", 1), name);
            assertTrue(lobby.join(new UUID(0, 4), "Guest 1", 2), name);
            assertTrue(lobby.join(new UUID(0, 5), "Guest 2", 3), name);
            assertTrue(lobby.joinEntityBot(owner, companion, "Maid", 0), name);
            lobby.configureWorld(noCompanions);
            assertFalse(lobby.occupied(0), name);
            assertFalse(lobby.joinEntityBot(owner, companion, "Maid", 0), name);
            lobby.configureWorld(companionsOnly);
            assertTrue(lobby.joinEntityBot(owner, companion, "Maid", 0), name);

            var room = VariantDefinitions.createDebugSession(tableId, 42, variant, null);
            room.configureWorld(companionsOnly);
            room.configureEquipment(true, room.requiredTiles());
            assertTrue(room.startSeatedMatch(lobby), name);
            assertTrue(room.entityBot(companion), name);
            long opening = room.matchDecision();
            for (int tick = 0; tick < 40 && room.matchDecision() == opening; tick++) room.tick();
            assertTrue(room.matchDecision() > opening, name + " companion did not shuffle");
            assertTrue(TableSessionCodec.restore(TableSessionCodec.save(room)).entityBot(companion), name);

            room.leaveEntityBot(companion);
            var restored = TableSessionCodec.restore(TableSessionCodec.save(room));
            assertEquals(-1, restored.seatOf(companion), name);
            assertTrue(restored.trainingSeat(0), name);
        }
    }

    @Test void debugStartPreservesMountedSeatsAndRigsTheHostHand() {
        for (boolean manual : new boolean[]{false, true}) {
            var tableId = new UUID(0, 1);
            var owner = new UUID(0, 2);
            var guest = new UUID(0, 3);
            var companion = new UUID(0, 4);
            var previous = new RiichiSession(tableId, RiichiPreset.MAHJONG_SOUL_4, 42);
            assertTrue(previous.join(owner, "Owner", 2));
            assertTrue(previous.join(guest, "Guest", 0));
            assertTrue(previous.joinEntityBot(owner, companion, "Maid", 3));

            var room = new RiichiSession(tableId, RiichiPreset.MAHJONG_SOUL_4, 42);
            var debug = new TableDebugSettings();
            debug.autoplay = true;
            debug.unattended = true;
            debug.paceMillis = 50;
            room.configureDebug(debug);
            room.configureEquipment(manual, Tile.set(false, room.rules().redFives()));
            assertTrue(room.queueRig(RiichiRig.YAKUMAN));
            assertTrue(room.startSeatedMatch(previous));
            assertEquals(2, room.host());
            assertEquals(2, room.seatOf(owner));
            assertEquals(0, room.seatOf(guest));
            assertEquals(3, room.seatOf(companion));
            assertTrue(room.entityBot(companion));
            assertTrue(room.trainingSeat(1));
            assertTrue(room.participants().stream().allMatch(TableParticipant::ready));

            // The server can finish the hand without either player mounted or responding.
            room.synchronizeSeats(java.util.Map.of(companion, 3));
            var game = room.game();
            for (int tick = 0; tick < 180 && game.wins.isEmpty(); tick++) room.tick();
            assertEquals(1, game.wins.size());
            assertEquals(2, game.wins.getFirst().seat());
            assertTrue(game.wins.getFirst().score().yakuman() > 0);
            var replay = room.pendingReplays().getFirst();
            ReplayCodec.validate(replay);
            var recorded = replay.payload(RiichiReplay.class).hands().getFirst();
            assertTrue(recorded.initialHands().stream().flatMap(List::stream).allMatch(recorded.wall().tiles()::contains));
        }
    }

    @Test void preparedWallsProduceTheirAdvertisedResultsThroughBothDealingPaths() {
        for (var scenario : RiichiRig.values()) for (boolean manual : new boolean[]{false, true}) {
            for (int offset = 0; offset < 4; offset++) {
                var reds = RedFives.values()[offset % RedFives.values().length];
                var rules = RiichiPreset.MAHJONG_SOUL_4.config().with(RiichiRuleOption.RED_FIVES, reds.ordinal());
                var room = new RiichiSession(new UUID(0, 1), rules, 42);
                var debug = new TableDebugSettings();
                debug.paceMillis = 50;
                room.configureDebug(debug);
                room.configureEquipment(manual, Tile.set(false, reds));
                if (offset == 0) {
                    assertTrue(room.queueRig(scenario));
                    assertTrue(room.startBotMatch());
                } else {
                    debug.autoplay = true;
                    assertTrue(room.join(new UUID(0, 2), "Player", 0));
                    for (int seat = 1; seat < 4; seat++) room.setBot(seat, BotDifficulty.EASY);
                    room.seating.positioned(4);
                    room.startMatch();
                    var game = room.game();
                    game.dealer = 4 - offset;
                    game.round = offset % 3 * 4;
                    assertTrue(room.queueRig(scenario));
                    game.startHand();
                }
                var game = room.game();
                String context = scenario + ", ordinary table " + manual + ", dealer offset " + offset;
                boolean pon = false;
                for (int tick = 0; tick < 180 && game.wins.isEmpty(); tick++) {
                    room.tick();
                    pon |= game.players[0].melds.stream().anyMatch(meld -> meld.type() == Meld.Type.TRIPLET);
                    for (int seat = 1; seat < 4; seat++) {
                        var other = game.players[seat];
                        assertTrue(other.melds.isEmpty(), context);
                        if (other.hand.size() == 13)
                            assertTrue(RiichiHandAnalyzer.waits(other.hand, List.of()).isEmpty(), context);
                        if (game.phase() == RiichiGame.Phase.REACTION && game.lastFrom == 0 && game.pending == null)
                            assertTrue(game.actions(seat).isEmpty(), context);
                    }
                }
                assertNull(room.pendingRig(), context);
                assertEquals(1, game.wins.size(), context);
                var win = game.wins.getFirst();
                var target = game.players[0];
                assertEquals(0, win.seat(), context);
                switch (scenario) {
                    case RIICHI_TSUMO -> {
                        assertEquals(-1, win.from(), context);
                        assertTrue(target.riichi && target.river.size() == 1, context);
                        assertNotNull(ScoreAnnouncements.limit(win.score(), offset == 0), context);
                    }
                    case RON -> assertTrue(win.from() >= 0 && target.riichi, context);
                    case PON_KAN -> {
                        assertTrue(pon, context);
                        assertTrue(target.melds.stream().anyMatch(meld -> meld.type() == Meld.Type.ADDED_QUAD), context);
                    }
                    case YAKUMAN -> assertTrue(win.from() < 0 && win.score().yakuman() > 0
                        && target.melds.isEmpty(), context);
                }
            }
        }
    }

    private static RiichiAction choose(RiichiGame game) {
        var view = game.view(game.players[0].member.id);
        return view.actions().get(TrainingBot.choose(view, BotDifficulty.HARD));
    }

    private static RiichiGame deadTenpai() {
        var game = TrainingBotTest.hand("123456789m45p11z2z");
        game.wall.cursor = game.wall.liveEnd;
        game.players[0].river.add(new RiichiDiscard(Tile.id(16, 0, false), false, false, false));
        for (int seat = 1; seat < 4; seat++) {
            game.players[seat].riichi = true;
            game.players[seat].river.add(new RiichiDiscard(Tile.id(0, seat, false), false, false, false));
            game.players[seat].river.add(new RiichiDiscard(Tile.id(Tile.SOUTH, seat, false), false, false, false));
            game.players[seat].river.add(new RiichiDiscard(Tile.id(16, seat, false), false, false, false));
        }
        for (int kind : new int[]{11, 14}) for (int copy = 0; copy < 4; copy++)
            game.players[1].river.add(new RiichiDiscard(Tile.id(kind, copy, false), false, false, false));
        return game;
    }

    @Test void lastDiscardKeepsDeadFormalTenpaiAmongEquallySafeTiles() {
        var game = deadTenpai();
        var chosen = choose(game);
        assertEquals(Tile.SOUTH, Tile.kind(chosen.tiles().getFirst()), "Dead waits still receive noten payments");
        game.players[0].hand.remove(chosen.tiles().getFirst());
        assertTrue(LegalActions.formalTenpai(game, 0));
        RiichiSettlement.exhaustive(game);
        assertEquals(3000, game.deltas.getFirst());
    }

    @Test void formalTenpaiDoesNotBuyExtraRiskOrOverrideAnEarlierTurn() {
        var risky = deadTenpai();
        for (int seat = 1; seat < 4; seat++)
            risky.players[seat].river.removeIf(d -> Tile.kind(d.tile()) == Tile.SOUTH);
        assertNotEquals(Tile.SOUTH, Tile.kind(choose(risky).tiles().getFirst()));

        var earlier = deadTenpai();
        earlier.wall.cursor--;
        assertNotEquals(Tile.SOUTH, Tile.kind(choose(earlier).tiles().getFirst()));
    }

    @Test void anotherNagashiReplacesNotenPayments() {
        var game = deadTenpai();
        game.players[3].river.removeIf(d -> !Tile.terminalOrHonor(Tile.kind(d.tile())));
        assertNotEquals(Tile.SOUTH, Tile.kind(choose(game).tiles().getFirst()));
    }

    @Test void lastDiscardPreservesNagashiInsteadOfFutureHandValue() {
        var game = TrainingBotTest.hand("123456789m45p11z2p");
        game.wall.cursor = game.wall.liveEnd;
        game.players[0].river.add(new RiichiDiscard(Tile.id(Tile.SOUTH, 0, false), false, false, false));
        var chosen = choose(game);
        assertTrue(Tile.terminalOrHonor(Tile.kind(chosen.tiles().getFirst())));
        game.players[0].hand.remove(chosen.tiles().getFirst());
        game.players[0].river.add(new RiichiDiscard(chosen.tiles().getFirst(), false, false, false));
        RiichiSettlement.exhaustive(game);
        assertEquals("nagashi", game.result);
        assertEquals(12000, game.deltas.getFirst());

        var disabled = TrainingBotTest.hand("123456789m45p11z2p",
            RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.NAGASHI_MANGAN, 0));
        disabled.wall.cursor = disabled.wall.liveEnd;
        assertEquals(Tile.parseKind("2p"), Tile.kind(choose(disabled).tiles().getFirst()));
    }

    @Test void sanmaLastDiscardKeepsFormalTenpai() {
        var game = TrainingBotTest.hand("123456789p45s11z2z", RiichiPreset.MAHJONG_SOUL_3.config());
        game.wall = new Wall(game.rules, 24, 0);
        game.wall.cursor = game.wall.liveEnd;
        game.players[0].river.add(new RiichiDiscard(Tile.id(25, 0, false), false, false, false));
        for (int seat = 1; seat < 3; seat++) {
            game.players[seat].riichi = true;
            for (int kind : new int[]{9, Tile.SOUTH, 25})
                game.players[seat].river.add(new RiichiDiscard(Tile.id(kind, seat, false), false, false, false));
        }
        for (int kind : new int[]{20, 23}) for (int copy = 0; copy < 4; copy++)
            game.players[1].river.add(new RiichiDiscard(Tile.id(kind, copy, false), false, false, false));
        var chosen = choose(game);
        assertEquals(Tile.SOUTH, Tile.kind(chosen.tiles().getFirst()));
        game.players[0].hand.remove(chosen.tiles().getFirst());
        RiichiSettlement.exhaustive(game);
        assertEquals(2000, game.deltas.getFirst());
    }

    @Test void fourFixedMeldsOnlyPermitSingleTilePairWaits() {
        var game = TrainingBotTest.hand("123456789m1123z4z");
        game.players[1].melds.addAll(List.of(TestHands.meld(Meld.Type.SEQUENCE, "123p"),
            TestHands.meld(Meld.Type.SEQUENCE, "456p"), TestHands.meld(Meld.Type.SEQUENCE, "123s"),
            TestHands.meld(Meld.Type.SEQUENCE, "456s")));
        game.players[1].hand.add(Tile.id(15, 0, false));
        for (int copy = 1; copy < 4; copy++)
            game.players[2].river.add(new RiichiDiscard(Tile.id(0, copy, false), false, false, false));
        var defence = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        assertEquals(0, defence.riskAgainst(1, 0), "All four visible copies exclude a tanki wait");
        assertEquals(defence.riskAgainst(1, 25), defence.riskAgainst(1, Tile.WEST), 1e-9,
            "A numbered tile has no additional sequence wait after four fixed melds");
        assertTrue(defence.riskAgainst(3, 0) > 0, "A concealed opponent can still complete kokushi");
        game.players[1].melds.removeLast();
        var threeMelds = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        assertTrue(threeMelds.riskAgainst(1, 0) > 0, "Three fixed melds still allow a sequence wait");
    }

    @Test void fourExposedTripletsGuaranteeToitoiValue() {
        var game = TrainingBotTest.hand("123456789m1123z4z");
        game.players[1].melds.addAll(List.of(TestHands.meld(Meld.Type.TRIPLET, "111p"),
            TestHands.meld(Meld.Type.TRIPLET, "222p"), TestHands.meld(Meld.Type.TRIPLET, "333s"),
            TestHands.meld(Meld.Type.TRIPLET, "444s")));
        game.players[1].hand.add(Tile.id(15, 0, false));
        game.wall.tiles.set(game.wall.dora.get(0), Tile.id(Tile.WEST, 3, false));
        var defence = new BotAnalysis(game.view(game.players[0].member.id), BotDifficulty.HARD).defence;
        assertTrue(defence.threats.getFirst().getValue() >= 2000, "A winning four-pon hand has at least two yaku han");
    }
}
