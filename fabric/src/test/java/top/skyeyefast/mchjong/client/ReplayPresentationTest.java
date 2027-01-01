package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;
import static org.junit.jupiter.api.Assertions.*;

class ReplayPresentationTest {
    private static final UUID TABLE = new UUID(81, 1);
    private static final List<TableParticipant> PLAYERS = IntStream.range(0, 4)
        .mapToObj(seat -> new TableParticipant(new UUID(82, seat), "Player " + seat)).toList();

    @Test void mcrRoundSelectionIsStaticAndRemainingFollowsEveryFrame() {
        var session = McrSession.start(TABLE, PLAYERS, 711, Tile.standard144Set());
        session.synchronizeSeats(Map.of(PLAYERS.get(0).id(), 0, PLAYERS.get(1).id(), 1,
            PLAYERS.get(2).id(), 2, PLAYERS.get(3).id(), 3));
        for (int step = 0; step < 1000 && session.pendingReplays().isEmpty(); step++) {
            boolean acted = false;
            for (var player : PLAYERS) {
                var view = session.view(player.id());
                var actions = view.game().actions();
                if (actions.isEmpty()) continue;
                int selected = 0;
                for (int i = 0; i < actions.size(); i++) if (actions.get(i).type() == McrAction.Type.PASS
                    || actions.get(i).type() == McrAction.Type.DISCARD) { selected = i; break; }
                assertTrue(session.act(player.id(), TABLE, view.incarnation(), view.game().decision(), selected));
                acted = true;
                break;
            }
            assertTrue(acted, "The real match must keep advancing");
        }
        var match = session.pendingReplays().getFirst();
        assertEquals(Component.translatable("mcr.mchjong.indicator_round", Component.translatable("wind.mchjong.east.short"), 1),
            ReplayPresentation.roundLabel(match, 0));
        var playback = ReplayPresentation.of(match, 0);
        var nativeFrames = McrReplayPlayback.timeline(match, 0).frames();
        assertEquals(91, playback.frames().getFirst().board().remaining());
        assertEquals(0, playback.frames().getLast().board().remaining());
        for (int i = 0; i < nativeFrames.size(); i++)
            assertEquals(nativeFrames.get(i).view().remaining(), playback.frames().get(i).board().remaining());
        var opening = match.payload(McrReplay.class).hands().getFirst().opening();
        assertEquals(IntStream.range(0, 144).mapToObj(i -> McrWallLayout.drawSlot(opening, i)).toList(), playback.wallDrawOrder());
    }

