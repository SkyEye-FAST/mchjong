package top.skyeyefast.mchjong.stats;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView.Board;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView.Category;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView.Entry;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics.Window;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.stats.StatisticsStore.Archive;

/** Profiles and cached rankings are published and queried on the server thread. */
final class StatisticsIndex {
    private record Group(MahjongVariant variant, int count) {
        Group(MatchSummary match) { this(match.variant(), match.players()); }
    }
    private record Ranking(Category category, List<Entry> top, Map<UUID, Entry> ranked) {}
    private record Candidate(UUID uuid, String name, int matches, int complete, long rankTotal, int firsts,
                             long hands, long wins, long bestWin) {
        double value(Category category) {
            return switch (category) {
                case MATCHES -> matches;
                case AVERAGE_PLACEMENT -> complete >= 10 ? (double) rankTotal / complete : Double.NaN;
                case FIRST_PLACE_RATE -> complete >= 10 ? (double) firsts / complete : Double.NaN;
                case WIN_RATE -> hands >= 100 ? (double) wins / hands : Double.NaN;
                case BEST_WIN -> bestWin == Long.MIN_VALUE ? Double.NaN : bestWin;
            };
        }
    }

    private final StatisticsStore store;
    private final Map<UUID, Archive> players = new HashMap<>();
    private final Map<Group, List<Ranking>> boards = new HashMap<>();
    private boolean ready;

    StatisticsIndex(StatisticsStore store) { this.store = store; }
    boolean ready() { return ready; }

    void publish(Map<UUID, Archive> snapshot) {
        players.clear();
        players.putAll(snapshot);
        boards.clear();
        ready = true;
    }

    void upsert(UUID uuid, Archive archive, MatchSummary match) {
        var before = players.put(uuid, archive);
        boards.remove(new Group(match));
        if (before == null || !before.name().equals(archive.name()))
            for (var summary : archive.matches()) boards.remove(new Group(summary));
    }

    private Archive archive(UUID uuid) throws IOException {
        Archive archive = players.get(uuid);
        if (archive != null) return archive;
        if (!ready) return store.load(uuid);
        return null;
    }

    UUID find(String name) {
        return players.entrySet().stream().filter(entry -> name.equalsIgnoreCase(entry.getValue().name()))
            .max(Comparator.<Map.Entry<UUID, Archive>>comparingLong(entry -> latestStart(entry.getValue()))
                .thenComparing(Map.Entry::getKey))
            .map(Map.Entry::getKey).orElse(null);
    }

    java.util.stream.Stream<String> names() { return players.values().stream().map(Archive::name); }

    ProfileView profile(UUID uuid) throws IOException {
        Archive archive = archive(uuid);
        if (archive == null) return null;
        var history = archive.matches();
        var entries = new ArrayList<ProfileView.Entry>();
        for (var variant : MahjongVariant.values()) {
            for (int count : VariantDefinitions.seatCounts(variant)) {
                var all = PlayerStatistics.of(history, variant, count, Window.ALL);
                if (all.matches() == 0) continue;
                entries.add(new ProfileView.Entry(variant, count, Window.ALL, all));
                entries.add(new ProfileView.Entry(variant, count, Window.RECENT,
                    PlayerStatistics.of(history, variant, count, Window.RECENT)));
            }
        }
        long first = history.stream().mapToLong(MatchSummary::startedAt).min().orElseThrow();
        long last = history.stream().mapToLong(MatchSummary::updatedAt).max().orElseThrow();
        return new ProfileView(uuid, archive.name(), first, last, history.size(), entries);
    }

    LeaderboardView leaderboard(MahjongVariant variant, int count, UUID requester) {
        var rankings = boards.computeIfAbsent(new Group(variant, count), this::rankings);
        return new LeaderboardView(variant, count, rankings.stream().map(ranking ->
            new Board(ranking.category(), ranking.top(), ranking.ranked().get(requester))).toList());
    }

    private List<Ranking> rankings(Group group) {
        var candidates = new ArrayList<Candidate>();
        players.forEach((uuid, archive) -> {
            int matches = 0, complete = 0, firsts = 0;
            long rankTotal = 0, hands = 0, wins = 0, bestWin = Long.MIN_VALUE;
            for (var match : archive.matches()) {
                if (match.variant() != group.variant() || match.players() != group.count()) continue;
                matches++;
                if (match.complete()) {
                    complete++;
                    rankTotal += match.rank();
                    if (match.rank() == 1) firsts++;
                }
                hands += match.hands();
                wins += match.wins();
                if (match.bestWin() != null) bestWin = Math.max(bestWin, match.bestWin().points());
            }
            if (matches > 0)
                candidates.add(new Candidate(uuid, archive.name(), matches, complete, rankTotal, firsts, hands, wins, bestWin));
        });
        var result = new ArrayList<Ranking>();
        for (var category : Category.values()) result.add(rank(category, candidates));
        return result;
    }

    private static Ranking rank(Category category, List<Candidate> candidates) {
        var eligible = new ArrayList<Entry>();
        for (var candidate : candidates) {
            double value = candidate.value(category);
            if (!Double.isNaN(value))
                eligible.add(new Entry(0, candidate.uuid(), candidate.name(), value, candidate.matches()));
        }
        Comparator<Entry> order = Comparator.comparingDouble(Entry::value);
        if (category != Category.AVERAGE_PLACEMENT) order = order.reversed();
        eligible.sort(order.thenComparing(Entry::uuid));
        var top = new ArrayList<Entry>();
        var ranked = new HashMap<UUID, Entry>();
        int position = 0;
        double last = Double.NaN;
        for (int i = 0; i < eligible.size(); i++) {
            var entry = eligible.get(i);
            if (entry.value() != last) position = i + 1;
            last = entry.value();
            var row = new Entry(position, entry.uuid(), entry.name(), entry.value(), entry.matches());
            if (i < 50) top.add(row);
            ranked.put(row.uuid(), row);
        }
        return new Ranking(category, List.copyOf(top), ranked);
    }

    private static long latestStart(Archive archive) {
        return archive.matches().stream().mapToLong(MatchSummary::startedAt).max().orElseThrow();
    }
}
