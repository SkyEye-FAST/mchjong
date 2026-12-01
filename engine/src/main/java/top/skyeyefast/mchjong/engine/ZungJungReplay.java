package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;

public record ZungJungReplay(List<ZungJungReplayHand> hands) implements ReplayPayload {
    public ZungJungReplay {
        hands = List.copyOf(hands);
        if (hands.size() > ZungJungGame.MATCH_HANDS) throw new IllegalArgumentException("Too many Zung Jung replay hands");
        var points = List.of(0, 0, 0, 0);
        for (int index = 0; index < hands.size(); index++) {
            var hand = hands.get(index);
            if (hand.number() != index + 1 || hand.manual() != hands.get(0).manual() || !points.equals(hand.deal().startingPoints()))
                throw new IllegalArgumentException("Invalid Zung Jung replay hand sequence");
            points = hand.finalPoints();
        }
    }

    @Override public int handCount() { return hands.size(); }
    @Override public int players() { return 4; }
    @Override public Object headerRules() { return null; }

    @Override public void validateCompletion(boolean complete) {
        if (complete != (hands.size() == ZungJungGame.MATCH_HANDS))
            throw new IllegalArgumentException("Zung Jung replay completion disagrees with hand count");
    }

    @Override public Standings finalStandings() { return Standings.fromPoints(hands.get(hands.size() - 1).finalPoints()); }

    @Override public ZungJungReplay append(Hand hand) {
        var updated = new ArrayList<>(hands);
        updated.add((ZungJungReplayHand) hand);
        return new ZungJungReplay(updated);
    }
}