    @Test void bothSichuanPresetsKeepStaticHandLabelsAndCurrentWallCounts() {
        for (var preset : SichuanPreset.values()) {
            var game = new SichuanGame(711, preset.config(), Tile.sichuanSet());
            var recorder = new SichuanReplayRecorder(game);
            for (int step = 0; step < 1000 && !game.ended(); step++) {
                boolean acted = false;
                for (int seat = 0; seat < 4; seat++) {
                    var actions = game.actions(seat);
                    if (actions.isEmpty()) continue;
                    int selected = 0;
                    for (int i = 0; i < actions.size(); i++) if (actions.get(i).type() == SichuanAction.Type.PASS
                        || actions.get(i).type() == SichuanAction.Type.DISCARD) { selected = i; break; }
                    var before = game.save();
                    assertTrue(game.act(seat, game.decision(), selected));
                    game.validate();
                    recorder.accepted(before, seat, actions, selected, game);
                    acted = true;
                    break;
                }
                assertTrue(acted, "The real match must keep advancing");
            }
            assertTrue(game.ended());
            var match = new ReplayMatch(new UUID(83, 1), TABLE, 1, 2, PLAYERS.stream()
                .map(p -> new ReplayMatch.Participant(p.id(), p.name(), false)).toList(), MahjongVariant.SICHUAN,
                false, new SichuanReplay(game.rules(), List.of(recorder.finish(game))));
            assertEquals(Component.translatable("sichuan.mchjong.indicator_round", 1, 8), ReplayPresentation.roundLabel(match, 0));
            var playback = ReplayPresentation.of(match, 0);
            var nativeFrames = SichuanReplayPlayback.timeline(match, 0).frames();
            assertEquals(55, playback.frames().getFirst().board().remaining());
            assertEquals(0, playback.frames().getLast().board().remaining());
            assertEquals(Component.translatable("sichuan.mchjong.results", 1), playback.frames().getLast().caption());
            assertEquals(Tile.ABSENT, nativeFrames.getLast().state().wall().slots().get(playback.wallDrawOrder().getLast()));
            for (int i = 53; i < 108; i++) assertNotEquals(Tile.ABSENT,
                nativeFrames.getFirst().state().wall().slots().get(playback.wallDrawOrder().get(i)));
            for (int i = 0; i < nativeFrames.size(); i++) assertEquals(nativeFrames.get(i).state().wall().slots().stream()
                .filter(tile -> tile != Tile.ABSENT).count(), playback.frames().get(i).board().remaining());
        }
    }
    @Test void taiwanUsesNativeWallSlotsAndKeepsEveryOtherHandAndCoveredKongHidden() {
        for (var preset : TaiwanPreset.values()) {
            // The dealer can declare a concealed kong on the first turn in both wall sizes.
            long seed = preset == TaiwanPreset.POCKET_COMMON ? 250 : 112;
            var game = TaiwanGame.shuffled(seed,preset.rules(),0,Tile.EAST,0);
            var recorder = new TaiwanReplayRecorder(1,List.of(0L,0L,0L,0L),game);
            for (int step = 0; step < 1000 && game.getPhase() != TaiwanGame.Phase.FINISHED; step++) {
                var d = game.decisions().getFirst(); int selected = -1;
                for (int i = 0; i < d.getActions().size(); i++) {
                    var type = d.getActions().get(i).getType();
                    if (step == 0 ? type == TaiwanAction.Type.CONCEALED_KONG
                        : type == TaiwanAction.Type.DISCARD || type == TaiwanAction.Type.PASS) { selected = i; break; }
                }
                assertTrue(selected >= 0);
                var before = game.save(); game.submit(d.getSeat(),d.getToken(),selected);
                recorder.accepted(before,d.getSeat(),d.getActions(),selected,game);
            }
            var hand = recorder.finish(game);
            var match = new ReplayMatch(UUID.randomUUID(),TABLE,1,2,PLAYERS.stream()
                .map(p -> new ReplayMatch.Participant(p.id(),p.name(),false)).toList(),MahjongVariant.TAIWAN,false,
                new TaiwanReplay(TaiwanGameState.Rules.of(preset.rules()),List.of(hand)));
            var kong = hand.finalState().players().getFirst().melds().getFirst();
            assertEquals(Meld.Type.CONCEALED_QUAD, kong.type());
            var covered = new Meld(kong.type(), List.of(Tile.HIDDEN, Tile.HIDDEN, Tile.HIDDEN, Tile.HIDDEN), 0, Tile.ABSENT);
            var presentation = ReplayPresentation.of(match,0); var nativeFrames = TaiwanReplayPlayback.timeline(match,0).frames();
            assertEquals(java.util.stream.IntStream.range(0,hand.recording().wall().size()).mapToObj(i ->
                TaiwanWallLayout.drawSlot(hand.recording().wall().size(),hand.recording().opening().restore(),i)).toList(),presentation.wallDrawOrder());
            assertEquals(hand.decisions().size(),presentation.decisions().size());
            assertEquals(Component.translatable("taiwan.mchjong.round",Component.translatable("wind.mchjong.east.short"),1,0),ReplayPresentation.roundLabel(match,0));
            for (int side = 0; side < 4; side++) for (var layer : TaiwanWallLayout.Layer.values())
                for (int stack = 0; stack < TaiwanWallLayout.stacks(hand.recording().wall().size()); stack++)
                    assertEquals(TaiwanWallLayout.slot(hand.recording().wall().size(),side,stack,layer),
                        presentation.wallSlots().get(side).get(layer.ordinal()*TaiwanWallLayout.stacks(hand.recording().wall().size())+stack));
            for (int i = 0; i < nativeFrames.size(); i++) {
                var nativeFrame = nativeFrames.get(i); var frame = presentation.frames().get(i);
                assertEquals(nativeFrame.drawable(),frame.board().remaining());
                for (int viewer = 0; viewer < 4; viewer++) {
                    var board = frame.board().replay(viewer);
                    assertFalse(board.layHandsOpen());
                    int drawn = board.seats().get(viewer).drawn();
                    var tiles = new java.util.ArrayList<>(nativeFrame.state().players().get(viewer).hand().stream().sorted().toList());
                    if (tiles.remove((Integer) drawn)) tiles.add(drawn);
                    assertEquals(tiles,board.seats().get(viewer).hand());
                    var expected = nativeFrame.state().players().getFirst().melds().isEmpty() ? List.<Meld>of() : List.of(viewer == 0 ? kong : covered);
                    assertEquals(expected, board.seats().getFirst().melds());
                    for (int seat = 0; seat < 4; seat++) if (seat != viewer)
                        assertTrue(board.seats().get(seat).hand().stream().allMatch(t -> t == Tile.HIDDEN));
                }
            }
            assertTrue(presentation.frames().getLast().settled());
            assertEquals(hand.settlement().deltas(),presentation.result().deltas());
            for (int viewer = 0; viewer < 4; viewer++) {
                var result = presentation.result().withViewer(viewer);
                assertEquals(List.of(viewer == 0 ? kong : covered), result.seats().getFirst().melds());
                for (int seat = 0; seat < 4; seat++) if (seat != viewer) {
                    assertFalse(result.seats().get(seat).exposed());
                    assertTrue(result.seats().get(seat).hand().stream().allMatch(t -> t == Tile.HIDDEN));
                }
            }
        }
    }

