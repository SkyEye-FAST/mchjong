package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;

/** Playback reissues every accepted move, including manual handling, against the sealed deal. */
public final class ZungJungReplayPlayback {
    public record Frame(ZungJungView view, ZungJungGameState.Move move) {}

    private ZungJungReplayPlayback() {}

    public static List<Frame> timeline(ReplayMatch match, int handIndex) {
        return reconstruct(match, handIndex, true);
    }

    static void validate(ReplayMatch match, int handIndex) { reconstruct(match, handIndex, false); }

    private static List<Frame> reconstruct(ReplayMatch match, int handIndex, boolean capture) {
        if (match.variant() != ZungJungDefinition.ZUNG_JUNG) throw new IllegalArgumentException("Expected Zung Jung replay");
        var hand = match.payload(ZungJungReplay.class).hands().get(handIndex);
        var game = ZungJungGame.replayHand(hand);
        var frames = new ArrayList<Frame>();
        if (capture) frames.add(new Frame(game.replayView(), null));
        for (var move : hand.moves()) {
            game.applyRecorded(move);
            if (capture) frames.add(new Frame(game.replayView(), move));
        }
        if (game.result() == null || !hand.equals(game.recordHand()))
            throw new IllegalArgumentException("Zung Jung replay settlement disagrees with the moves");
        return List.copyOf(frames);
    }
}
