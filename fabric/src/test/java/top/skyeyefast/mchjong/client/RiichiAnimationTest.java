package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiDiscard;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.TableGeometry;
import static org.junit.jupiter.api.Assertions.*;

class RiichiAnimationTest {
    private static final UUID TABLE = new UUID(10, 20);

    private static RiichiView.Seat seat(List<Integer> hand, int drawn, List<Meld> melds, List<RiichiDiscard> river, boolean riichi) {
        return new RiichiView.Seat(false, "Player", true, false, false, 25000, hand, drawn, melds, river, List.of(), riichi, false, false);
    }

    private static RiichiView playing(RiichiPreset preset) {
        var rules = preset.config();
        var wall = new ArrayList<>(Collections.nCopies(rules.sanma() ? 108 : 136, Tile.HIDDEN));
        for (int i = 0; i < rules.players() * 13 + 1; i++) wall.set(i, Tile.ABSENT);
        var seats = new ArrayList<RiichiView.Seat>();
        seats.add(seat(IntStream.range(0, 14).boxed().toList(), 13, List.of(), List.of(), false));
        for (int i = 1; i < rules.players(); i++) seats.add(seat(Collections.nCopies(13, Tile.HIDDEN), Tile.ABSENT, List.of(), List.of(), false));
        return new RiichiView(TABLE, 2, 2, 1, rules, RiichiView.Phase.TURN, 0, 0, 0, 0, 0, 0,
            wall.size() - rules.players() * 13 - 15, 12, wall, null, seats, List.of(new RiichiAction(RiichiAction.Type.DISCARD, 13)),
            List.of(), "playing", Collections.nCopies(rules.players(), 0), List.of(), List.of(),
            top.skyeyefast.mchjong.engine.TimeControl.DEFAULT, List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null, null, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
    }

    private static RiichiView preparation(RiichiRules rules) {
        return new RiichiView(TABLE, 1, 1, 1, rules, RiichiView.Phase.SHUFFLE, 0, 0, 0, 0, 0, 0, 0, 0, List.of(), null,
            Collections.nCopies(rules.players(), seat(List.of(), Tile.ABSENT, List.of(), List.of(), false)), List.of(),
            List.of(), "playing", Collections.nCopies(rules.players(), 0), List.of(), List.of(),
            top.skyeyefast.mchjong.engine.TimeControl.DEFAULT, List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null, null, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
    }

    private static RiichiView update(RiichiView old, List<RiichiView.Seat> seats, int viewer) {
        return new RiichiView(old.tableId(), old.revision() + 1, old.decision() + 1, old.handNumber(), old.rules(), old.phase(),
            viewer, old.dealer(), old.round(), old.honba(), old.riichiSticks(), old.turn(), old.remaining(), old.wallBreak(),
            old.wall(), old.focus(), seats, old.actions(), old.wins(), old.result(), old.deltas(), old.finalScores(), old.finalUma(),
            old.timeControl(), old.clocks(), old.finalRanks(), old.playerHandVisibility(), old.openHands(), old.exitVote(), old.handling(), old.autoPlay(), old.ronBlocked(), old.riichiHan(), old.riichiSafeTiles(), old.externalBots(), old.settlement(), old.transfers(), old.washizu());
    }

    private static RiichiAnimation.Frame tile(List<RiichiAnimation.Frame> frames, int tile) {
        return frames.stream().filter(frame -> frame.piece().tile() == tile).findFirst().orElseThrow();
    }

    @Test void hiddenTsumogiriComesFromTheDrawSlotWhileTedashiComesFromTheHand() {
        for (boolean tsumogiri : List.of(false, true)) {
            var base = playing(RiichiPreset.MAHJONG_SOUL_4);
            var seats = new ArrayList<>(base.seats());
            seats.set(1, seat(Collections.nCopies(14, Tile.HIDDEN), Tile.HIDDEN, List.of(), List.of(), false));
            base = update(base, seats, 0);
            var animation = new RiichiAnimation();
            animation.accept(base, TableSession.DEAL_TICKS, 0);
            int slot = tsumogiri ? 13 : 6;
            var source = animation.sample(0).stream().filter(frame -> frame.piece().seat() == 1
                && frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().index() == slot).findFirst().orElseThrow();
            seats.set(1, seat(Collections.nCopies(13, Tile.HIDDEN), Tile.ABSENT, List.of(),
                List.of(new RiichiDiscard(40, false, false, tsumogiri)), false));
            animation.accept(update(base, seats, 0), TableSession.DEAL_TICKS, 100);
            var start = animation.sample(100).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.RIVER).findFirst().orElseThrow();
            assertEquals(source.piece().position(), start.piece().position());
            assertEquals(Tile.HIDDEN, start.piece().tile());
            assertTrue(animation.cues(100).isEmpty());
            assertEquals(animation.settled(), animation.sample(10000));
            assertTrue(animation.sample(300).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.HAND
                && frame.piece().seat() == 1).allMatch(frame -> frame.piece().tile() == Tile.HIDDEN));
        }
    }

