package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.ReplayPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record HongKongReplay(HongKongRules rules, List<HongKongReplayHand> hands) implements ReplayPayload {
    public HongKongReplay {
        Objects.requireNonNull(rules);
        hands = List.copyOf(hands);
        if (hands.size() > HongKongGame.MATCH_HANDS) throw new IllegalArgumentException("Too many Hong Kong replay hands");
        var points = List.of(0, 0, 0, 0);
        for (int index = 0; index < hands.size(); index++) {
            var hand = hands.get(index);
            if (hand.number() != index + 1 || hand.manual() != hands.get(0).manual() || !points.equals(hand.deal().startingPoints())
                || !rules.accepts(hand.deal().wall()))
                throw new IllegalArgumentException("Invalid Hong Kong replay hand sequence");
            points = hand.finalPoints();
        }
    }

    @Override public int handCount() { return hands.size(); }
    @Override public int players() { return 4; }
    @Override public HongKongRules headerRules() { return rules; }

    @Override public void validateCompletion(boolean complete) {
        if (complete != (hands.size() == HongKongGame.MATCH_HANDS))
            throw new IllegalArgumentException("Hong Kong replay completion disagrees with hand count");
    }

    @Override public Standings finalStandings() { return Standings.fromPoints(hands.get(hands.size() - 1).finalPoints()); }

    @Override public HongKongReplay append(Hand hand) {
        var updated = new ArrayList<>(hands);
        updated.add((HongKongReplayHand) hand);
        return new HongKongReplay(rules, updated);
    }
}
