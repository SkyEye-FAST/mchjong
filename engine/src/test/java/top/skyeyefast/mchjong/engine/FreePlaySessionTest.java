package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.FreePlayAction.ProposalType.*;
import static top.skyeyefast.mchjong.engine.FreePlayAction.Type.*;

class FreePlaySessionTest {
    private static final UUID TABLE = new UUID(9, 1);

    private static UUID player(int index) { return new UUID(10, index + 1); }

    private static FreePlaySession startedSession(String profileId, boolean manual, long seed) {
        var profile = VariantDefinitions.freePlayProfile(profileId).orElseThrow();
        var session = new FreePlaySession(TABLE, seed);
        var debug = new TableDebugSettings();
        debug.seed = seed;
        session.configureDebug(debug);
        assertTrue(session.join(player(0), "East", 0));
        if (!session.profile().id().equals(profileId)) {
            assertTrue(session.configureRules(player(0), session.decision(), new FreePlayRules(profileId)));
        }
        for (int seat = 1; seat < profile.seats(); seat++) {
            assertTrue(session.join(player(seat), "Seat " + seat, seat));
        }
        assertTrue(session.configureEquipment(manual, session.requiredTiles()));
        session.seating.positioned(profile.seats());
        for (int seat = 0; seat < profile.seats(); seat++) {
            session.participants[seat].ready = true;
        }
        session.startMatch();
        var mounts = new java.util.HashMap<UUID, Integer>();
        for (int seat = 0; seat < profile.seats(); seat++) mounts.put(player(seat), seat);
        session.synchronizeSeats(mounts);
        return session;
    }

    private static boolean act(FreePlaySession session, int seat, FreePlayAction action) {
        return act(session, seat, session.view(player(seat)).table().sequence(), action);
    }

    private static boolean act(FreePlaySession session, int seat, long sequence, FreePlayAction action) {
        return session.act(player(seat), session.tableId(), session.incarnation(), sequence, action);
    }

    private static void assertEveryTileInExactlyOneLocation(FreePlaySession session) {
        var state = session.save().table();
        assertNotNull(state);
        int n = session.requiredTiles().size();
        var seen = new HashSet<Integer>(n);
        for (int idx : state.loose()) assertTrue(seen.add(idx), "Duplicate loose tile " + idx);
        for (var slot : state.wall()) {
            if (slot.tile() >= 0) assertTrue(seen.add(slot.tile()), "Duplicate wall tile " + slot.tile());
        }
        for (var seat : state.seats()) {
            for (var h : seat.hand()) assertTrue(seen.add(h.index()), "Duplicate hand tile " + h.index());
            for (var r : seat.river()) assertTrue(seen.add(r.index()), "Duplicate river tile " + r.index());
            for (var m : seat.melds()) {
                for (var t : m.tiles()) assertTrue(seen.add(t.index()), "Duplicate meld tile " + t.index());
            }
            for (int f : seat.flowers()) assertTrue(seen.add(f), "Duplicate flower tile " + f);
        }
        assertEquals(n, seen.size());
        for (int idx = 0; idx < n; idx++) assertTrue(seen.contains(idx), "Missing tile " + idx);
    }

