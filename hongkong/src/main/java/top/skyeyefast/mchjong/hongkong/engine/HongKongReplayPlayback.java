package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.ReplayMatch;

import java.util.ArrayList;
import java.util.List;

/** Playback reissues every accepted move, including manual handling, against the sealed deal. */
public final class HongKongReplayPlayback {
    public record Frame(HongKongView view, HongKongGameState.Move move) {}

    private HongKongReplayPlayback() {}

    public static List<Frame> timeline(ReplayMatch match, int handIndex) {
        return reconstruct(match, handIndex, true);
    }

    static void validate(ReplayMatch match, int handIndex) { reconstruct(match, handIndex, false); }

    private static List<Frame> reconstruct(ReplayMatch match, int handIndex, boolean capture) {
        if (match.variant() != HongKongDefinition.HONG_KONG) throw new IllegalArgumentException("Expected Hong Kong replay");
        var replay = match.payload(HongKongReplay.class);
        var hand = replay.hands().get(handIndex);
        var game = HongKongGame.replayHand(hand, replay.rules());
        var frames = new ArrayList<Frame>();
        if (capture) frames.add(new Frame(game.replayView(), null));
        for (var move : hand.moves()) {
            game.applyRecorded(move);
            if (capture) frames.add(new Frame(game.replayView(), move));
        }
        if (game.result() == null || !hand.equals(game.recordHand()))
            throw new IllegalArgumentException("Hong Kong replay settlement disagrees with the moves");
        return List.copyOf(frames);
    }
}