    @Test void riichiReplayDepositCountFollowsCommittedRiichiEvents() {
        var available = Tile.set(false);
        var dealt = new java.util.ArrayList<List<Integer>>();
        var seats = new java.util.ArrayList<RiichiView.Seat>();
        for (int seat = 0; seat < 4; seat++) {
            var tiles = List.copyOf(available.subList(seat * 13, (seat + 1) * 13));
            dealt.add(tiles);
            seats.add(new RiichiView.Seat(false, PLAYERS.get(seat).name(), true, false, false,
                seat == 0 ? 24000 : 25000, tiles, Tile.ABSENT, List.of(), List.of(), List.of(), seat == 0, false, false));
        }
        int end = available.size();
        var wall = new ReplayWall(available, 0, List.of(end - 1, end - 2, end - 3, end - 4),
            List.of(end - 5, end - 7, end - 9, end - 11, end - 13),
            List.of(end - 6, end - 8, end - 10, end - 12, end - 14));
        int tile0 = available.get(52);
        int tile1 = available.get(53);
        var events = List.of(
            new ReplayHand.Event(ReplayHand.Kind.DRAW, 0, tile0, null, false, false, true),
            new ReplayHand.Event(ReplayHand.Kind.DISCARD, 0, tile0, null, true, true, true),
            new ReplayHand.Event(ReplayHand.Kind.RIICHI, 0, Tile.ABSENT, null, false, false, true),
            new ReplayHand.Event(ReplayHand.Kind.DRAW, 1, tile1, null, false, false, true),
            new ReplayHand.Event(ReplayHand.Kind.DISCARD, 1, tile1, null, true, true, true)
        );
        var hand = new ReplayHand(1, 0, 0, 0, 2, List.of(25000, 25000, 25000, 25000), dealt, List.of(end - 5),
            wall, events, List.of(), seats, List.of(), "exhaustive", List.of(-1000, 0, 0, 0),
            List.of(end - 5), List.of(), List.of(), List.of(), List.of(), null);
        var match = new ReplayMatch(new UUID(84, 1), TABLE, 1, 2,
            PLAYERS.stream().map(p -> new ReplayMatch.Participant(p.id(), p.name(), false)).toList(),
            MahjongVariant.RIICHI, false, new RiichiReplay(RiichiPreset.MAHJONG_SOUL_4.config(), 0, RedFives.THREE, List.of(hand)));
        var presentation = ReplayPresentation.of(match, 0);
        assertEquals(6, presentation.frames().size());
        assertEquals(2, presentation.frames().get(0).board().riichiSticks());
        assertEquals(2, presentation.frames().get(1).board().riichiSticks());
        assertEquals(3, presentation.frames().get(2).board().riichiSticks());
        assertEquals(24000, presentation.frames().get(2).board().seats().get(0).points());
        assertEquals(3, presentation.frames().get(3).board().riichiSticks());
        assertEquals(3, presentation.frames().get(4).board().riichiSticks());
        assertEquals(3, presentation.frames().get(5).board().riichiSticks());
        assertTrue(presentation.frames().get(0).board().riichiDeposits().isEmpty());
        assertTrue(presentation.frames().get(1).board().riichiDeposits().isEmpty());
        for (int frame = 2; frame <= 4; frame++) {
            var board = presentation.frames().get(frame).board().replay(2);
            assertEquals(java.util.Set.of(0), board.riichiDeposits().keySet(),
                "Changing perspective and a second, uncommitted declaration do not move the deposit to another seat");
        }
        assertTrue(presentation.frames().get(5).board().riichiDeposits().isEmpty());
    }
}