    @Test void builtInProfilesReflectVariantPresets() {
        var profiles = VariantDefinitions.freePlayProfiles();
        assertFalse(profiles.isEmpty());
        assertEquals("riichi/mahjong_soul_4", profiles.get(0).id());
        assertFalse(VariantDefinitions.keepsRecords(FreePlayDefinition.FREE_PLAY));

        var sanma = VariantDefinitions.freePlayProfile("riichi/mahjong_soul_3").orElseThrow();
        assertEquals(MahjongVariant.RIICHI, sanma.variant());
        assertEquals(3, sanma.seats());
        assertEquals(3, sanma.tileSets().size());
        assertEquals(108, sanma.tileSets().get(0).tiles().size());
        assertEquals(2, sanma.dice());
        assertEquals(13, sanma.handSize());
        assertEquals(PaymentMedium.POINT_STICKS, sanma.medium());
        assertEquals(35000, sanma.startingBalance());
        assertTrue(sanma.closedKanEndsDown());
        assertInstanceOf(RiichiRules.class, sanma.tileSets().get(0).rules());

        var taiwanPocket = VariantDefinitions.freePlayProfile("taiwan/pocket_common").orElseThrow();
        assertEquals(MahjongVariant.TAIWAN, taiwanPocket.variant());
        assertEquals(4, taiwanPocket.seats());
        assertEquals(144, taiwanPocket.tileSets().get(0).tiles().size());
        assertEquals(3, taiwanPocket.dice());
        assertEquals(16, taiwanPocket.handSize());
        assertEquals(PaymentMedium.SCORING_CARDS, taiwanPocket.medium());
        assertFalse(taiwanPocket.closedKanEndsDown());
        assertInstanceOf(TaiwanGameState.Rules.class, taiwanPocket.tileSets().get(0).rules());

        var taiwanSouthern = VariantDefinitions.freePlayProfile("taiwan/southern_common").orElseThrow();
        assertEquals(136, taiwanSouthern.tileSets().get(0).tiles().size());
        assertEquals(3, taiwanSouthern.dice());
        assertEquals(16, taiwanSouthern.handSize());

        var sichuan = VariantDefinitions.freePlayProfile("sichuan/sbr_2025").orElseThrow();
        assertEquals(MahjongVariant.SICHUAN, sichuan.variant());
        assertEquals(4, sichuan.seats());
        assertEquals(108, sichuan.tileSets().get(0).tiles().size());
        assertEquals(2, sichuan.dice());
        assertEquals(13, sichuan.handSize());
        assertEquals(PaymentMedium.SCORING_CARDS, sichuan.medium());
        assertFalse(sichuan.closedKanEndsDown());
        assertInstanceOf(SichuanRules.class, sichuan.tileSets().get(0).rules());

        // Seat-count switch rejects when seat 3 is occupied, and advancements stay ineligible.
        var lobby = new FreePlaySession(TABLE, 7L);
        var events = new ArrayList<AdvancementFacts.Event>();
        AdvancementFacts.observe(lobby, events::add, failure -> fail(failure));
        assertFalse(AdvancementFacts.eligible(lobby));
        assertFalse(lobby.allowsBots());
        assertFalse(lobby.allowsCompanionPlayers());
        assertTrue(lobby.join(player(0), "Host", 0));
        assertFalse(lobby.configureClock(player(0), TimeControl.DEFAULT));
        assertTrue(lobby.join(player(3), "North", 3));
        assertFalse(lobby.configureRules(player(0), lobby.decision(), new FreePlayRules("riichi/mahjong_soul_3")));
        lobby.unseat(player(3));
        assertTrue(lobby.configureRules(player(0), lobby.decision(), new FreePlayRules("riichi/mahjong_soul_3")));
        assertEquals(3, lobby.capacity());
        assertEquals(108, lobby.requiredTiles().size());
        assertEquals(PaymentMedium.POINT_STICKS, lobby.paymentMedium());
        assertEquals(PaymentMedium.POINT_STICKS, lobby.roomView(player(0)).paymentMedium());
        assertEquals(35000, lobby.startingPaymentBalance());
        assertEquals(35000, PaymentMedium.POINT_STICKS.displayScore(35000));
        assertEquals(0, PaymentMedium.SCORING_CARDS.displayScore(500));
        assertEquals(-80, PaymentMedium.SCORING_CARDS.displayScore(420));
        assertTrue(events.isEmpty());
    }

    @Test void visibilityHidesConcealedTilesAndExposesRevealedOrFlippedTiles() {
        var session = startedSession("riichi/mahjong_soul_4", true, 101L);
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(session, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(OPEN_WALL, 1, 3)));
        assertTrue(act(session, 0, new FreePlayAction(DEAL)));

        // Seat 0 forms a Riichi concealed kan (ends down, middle face up).
        var ownBefore = session.view(player(0)).table();
        var kanIndices = ownBefore.seats().get(0).hand().subList(0, 4).stream()
            .map(FreePlayView.HandTile::index).toList();
        assertTrue(act(session, 0, new FreePlayAction(CONCEALED_KAN, kanIndices)));

        // Flip one occupied wall slot face up.
        int headSlot = session.view(player(0)).table().headSlot();
        assertTrue(act(session, 0, new FreePlayAction(FLIP, headSlot)));

        var seat0View = session.view(player(0)).table();
        var seat1View = session.view(player(1)).table();
        var spectatorView = session.view(null).table();

