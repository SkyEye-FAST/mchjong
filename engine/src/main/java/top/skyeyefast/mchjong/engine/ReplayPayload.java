package top.skyeyefast.mchjong.engine;

import java.util.List;

/** Completed hand records and standings for one ruleset. */
@VariantApi
public interface ReplayPayload {
    interface Hand {}

    int handCount();
    int players();
    Object headerRules();
    void validateCompletion(boolean complete);
    Standings finalStandings();
    ReplayPayload append(Hand hand);

    record Standings(List<Double> scores, List<Integer> ranks, List<Long> exactScores) {
        public static Standings fromPoints(List<Integer> points) {
            return new Standings(points.stream().map(Integer::doubleValue).toList(), ranksOf(points), List.of());
        }

        static Standings fromExactPoints(List<Long> points) {
            return new Standings(List.of(), ranksOf(points), points);
        }
    }

    static <T extends Comparable<T>> List<Integer> ranksOf(List<T> scores) {
        return scores.stream().map(score -> 1 + (int) scores.stream().filter(other -> other.compareTo(score) > 0).count()).toList();
    }
}