    @Test void lateJoinDoesNotReplayAnOpening() {
        var animation = new RiichiAnimation();
        animation.accept(playing(RiichiPreset.MAHJONG_SOUL_4), TableSession.DEAL_TICKS, 1000);
        assertFalse(animation.dealing(1000));
        assertEquals(1, animation.dealProgress(0, 0, 1000));
        assertEquals(animation.settled(), animation.sample(1000));
    }

    @Test void fullWallsRiseAndDealWithoutRevealingOpponentsForBothPlayerCounts() {
        for (var rules : List.of(RiichiPreset.MAHJONG_SOUL_4, RiichiPreset.MAHJONG_SOUL_3)) {
            var animation = new RiichiAnimation();
            animation.acceptLobby(TABLE, 0, 0);
            animation.accept(playing(rules), TableSession.DEAL_TICKS, 100);
            assertTrue(animation.dealing(100));
            assertTrue(animation.sample(100).stream().allMatch(frame -> frame.piece().position().y < TableGeometry.FELT_Y));
            for (int time = 100; time < 3000; time += 100) {
                assertTrue(animation.sample(time).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().seat() != 0)
                    .allMatch(frame -> frame.piece().tile() == Tile.HIDDEN));
            }
            assertFalse(animation.dealing(3000));
            assertEquals(animation.settled(), animation.sample(3000));
        }
    }

    @Test void quickDealSchedulesFlightsAfterWallRiseAndEndsInQuickDuration() {
        var animation = new RiichiAnimation();
        animation.acceptLobby(TABLE, 0, 0);
        animation.accept(playing(RiichiPreset.MAHJONG_SOUL_4), TableSession.QUICK_DEAL_TICKS, 100);
        assertTrue(animation.dealing(100));
        assertEquals(0, animation.dealProgress(0, 0, 460), 1e-9);
        assertTrue(animation.dealProgress(0, 0, 610) > 0);
        assertEquals(1, animation.dealProgress(0, 13, 1299), 1e-9);
        assertTrue(animation.dealing(1299));
        assertFalse(animation.dealing(1300));
        assertEquals(animation.settled(), animation.sample(1300));
    }

    @Test void cosmeticSnapshotsDoNotRestartTheDeal() {
        var animation = new RiichiAnimation();
        var playing = playing(RiichiPreset.MAHJONG_SOUL_4);
        animation.acceptLobby(TABLE, 0, 0);
        animation.accept(playing, TableSession.DEAL_TICKS, 100);
        var midway = animation.sample(1000);
        double progress = animation.dealProgress(0, 4, 1100);
        animation.accept(update(playing, playing.seats(), 0), TableSession.DEAL_TICKS, 1000);
        assertEquals(midway, animation.sample(1000));
        assertEquals(progress, animation.dealProgress(0, 4, 1100));
        assertEquals(animation.settled(), animation.sample(3000));
    }

    @Test void discardedTileMovesFromTheHandAndTurnsSidewaysForRiichi() {
        var playing = playing(RiichiPreset.MAHJONG_SOUL_4);
        var animation = new RiichiAnimation();
        animation.accept(playing, TableSession.DEAL_TICKS, 0);
        var origin = tile(animation.sample(0), 13).piece().position();
        var seats = new ArrayList<>(playing.seats());
        seats.set(0, seat(IntStream.range(0, 13).boxed().toList(), Tile.ABSENT, List.of(), List.of(new RiichiDiscard(13, true, false, true)), true));
        animation.accept(update(playing, seats, 0), TableSession.DEAL_TICKS, 100);
        var start = tile(animation.sample(100), 13);
        var end = tile(animation.sample(10000), 13);
        assertEquals(origin, start.piece().position());
        assertNotEquals(origin, end.piece().position());
        assertEquals(RiichiTableScene.Area.RIVER, end.piece().area());
        assertEquals(90, end.piece().yaw());
        assertEquals(-90, end.pitch());
        assertEquals(0, animation.riichiProgress(0, 100));
        assertEquals(1, animation.riichiProgress(0, 10000));
    }

    @Test void calledTileTravelsFromTheRiverIntoTheCallersMeld() {
        var base = playing(RiichiPreset.MAHJONG_SOUL_4);
        var seats = new ArrayList<>(base.seats());
        seats.set(0, seat(IntStream.range(0, 13).boxed().toList(), Tile.ABSENT, List.of(), List.of(new RiichiDiscard(13, false, false, true)), false));
        var discarded = update(base, seats, 0);
        var animation = new RiichiAnimation();
        animation.accept(discarded, TableSession.DEAL_TICKS, 0);
        var origin = tile(animation.sample(0), 13).piece().position();
        seats.set(0, seat(seats.getFirst().hand(), Tile.ABSENT, List.of(), List.of(new RiichiDiscard(13, false, true, true)), false));
        seats.set(1, seat(Collections.nCopies(11, Tile.HIDDEN), Tile.ABSENT, List.of(new Meld(Meld.Type.TRIPLET, List.of(13, 14, 15), 0, 13)), List.of(), false));
        animation.accept(update(discarded, seats, 0), TableSession.DEAL_TICKS, 100);
        assertEquals(origin, tile(animation.sample(100), 13).piece().position());
        assertEquals(RiichiTableScene.Area.MELD, tile(animation.sample(10000), 13).piece().area());
        assertEquals(1, tile(animation.sample(10000), 13).piece().seat());
    }

    @Test void changingToSpectatorDropsAllPreviouslyPrivateAnimationFrames() {
        var base = playing(RiichiPreset.MAHJONG_SOUL_4);
        var animation = new RiichiAnimation();
        animation.acceptLobby(TABLE, 0, 0);
        animation.accept(base, TableSession.DEAL_TICKS, 100);
        var seats = new ArrayList<>(base.seats());
        seats.set(0, seat(Collections.nCopies(14, Tile.HIDDEN), Tile.HIDDEN, List.of(), List.of(), false));
        animation.accept(update(base, seats, -1), TableSession.DEAL_TICKS, 1200);
        assertFalse(animation.dealing(1200));
        assertTrue(animation.sample(1200).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.HAND)
            .allMatch(frame -> frame.piece().tile() == Tile.HIDDEN));
    }

    @Test void meldPieceIndicesStayUniqueAcrossMultipleMeldsAndAddedKans() {
        var base = playing(RiichiPreset.MAHJONG_SOUL_4);
        var seats = new ArrayList<>(base.seats());
        seats.set(0, seat(List.of(0, 1, 2, 3, 4, 5, 6), Tile.ABSENT,
            List.of(new Meld(Meld.Type.TRIPLET, List.of(40, 41, 42), 1, 40), new Meld(Meld.Type.ADDED_QUAD, List.of(80, 81, 82, 83), 2, 80)), List.of(), false));
        var pieces = RiichiTableScene.build(update(base, seats, 0)).stream().filter(piece -> piece.area() == RiichiTableScene.Area.MELD).toList();
        assertEquals(7, pieces.stream().map(RiichiTableScene.Piece::index).distinct().count());
        assertTrue(pieces.stream().allMatch(piece -> Math.abs(piece.position().y
            - TableGeometry.FELT_Y - TileDimensions.SMALL.depth() / 2) < 1e-7));
    }

    @Test void repeatedSnapshotsCannotRewindAnOpeningOrItsViewingPermissions() {
        var animation = new RiichiAnimation();
        var base = playing(RiichiPreset.MAHJONG_SOUL_4);
        animation.acceptLobby(TABLE, 0, 0);
        animation.accept(base, TableSession.DEAL_TICKS, 100);
        var middle = animation.sample(900);
        animation.accept(base, TableSession.DEAL_TICKS, 900);
        assertEquals(middle, animation.sample(900));
    }

    @Test void interruptedDiscardStartsItsMeldFlightAtTheCurrentAnimatedPosition() {
        var base = playing(RiichiPreset.MAHJONG_SOUL_4);
        var animation = new RiichiAnimation();
        animation.accept(base, TableSession.DEAL_TICKS, 0);
        var seats = new ArrayList<>(base.seats());
        seats.set(0, seat(IntStream.range(0, 13).boxed().toList(), Tile.ABSENT, List.of(),
            List.of(new RiichiDiscard(13, false, false, true)), false));
        var discarded = update(base, seats, 0);
        animation.accept(discarded, TableSession.DEAL_TICKS, 100);
        var moving = tile(animation.sample(220), 13);
        seats.set(0, seat(seats.getFirst().hand(), Tile.ABSENT, List.of(),
            List.of(new RiichiDiscard(13, false, true, true)), false));
        seats.set(1, seat(Collections.nCopies(11, Tile.HIDDEN), Tile.ABSENT,
            List.of(new Meld(Meld.Type.TRIPLET, List.of(13, 14, 15), 0, 13)), List.of(), false));
        animation.accept(update(discarded, seats, 0), TableSession.DEAL_TICKS, 220);
        var called = tile(animation.sample(220), 13);
        assertEquals(moving.piece().position(), called.piece().position());
        assertEquals(moving.pitch(), called.pitch());
        assertEquals(moving.piece().yaw(), called.piece().yaw());
        assertEquals(RiichiTableScene.Area.MELD, called.piece().area());
        assertEquals(animation.settled(), animation.sample(1000));
    }

    @Test void openingHasOneHiddenTilePerWallSlot() {
        for (var rules : List.of(RiichiPreset.MAHJONG_SOUL_4, RiichiPreset.MAHJONG_SOUL_3)) {
            var animation = new RiichiAnimation();
            animation.acceptLobby(TABLE, 0, 0);
            animation.accept(playing(rules), TableSession.DEAL_TICKS, 100);
            var wall = animation.sample(100);
            assertEquals(wall.size(), wall.stream().map(frame -> frame.piece().position()).distinct().count());
            assertTrue(wall.stream().allMatch(frame -> frame.piece().tile() == Tile.HIDDEN && frame.pitch() == 90));
        }
    }

    @Test void rollingDiceReindexesTheBuiltWallWithoutMovingIt() {
        for (var preset : List.of(RiichiPreset.MAHJONG_SOUL_4, RiichiPreset.MAHJONG_SOUL_3)) {
            var base = preparation(preset.config());
            int players = preset.players(), size = preset.sanma() ? 108 : 136;
            var wall = Collections.nCopies(size, Tile.HIDDEN);
            var handling = new top.skyeyefast.mchjong.engine.ManualHandlingView((1 << players) - 1, -1, 0, 0, 0, 0, false);
            var built = new RiichiView(base.tableId(), 2, 2, 1, base.rules(), RiichiView.Phase.BUILD_WALL, 0,
                0, 0, 0, 0, 0, size - 14, 0, wall, null, base.seats(), List.of(), List.of(), "playing",
                Collections.nCopies(players, 0), List.of(), List.of(), base.timeControl(), List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null,
                handling, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
            int wallBreak = 2 * (size / (2 * players) + 3);
            var opened = new RiichiView(base.tableId(), 3, 3, 1, base.rules(), RiichiView.Phase.DEAL, 0,
                0, 0, 0, 0, 0, size - 14, wallBreak, wall, null, base.seats(), List.of(), List.of(), "playing",
                Collections.nCopies(players, 0), List.of(), List.of(), base.timeControl(), List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null,
                new top.skyeyefast.mchjong.engine.ManualHandlingView((1 << players) - 1, 0, 4, 3, 4, 0, false), null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
            var animation = new RiichiAnimation();
            animation.accept(built, TableSession.DEAL_TICKS, 0);
            var positions = animation.sample(0).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.WALL)
                .map(frame -> frame.piece().position()).collect(java.util.stream.Collectors.toSet());
            animation.accept(opened, TableSession.DEAL_TICKS, 100);
            assertEquals(positions, animation.sample(100).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.WALL)
                .map(frame -> frame.piece().position()).collect(java.util.stream.Collectors.toSet()));
            assertFalse(animation.moving(101));
        }
    }

    @Test void washizuOmitsWallPiecesAndDealsAndDrawsFromTheCentralHole() {
        var rules = RiichiPreset.WASHIZU.config();
        var wall = new ArrayList<>(Collections.nCopies(136, Tile.HIDDEN));
        for (int i = 0; i < 53; i++) wall.set(i, Tile.ABSENT);
        int doraSlot = 136 - 5;
        int doraTile = Tile.id(0, 1, false);
        wall.set(doraSlot, doraTile);
        var seats = new ArrayList<RiichiView.Seat>();
        seats.add(seat(IntStream.range(0, 14).boxed().toList(), 13, List.of(), List.of(), false));
        for (int i = 1; i < 4; i++) seats.add(seat(List.of(Tile.HIDDEN, Tile.id(i, 1, false)), Tile.ABSENT, List.of(), List.of(), false));
        var initial = new RiichiView(TABLE, 2, 2, 1, rules, RiichiView.Phase.TURN, 0, 0, 0, 0, 0, 0,
            69, 12, wall, null, seats, List.of(new RiichiAction(RiichiAction.Type.DISCARD, 13)),
            List.of(), "playing", Collections.nCopies(4, 0), List.of(), List.of(),
            top.skyeyefast.mchjong.engine.TimeControl.DEFAULT, List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null, null, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
        var scene = RiichiTableScene.build(initial);
        var wallPieces = scene.stream().filter(piece -> piece.area() == RiichiTableScene.Area.WALL).toList();
        assertEquals(1, wallPieces.size());
        assertEquals(doraTile, wallPieces.getFirst().tile());
        assertFalse(wallPieces.getFirst().back());

        var animation = new RiichiAnimation();
        animation.acceptLobby(TABLE, 0, 0);
        animation.accept(initial, TableSession.DEAL_TICKS, 100);
        assertFalse(animation.lifting(100));
        assertTrue(animation.sample(100).stream().allMatch(frame -> Math.hypot(frame.piece().position().x, frame.piece().position().z) < 1e-6));
        assertEquals(animation.settled(), animation.sample(3000));

        // Drawing a glass tile in Washizu starts hidden at the central hole and reveals in flight.
        int drawnTile = Tile.id(10, 2, false);
        var nextSeats = new ArrayList<>(seats);
        nextSeats.set(1, seat(List.of(Tile.HIDDEN, Tile.id(1, 1, false), drawnTile), drawnTile, List.of(), List.of(), false));
        animation.accept(update(initial, nextSeats, 0), TableSession.DEAL_TICKS, 3100);
        var drawStart = animation.sample(3100).stream().filter(frame -> frame.piece().seat() == 1
            && frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().index() == 2).findFirst().orElseThrow();
        assertEquals(0, drawStart.piece().position().x, 1e-6);
        assertEquals(0, drawStart.piece().position().z, 1e-6);
        assertEquals(Tile.HIDDEN, drawStart.piece().tile());
        assertEquals(.5, animation.dealProgress(1, 2, 3250), 1e-6);
        assertEquals(drawnTile, tile(animation.sample(3500), drawnTile).piece().tile());
    }

    private static RiichiView washizuTurn(List<Integer> seat1Hand, int seat1Drawn) {
        var rules = RiichiPreset.WASHIZU.config();
        var wall = new ArrayList<>(Collections.nCopies(136, Tile.HIDDEN));
        for (int i = 0; i < 53; i++) wall.set(i, Tile.ABSENT);
        var seats = new ArrayList<RiichiView.Seat>();
        seats.add(seat(IntStream.range(0, 13).boxed().toList(), Tile.ABSENT, List.of(), List.of(), false));
        seats.add(seat(seat1Hand, seat1Drawn, List.of(), List.of(), false));
        seats.add(seat(Collections.nCopies(13, Tile.HIDDEN), Tile.ABSENT, List.of(), List.of(), false));
        seats.add(seat(Collections.nCopies(13, Tile.HIDDEN), Tile.ABSENT, List.of(), List.of(), false));
        return new RiichiView(TABLE, 2, 2, 1, rules, RiichiView.Phase.TURN, 0, 0, 0, 0, 0, 1,
            69, 12, wall, null, seats, List.of(), List.of(), "playing", Collections.nCopies(4, 0), List.of(), List.of(),
            top.skyeyefast.mchjong.engine.TimeControl.DEFAULT, List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF,
            false, null, null, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
    }

    @Test void washizuHiddenTedashiDiscardStartsFromHiddenMidHandSlot() {
        var oldHand = new ArrayList<Integer>();
        for (int kind = 0; kind < 10; kind++) oldHand.add(Tile.id(kind, 1, false));
        for (int i = 0; i < 4; i++) oldHand.add(Tile.HIDDEN);
        var initial = washizuTurn(oldHand, Tile.HIDDEN);
        var animation = new RiichiAnimation();
        animation.accept(initial, TableSession.DEAL_TICKS, 0);
        var frames = animation.sample(0);
        var hiddenMid = frames.stream().filter(frame -> frame.piece().seat() == 1
            && frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().index() == 11).findFirst().orElseThrow();
        var rightEnd = frames.stream().filter(frame -> frame.piece().seat() == 1
            && frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().index() == 13).findFirst().orElseThrow();

        var seats = new ArrayList<>(initial.seats());
        var nextHand = oldHand.subList(0, 13);
        seats.set(1, seat(nextHand, Tile.ABSENT, List.of(),
            List.of(new RiichiDiscard(Tile.id(10, 0, false), false, false, false)), false));
        animation.accept(update(initial, seats, 0), TableSession.DEAL_TICKS, 100);
        var start = animation.sample(100).stream().filter(frame -> frame.piece().area() == RiichiTableScene.Area.RIVER)
            .findFirst().orElseThrow();
        assertEquals(hiddenMid.piece().position(), start.piece().position());
        assertNotEquals(rightEnd.piece().position(), start.piece().position());
        assertEquals(Tile.HIDDEN, start.piece().tile());
        var oldSeat = TableBoardState.seat(initial.seats().get(1));
        double spacing = TableImmersiveTable.dimensions(oldSeat.variant()).width() * TableImmersiveTable.WORLD_SCALE;
        assertEquals(TableImmersiveTable.handLeft(oldSeat, 1, 0, 4) + 11.5 * spacing,
            TableImmersiveTable.discardSourceX(oldSeat, 1, 0, 4, Tile.id(10, 0, false), false), 1e-6);
    }

    @Test void washizuConcealedKanReplacementDrawStartsAtHoleWhileHiddenMeldTileFliesFromHand() {
        // An opaque replacement is hidden from other viewers and shares its key with the vacated hand slot.
        for (int replacement : List.of(Tile.id(11, 1, false), Tile.HIDDEN)) {
            var oldHand = new ArrayList<Integer>();
            for (int kind = 0; kind < 7; kind++) oldHand.add(Tile.id(kind, 1, false));
            for (int copy = 1; copy <= 3; copy++) oldHand.add(Tile.id(10, copy, false));
            for (int i = 0; i < 4; i++) oldHand.add(Tile.HIDDEN);
            var initial = washizuTurn(oldHand, Tile.HIDDEN);
            var animation = new RiichiAnimation();
            animation.accept(initial, TableSession.DEAL_TICKS, 0);

            var nextHand = new ArrayList<Integer>();
            for (int kind = 0; kind < 7; kind++) nextHand.add(Tile.id(kind, 1, false));
            for (int i = 0; i < 3; i++) nextHand.add(Tile.HIDDEN);
            nextHand.add(replacement);
            var seats = new ArrayList<>(initial.seats());
            seats.set(1, seat(nextHand, replacement, List.of(new Meld(Meld.Type.CONCEALED_QUAD,
                List.of(Tile.id(10, 0, false), Tile.id(10, 1, false), Tile.id(10, 2, false), Tile.id(10, 3, false)),
                1, Tile.ABSENT)), List.of(), false));
            animation.accept(update(initial, seats, 0), TableSession.DEAL_TICKS, 100);

            var startFrames = animation.sample(100);
            var settledFrames = animation.settled();
            var drawStart = startFrames.stream().filter(frame -> frame.piece().seat() == 1
                && frame.piece().area() == RiichiTableScene.Area.HAND && frame.piece().index() == 10).findFirst().orElseThrow();
            var hiddenMeldStart = startFrames.stream().filter(frame -> frame.piece().seat() == 1
                && frame.piece().area() == RiichiTableScene.Area.MELD && frame.piece().index() == 0).findFirst().orElseThrow();
            var hiddenMeldEnd = settledFrames.stream().filter(frame -> frame.piece().seat() == 1
                && frame.piece().area() == RiichiTableScene.Area.MELD && frame.piece().index() == 0).findFirst().orElseThrow();

            assertEquals(RiichiTableScene.holePiece(initial, 1, 10).position(), drawStart.piece().position());
            assertEquals(.5, animation.dealProgress(1, 10, 250), 1e-6);
            assertEquals(1, animation.dealProgress(1, 7, 250), 1e-6);
            assertNotEquals(hiddenMeldEnd.piece().position(), hiddenMeldStart.piece().position());
        }
    }
}