        // Flipped wall tile is visible to everyone; other occupied wall slots remain hidden.
        int flippedIdentity = seat0View.wall().get(headSlot);
        assertTrue(flippedIdentity >= 0);
        assertEquals(flippedIdentity, seat1View.wall().get(headSlot));
        assertEquals(flippedIdentity, spectatorView.wall().get(headSlot));
        int tailSlot = seat0View.tailSlot();
        assertEquals(Tile.HIDDEN, seat0View.wall().get(tailSlot));
        assertEquals(Tile.HIDDEN, spectatorView.wall().get(tailSlot));

        // Seat 0 sees its own hand and all 4 concealed kan tiles; seat 1 and spectator see only hand counts and middle kan tiles.
        assertEquals(9, seat0View.seats().get(0).hand().size());
        assertEquals(9, seat1View.seats().get(0).handCount());
        assertTrue(seat1View.seats().get(0).hand().isEmpty());
        assertTrue(spectatorView.seats().get(0).hand().isEmpty());
        assertEquals(13, spectatorView.seats().get(1).handCount());
        assertTrue(spectatorView.seats().get(1).hand().isEmpty());

        var ownerKan = seat0View.seats().get(0).melds().get(0).tiles();
        var otherKan = seat1View.seats().get(0).melds().get(0).tiles();
        var specKan = spectatorView.seats().get(0).melds().get(0).tiles();
        assertFalse(ownerKan.get(0).faceUp());
        assertTrue(ownerKan.get(1).faceUp());
        assertTrue(ownerKan.get(2).faceUp());
        assertFalse(ownerKan.get(3).faceUp());
        assertTrue(ownerKan.get(0).index() >= 0 && ownerKan.get(0).tile() >= 0);
        for (var hiddenView : List.of(otherKan, specKan)) {
            assertEquals(-1, hiddenView.get(0).index());
            assertEquals(Tile.HIDDEN, hiddenView.get(0).tile());
            assertTrue(hiddenView.get(1).index() >= 0 && hiddenView.get(1).tile() >= 0);
            assertTrue(hiddenView.get(2).index() >= 0 && hiddenView.get(2).tile() >= 0);
            assertEquals(-1, hiddenView.get(3).index());
            assertEquals(Tile.HIDDEN, hiddenView.get(3).tile());
        }

        // Revealing seat 0's hand exposes both its hand and its face-down kan tiles to everyone.
        assertTrue(act(session, 0, new FreePlayAction(REVEAL, 1)));
        var revealedForOther = session.view(player(1)).table().seats().get(0);
        var revealedForSpectator = session.view(null).table().seats().get(0);
        assertEquals(9, revealedForOther.hand().size());
        assertEquals(9, revealedForSpectator.hand().size());
        assertEquals(ownerKan.get(0).index(), revealedForOther.melds().get(0).tiles().get(0).index());
        assertEquals(ownerKan.get(0).tile(), revealedForSpectator.melds().get(0).tiles().get(0).tile());
    }

    @Test void ordinaryTableSequenceKeepsEveryTileAccountedFor() {
        var session = startedSession("mcr/standard", true, 202L);
        assertEquals(144, session.view(player(0)).table().looseCount());
        assertEveryTileInExactlyOneLocation(session);

        // Build before shuffle is rejected.
        assertFalse(act(session, 0, new FreePlayAction(BUILD_WALL, 0)));
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(session, side, new FreePlayAction(BUILD_WALL, side)));
        assertEveryTileInExactlyOneLocation(session);

        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(OPEN_WALL, 2, 5)));
        assertTrue(act(session, 0, new FreePlayAction(DEAL)));
        assertEveryTileInExactlyOneLocation(session);

        var afterDeal = session.view(player(0)).table();
        for (int seat = 0; seat < 4; seat++) assertEquals(13, afterDeal.seats().get(seat).handCount());
        assertEquals(144 - 52, afterDeal.wall().stream().filter(t -> t != Tile.ABSENT).count());

        // Draw from head, discard sideways, take discard by seat 1, meld with source seat, add to meld.
        assertTrue(act(session, 0, new FreePlayAction(DRAW)));
        int discarded = session.view(player(0)).table().seats().get(0).hand().get(0).index();
        assertTrue(act(session, 0, new FreePlayAction(DISCARD, discarded, 1)));
        assertEquals(discarded, session.view(player(1)).table().lastDiscard());
        assertFalse(act(session, 0, new FreePlayAction(TAKE_DISCARD, discarded)));
        assertTrue(act(session, 1, new FreePlayAction(TAKE_DISCARD, discarded)));
        assertEquals(-1, session.view(player(1)).table().lastDiscard());

        var seat1Hand = session.view(player(1)).table().seats().get(1).hand();
        var taken = seat1Hand.get(seat1Hand.size() - 1);
        assertEquals(discarded, taken.index());
        assertEquals(0, taken.sourceSeat());

        assertTrue(act(session, 1, new FreePlayAction(MELD, seat1Hand.get(0).index(), seat1Hand.get(1).index(), discarded)));
        var meld = session.view(player(1)).table().seats().get(1).melds().get(0).tiles();
        assertEquals(3, meld.size());
        assertEquals(0, meld.get(2).sourceSeat());
        int addedTile = session.view(player(1)).table().seats().get(1).hand().get(0).index();
        assertTrue(act(session, 1, new FreePlayAction(ADD_TO_MELD, addedTile, 0)));
        assertTrue(session.view(player(1)).table().seats().get(1).melds().get(0).tiles().get(3).added());
        assertEveryTileInExactlyOneLocation(session);

        // Concealed kan (MCR -> all 4 face down).
        var kanTiles = session.view(player(2)).table().seats().get(2).hand().subList(0, 4).stream()
            .map(FreePlayView.HandTile::index).toList();
        assertTrue(act(session, 2, new FreePlayAction(CONCEALED_KAN, kanTiles)));
        var mcrKanForOther = session.view(player(0)).table().seats().get(2).melds().get(0).tiles();
        assertTrue(mcrKanForOther.stream().allMatch(t -> t.index() == -1 && t.tile() == Tile.HIDDEN && !t.faceUp()));

        // Draw from tail verifies upper slot (layer 0) taken before lower slot (layer 1).
        int tailBefore = session.view(player(0)).table().tailSlot();
        assertEquals(FreePlayWallLayout.UPPER, FreePlayWallLayout.layerOfSlot(tailBefore));
        assertTrue(act(session, 0, new FreePlayAction(DRAW_TAIL)));
        int tailAfter = session.view(player(0)).table().tailSlot();
        assertEquals(tailBefore + 1, tailAfter);
        assertEquals(FreePlayWallLayout.LOWER, FreePlayWallLayout.layerOfSlot(tailAfter));
        assertTrue(act(session, 0, new FreePlayAction(DRAW_TAIL)));

        // Draw until seat 3 holds a flower tile, then place it into the flower area.
        int flowerIndex = -1;
        while (flowerIndex < 0) {
            for (var tile : session.view(player(3)).table().seats().get(3).hand()) {
                if (Tile.isFlower(tile.tile())) { flowerIndex = tile.index(); break; }
            }
            if (flowerIndex < 0) assertTrue(act(session, 3, new FreePlayAction(DRAW)));
        }
        assertTrue(act(session, 3, new FreePlayAction(FLOWER, flowerIndex)));
        assertEquals(1, session.view(player(3)).table().seats().get(3).flowers().size());
        assertEveryTileInExactlyOneLocation(session);

        // Update markers, then collect via proposal (all other seated humans agree) and verify markers survive.
        assertTrue(act(session, 0, new FreePlayAction(SET_DEALER, 2)));
        assertTrue(act(session, 0, new FreePlayAction(NEXT_ROUND_WIND)));
        assertTrue(act(session, 0, new FreePlayAction(REPEAT_COUNT, 1)));
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, COLLECT.ordinal())));
        int proposalId = session.view(player(0)).table().proposal().id();
        assertTrue(act(session, 1, new FreePlayAction(ANSWER, proposalId, 1)));
        assertTrue(act(session, 2, new FreePlayAction(ANSWER, proposalId, 1)));
        assertTrue(act(session, 3, new FreePlayAction(ANSWER, proposalId, 1)));

        var collected = session.view(player(0)).table();
        assertEquals(144, collected.looseCount());
        assertFalse(collected.shuffled());
        assertFalse(collected.opened());
        assertEquals(0, collected.builtSides());
        assertEquals(new FreePlayView.Markers(2, 1, 1), collected.markers());
        assertEveryTileInExactlyOneLocation(session);
    }

    @Test void proposalsRequireAllOtherSeatedHumansAndCancelOnRefusalOrAction() {
        var session = startedSession("sichuan/sbr_2025", true, 303L);
        // No undo snapshot yet.
        assertFalse(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        // All loose -> collect rejected.
        assertFalse(act(session, 0, new FreePlayAction(PROPOSE, COLLECT.ordinal())));

        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        assertTrue(act(session, 0, new FreePlayAction(BUILD_WALL, 0)));
        assertEquals(1, session.view(player(0)).table().builtSides());

        // Refusal cancels an undo proposal.
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        int firstId = session.view(player(0)).table().proposal().id();
        assertEquals(List.of(1, 2, 3), session.view(player(0)).table().proposal().requiredVoters());
        assertTrue(act(session, 1, new FreePlayAction(ANSWER, firstId, 1)));
        assertTrue(act(session, 2, new FreePlayAction(ANSWER, firstId, 0)));
        assertNull(session.view(player(0)).table().proposal());
        assertEquals(1, session.view(player(0)).table().builtSides());

        // Any table action cancels an open proposal.
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        assertNotNull(session.view(player(0)).table().proposal());
        assertTrue(act(session, 1, new FreePlayAction(BUILD_WALL, 1)));
        assertNull(session.view(player(0)).table().proposal());
        assertEquals(0b0011, session.view(player(0)).table().builtSides());

        // Agreement from every other seated human restores the previous state and clears the one-step snapshot.
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        int undoId = session.view(player(0)).table().proposal().id();
        assertTrue(act(session, 1, new FreePlayAction(ANSWER, undoId, 1)));
        assertTrue(act(session, 2, new FreePlayAction(ANSWER, undoId, 1)));
        assertEquals(0b0011, session.view(player(0)).table().builtSides());
        assertTrue(act(session, 3, new FreePlayAction(ANSWER, undoId, 1)));
        assertEquals(0b0001, session.view(player(0)).table().builtSides());
        assertFalse(session.view(player(0)).table().canUndo());
        assertFalse(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));

        // Collect keeps a snapshot so an accidental collect can be undone; solo seated human applies at once.
        session.synchronizeSeats(Map.of(player(0), 0), Map.of(player(0), 0).keySet());
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, COLLECT.ordinal())));
        assertEquals(108, session.view(player(0)).table().looseCount());
        assertTrue(session.view(player(0)).table().canUndo());
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        assertEquals(0b0001, session.view(player(0)).table().builtSides());
        assertEveryTileInExactlyOneLocation(session);
    }

    @Test void automaticTableStartsBuiltWithDealWaitAndRepeatsOnCollect() {
        var session = startedSession("riichi/mahjong_soul_3", false, 404L);
        assertTrue(session.dealing());
        var initial = session.view(player(0)).table();
        assertEquals(0b111, initial.builtSides());
        assertTrue(initial.shuffled());
        assertEquals(0, initial.looseCount());
        assertEquals(TableSession.DEAL_TICKS, initial.dealWaitTicks());

        // Actions wait until the walls finish rising.
        assertFalse(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        for (int i = 0; i < TableSession.DEAL_TICKS; i++) session.tick();
        assertFalse(session.dealing());
        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        long beforeCentre = session.revision();
        session.updateHoldings(List.of(34000L, 35000L, 35000L), 1);
        assertEquals(beforeCentre + 1, session.revision());
        assertEquals(1, session.view(player(0)).table().centreSticks());
        assertEquals(List.of(34000L, 35000L, 35000L), CalculatorImports.points(session.view(player(0)).table()));

        // Collect on an automatic table rebuilds all sides and begins another deal wait.
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, COLLECT.ordinal())));
        int id = session.view(player(0)).table().proposal().id();
        assertTrue(act(session, 1, new FreePlayAction(ANSWER, id, 1)));
        assertTrue(act(session, 2, new FreePlayAction(ANSWER, id, 1)));
        assertTrue(session.dealing());
        var rebuilt = session.view(player(0)).table();
        assertEquals(0b111, rebuilt.builtSides());
        assertTrue(rebuilt.shuffled());
        assertEquals(0, rebuilt.looseCount());
        assertEquals(List.of(0, 0), rebuilt.dice());
    }

    @Test void saveAndRestoreMidHandRoundTripsAndRejectsInvalidSaves() {
        var session = startedSession("taiwan/pocket_common", true, 505L);
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(session, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(OPEN_WALL, 0, 2)));
        assertTrue(act(session, 0, new FreePlayAction(DEAL)));
        assertTrue(act(session, 0, new FreePlayAction(DRAW)));
        int discard = session.view(player(0)).table().seats().get(0).hand().get(0).index();
        assertTrue(act(session, 0, new FreePlayAction(DISCARD, discard, 0)));
        assertTrue(act(session, 1, new FreePlayAction(REVEAL, 1)));

        // Holdings affect paymentBalance and signals, and are not persisted.
        long revBefore = session.revision();
        assertThrows(IllegalArgumentException.class, () -> session.updateHoldings(List.of(520L, 480L, 500L, 500L), 1));
        session.updateHoldings(List.of(520L, 480L, 500L, 500L), 0);
        assertEquals(revBefore + 1, session.revision());
        session.updateHoldings(List.of(520L, 480L, 500L, 500L), 0);
        assertEquals(revBefore + 1, session.revision());
        assertEquals(520, session.paymentBalance(0));
        assertEquals(List.of(20L, -20L, 0L, 0L), session.signals().points());
        assertEquals(-1, session.signals().turn());
        assertEquals(List.of(20L, -20L, 0L, 0L), CalculatorImports.points(session.view(player(0)).table()));
        assertEquals(PaymentMedium.SCORING_CARDS, session.roomView(player(0)).paymentMedium());

        // Open a proposal to ensure neither snapshot nor proposal survives restore.
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        assertNotNull(session.view(player(0)).table().proposal());

        String encoded = TableSessionCodec.save(session);
        var restored = (FreePlaySession) TableSessionCodec.restore(encoded);
        var mounts = Map.of(player(0), 0, player(1), 1, player(2), 2, player(3), 3);
        restored.synchronizeSeats(mounts);

        assertEquals(session.save().table(), restored.save().table());
        assertNull(restored.view(player(0)).table().proposal());
        assertFalse(restored.view(player(0)).table().canUndo());
        assertTrue(restored.view(player(0)).table().holdings().isEmpty());
        assertEquals(500, restored.paymentBalance(0));
        assertEveryTileInExactlyOneLocation(restored);

        // Corrupting profile, flags, or replays makes restore fail.
        var unknownProfile = JsonParser.parseString(encoded).getAsJsonObject();
        unknownProfile.getAsJsonObject("state").addProperty("profile", "unknown/preset");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(unknownProfile.toString()));

        var unbuiltOpening = JsonParser.parseString(encoded).getAsJsonObject();
        unbuiltOpening.getAsJsonObject("state").getAsJsonObject("table").addProperty("builtSides", 3);
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(unbuiltOpening.toString()));

        var extraReplay = JsonParser.parseString(encoded).getAsJsonObject();
        extraReplay.getAsJsonObject("replays").addProperty("bogus", "value");
        assertThrows(IllegalArgumentException.class, () -> TableSessionCodec.restore(extraReplay.toString()));
    }

    @Test void riichiOnlineProfileStartsAndRestoresNonDefaultTileSet() {
        var profile = VariantDefinitions.freePlayProfile("riichi/mahjong_soul_4").orElseThrow();
        assertEquals(3, profile.tileSets().size());
        assertEquals(RedFives.THREE, ((RiichiRules) profile.tileSets().get(0).rules()).redFives());
        assertEquals(RedFives.FOUR, ((RiichiRules) profile.tileSets().get(1).rules()).redFives());
        assertEquals(RedFives.NONE, ((RiichiRules) profile.tileSets().get(2).rules()).redFives());

        var session = new FreePlaySession(TABLE, 606L, profile);
        for (int seat = 0; seat < profile.seats(); seat++) {
            assertTrue(session.join(player(seat), "Seat " + seat, seat));
        }
        assertFalse(session.configureTileSet(-1));
        assertFalse(session.configureTileSet(0));
        assertFalse(session.configureTileSet(3));
        assertTrue(session.configureTileSet(2));
        assertEquals(2, session.tileSet());
        assertEquals(profile.tileSets().get(2).tiles(), session.requiredTiles());
        assertTrue(session.requiredTiles().stream().noneMatch(Tile::red));
        assertTrue(session.configureEquipment(true, session.requiredTiles()));
        session.seating.positioned(profile.seats());
        for (int seat = 0; seat < profile.seats(); seat++) session.participants[seat].ready = true;
        session.startMatch();
        assertFalse(session.configureTileSet(0));
        assertEquals(2, session.view(player(0)).table().tileSet());
        assertEquals(2, FreePlayCodec.decodeSessionView(
            FreePlayCodec.encodeSessionView(session.view(player(0)))).table().tileSet());
        assertEveryTileInExactlyOneLocation(session);

        String encoded = TableSessionCodec.save(session);
        var restored = (FreePlaySession) TableSessionCodec.restore(encoded);
        assertEquals(2, restored.tileSet());
        assertEquals(profile.tileSets().get(2).tiles(), restored.requiredTiles());
        assertEquals(2, restored.view(player(0)).table().tileSet());
        assertEquals(session.save().table(), restored.save().table());
        assertEveryTileInExactlyOneLocation(restored);
    }

    @Test void staleSequenceRejectsTableAndProposalActionsButNotAnswers() {
        var session = startedSession("riichi/mahjong_soul_4", true, 707L);
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(session, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(OPEN_WALL, 0, 2)));
        assertTrue(act(session, 0, new FreePlayAction(DEAL)));

        long beforeDraw = session.view(player(0)).table().sequence();
        assertTrue(act(session, 0, beforeDraw, new FreePlayAction(DRAW)));
        long afterDraw = session.view(player(0)).table().sequence();
        assertEquals(beforeDraw + 1, afterDraw);
        int headAfterFirstDraw = session.view(player(0)).table().headSlot();

        // A second draw, marker update, or Undo proposal carrying the stale sequence is rejected.
        assertFalse(act(session, 1, beforeDraw, new FreePlayAction(DRAW)));
        assertEquals(13, session.view(player(1)).table().seats().get(1).handCount());
        assertEquals(headAfterFirstDraw, session.view(player(0)).table().headSlot());
        assertFalse(act(session, 1, beforeDraw, new FreePlayAction(NEXT_ROUND_WIND)));
        assertEquals(0, session.view(player(0)).table().markers().roundWind());
        assertFalse(act(session, 1, beforeDraw, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        assertNull(session.view(player(0)).table().proposal());

        // Proposing with the current sequence succeeds; ANSWER ignores the sequence and checks proposal id.
        assertTrue(act(session, 1, afterDraw, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        int proposalId = session.view(player(0)).table().proposal().id();
        assertTrue(act(session, 0, 0L, new FreePlayAction(ANSWER, proposalId, 1)));
        assertTrue(act(session, 2, beforeDraw, new FreePlayAction(ANSWER, proposalId, 1)));
        assertTrue(act(session, 3, afterDraw + 99, new FreePlayAction(ANSWER, proposalId, 1)));
        assertEquals(13, session.view(player(0)).table().seats().get(0).handCount());
        long afterUndo = session.view(player(0)).table().sequence();
        assertEquals(afterDraw + 1, afterUndo);

        // Action sequence survives save and restore.
        var restored = (FreePlaySession) TableSessionCodec.restore(TableSessionCodec.save(session));
        assertEquals(afterUndo, restored.view(null).table().sequence());
    }

    @Test void proposalDeadlineExpiresWhileTableIsPaused() {
        var session = startedSession("sichuan/sbr_2025", true, 808L);
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        assertTrue(act(session, 0, new FreePlayAction(BUILD_WALL, 0)));
        assertTrue(act(session, 0, new FreePlayAction(PROPOSE, UNDO.ordinal())));
        int proposalId = session.view(player(0)).table().proposal().id();

        // Everyone leaves their seats, pausing the table for the full 30-second proposal window.
        session.synchronizeSeats(Map.of(), Map.of(player(0), 0, player(1), 1, player(2), 2, player(3), 3).keySet());
        assertTrue(session.paused());
        for (int i = 0; i < ExitVote.DURATION_TICKS; i++) session.tick();

        var mounts = Map.of(player(0), 0, player(1), 1, player(2), 2, player(3), 3);
        session.synchronizeSeats(mounts);
        assertFalse(session.paused());
        assertNull(session.view(player(0)).table().proposal());
        assertFalse(act(session, 1, new FreePlayAction(ANSWER, proposalId, 1)));
        assertEquals(1, session.view(player(0)).table().builtSides());
    }

    @Test void northExposureAcceptedOnlyForThreePlayerRiichiProfile() {
        var sanma = startedSession("riichi/mahjong_soul_3", true, 909L);
        assertTrue(act(sanma, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 3; side++) assertTrue(act(sanma, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(sanma, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(sanma, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(sanma, 0, new FreePlayAction(OPEN_WALL, 0, 2)));
        assertTrue(act(sanma, 0, new FreePlayAction(DEAL)));

        int northIndex = -1, otherIndex = -1;
        while (northIndex < 0 || otherIndex < 0) {
            for (var tile : sanma.view(player(0)).table().seats().get(0).hand()) {
                if (Tile.kind(tile.tile()) == Tile.NORTH) northIndex = tile.index();
                else otherIndex = tile.index();
            }
            if (northIndex < 0 || otherIndex < 0) assertTrue(act(sanma, 0, new FreePlayAction(DRAW)));
        }
        assertFalse(act(sanma, 0, new FreePlayAction(FLOWER, otherIndex)));
        assertTrue(act(sanma, 0, new FreePlayAction(FLOWER, northIndex)));
        var sanmaView = sanma.view(player(0));
        var exposed = sanmaView.table().seats().get(0).flowers();
        assertEquals(1, exposed.size());
        assertEquals(Tile.NORTH, Tile.kind(exposed.get(0).tile()));
        assertEquals(sanmaView, FreePlayCodec.decodeSessionView(FreePlayCodec.encodeSessionView(sanmaView)));
        var restored = (FreePlaySession) TableSessionCodec.restore(TableSessionCodec.save(sanma));
        assertEquals(sanma.save().table(), restored.save().table());
        assertEveryTileInExactlyOneLocation(sanma);

        var fourPlayer = startedSession("riichi/mahjong_soul_4", true, 910L);
        assertTrue(act(fourPlayer, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(fourPlayer, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(fourPlayer, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(fourPlayer, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(fourPlayer, 0, new FreePlayAction(OPEN_WALL, 0, 2)));
        assertTrue(act(fourPlayer, 0, new FreePlayAction(DEAL)));

        int fourPlayerNorth = -1;
        while (fourPlayerNorth < 0) {
            for (var tile : fourPlayer.view(player(0)).table().seats().get(0).hand()) {
                if (Tile.kind(tile.tile()) == Tile.NORTH) { fourPlayerNorth = tile.index(); break; }
            }
            if (fourPlayerNorth < 0) assertTrue(act(fourPlayer, 0, new FreePlayAction(DRAW)));
        }
        assertFalse(act(fourPlayer, 0, new FreePlayAction(FLOWER, fourPlayerNorth)));
        assertTrue(fourPlayer.view(player(0)).table().seats().get(0).flowers().isEmpty());
    }

    @Test void addToMeldPreservesClaimedTileSourceSeat() {
        var session = startedSession("riichi/mahjong_soul_4", true, 1010L);
        assertTrue(act(session, 0, new FreePlayAction(SHUFFLE)));
        for (int side = 0; side < 4; side++) assertTrue(act(session, side, new FreePlayAction(BUILD_WALL, side)));
        assertTrue(act(session, 0, new FreePlayAction(PICK_UP_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(ROLL_DICE)));
        assertTrue(act(session, 0, new FreePlayAction(OPEN_WALL, 0, 2)));
        assertTrue(act(session, 0, new FreePlayAction(DEAL)));

        // Seat 0 forms a two-tile meld, then claims seat 2's discard and adds it to the meld.
        var seat0Hand = session.view(player(0)).table().seats().get(0).hand();
        assertTrue(act(session, 0, new FreePlayAction(MELD, seat0Hand.get(0).index(), seat0Hand.get(1).index())));

        assertTrue(act(session, 2, new FreePlayAction(DRAW)));
        int seat2Discard = session.view(player(2)).table().seats().get(2).hand().get(0).index();
        assertTrue(act(session, 2, new FreePlayAction(DISCARD, seat2Discard, 0)));
        assertTrue(act(session, 0, new FreePlayAction(TAKE_DISCARD, seat2Discard)));
        assertTrue(act(session, 0, new FreePlayAction(ADD_TO_MELD, seat2Discard, 0)));

        var addedMeldTile = session.view(player(0)).table().seats().get(0).melds().get(0).tiles().get(2);
        assertEquals(seat2Discard, addedMeldTile.index());
        assertEquals(2, addedMeldTile.sourceSeat());
        assertTrue(addedMeldTile.added());

        var restored = (FreePlaySession) TableSessionCodec.restore(TableSessionCodec.save(session));
        var restoredMeldTile = restored.view(player(0)).table().seats().get(0).melds().get(0).tiles().get(2);
        assertEquals(2, restoredMeldTile.sourceSeat());
        assertTrue(restoredMeldTile.added());
        assertEveryTileInExactlyOneLocation(restored);
    }
}
