package top.skyeyefast.mchjong.stats;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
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

/** Compact rankings and bounded profile cache, published and queried on the server thread. */
final class StatisticsIndex {
    private static final int PROFILE_CACHE_SIZE = 32;

    record Group(MahjongVariant variant, int count) {
        Group(MatchSummary match) { this(match.variant(), match.players()); }
    }

    record Bucket(int matches, int complete, long rankTotal, int firsts, long hands, long wins, long bestWin) {
        static final Bucket EMPTY = new Bucket(0, 0, 0, 0, 0, 0, Long.MIN_VALUE);

        Bucket add(MatchSummary match) {
            return new Bucket(
                matches + 1,
                complete + (match.complete() ? 1 : 0),
                rankTotal + (match.complete() ? match.rank() : 0),
                firsts + (match.complete() && match.rank() == 1 ? 1 : 0),
                hands + match.hands(),
                wins + match.wins(),
                match.bestWin() != null ? Math.max(bestWin, match.bestWin().points()) : bestWin);
        }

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

    record PlayerEntry(String name, long latestStart, Map<Group, Bucket> buckets) {
        static PlayerEntry of(Archive archive) {
            var grouped = new HashMap<Group, Bucket>();
            long latestStart = 0;
            for (var match : archive.matches()) {
                if (!VariantDefinitions.keepsRecords(match.variant())) continue;
                latestStart = Math.max(latestStart, match.startedAt());
                grouped.merge(new Group(match), Bucket.EMPTY.add(match),
                    (a, b) -> new Bucket(a.matches() + b.matches(), a.complete() + b.complete(),
                        a.rankTotal() + b.rankTotal(), a.firsts() + b.firsts(),
                        a.hands() + b.hands(), a.wins() + b.wins(), Math.max(a.bestWin(), b.bestWin())));
            }
            return new PlayerEntry(archive.name(), latestStart, Map.copyOf(grouped));
        }
    }

    private record Ranking(Category category, List<Entry> top, Map<UUID, Entry> ranked) {}

    private final StatisticsStore store;
    private final Map<UUID, PlayerEntry> players = new HashMap<>();
    private final Map<Group, List<Ranking>> boards = new HashMap<>();
    private final Map<UUID, ProfileView> profiles = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, ProfileView> eldest) {
            return size() > PROFILE_CACHE_SIZE;
        }
    };
    private boolean ready;

    StatisticsIndex(StatisticsStore store) { this.store = store; }
    boolean ready() { return ready; }

    void publish(Map<UUID, PlayerEntry> snapshot) {
        players.clear();
        players.putAll(snapshot);
        boards.clear();
        profiles.clear();
        ready = true;
    }

    void upsert(UUID uuid, Archive archive, List<MatchSummary> updatedMatches) {
        var entry = PlayerEntry.of(archive);
        var before = players.put(uuid, entry);
        profiles.remove(uuid);
        if (before == null || !before.name().equals(entry.name())) {
            for (var group : entry.buckets().keySet()) boards.remove(group);
        } else {
            for (var match : updatedMatches) boards.remove(new Group(match));
        }
    }

    UUID find(String name) {
        return players.entrySet().stream()
            .filter(entry -> name.equalsIgnoreCase(entry.getValue().name()))
            .max(Comparator.<Map.Entry<UUID, PlayerEntry>>comparingLong(entry -> entry.getValue().latestStart())
                .thenComparing(Map.Entry::getKey))
            .map(Map.Entry::getKey).orElse(null);
    }

    Stream<String> names() { return players.values().stream().map(PlayerEntry::name); }

    ProfileView cachedProfile(UUID uuid) { return profiles.get(uuid); }

    void cacheProfile(UUID uuid, ProfileView view) {
        if (view != null) profiles.put(uuid, view);
    }

    ProfileView profile(UUID uuid) throws IOException {
        ProfileView cached = profiles.get(uuid);
        if (cached != null) return cached;
        if (ready && !players.containsKey(uuid)) return null;
        Archive archive = store.load(uuid);
        if (archive == null) return null;
        ProfileView built = buildProfile(uuid, archive);
        profiles.put(uuid, built);
        return built;
    }

    static ProfileView buildProfile(UUID uuid, Archive archive) {
        var history = archive.matches();
        var entries = new ArrayList<ProfileView.Entry>();
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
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
        if (!VariantDefinitions.keepsRecords(variant))
            throw new IllegalArgumentException("Variant keeps no records: " + variant);
        var rankings = boards.computeIfAbsent(new Group(variant, count), this::rankings);
        return new LeaderboardView(variant, count, rankings.stream().map(ranking ->
            new Board(ranking.category(), ranking.top(), ranking.ranked().get(requester))).toList());
    }

    private List<Ranking> rankings(Group group) {
        var result = new ArrayList<Ranking>();
        for (var category : Category.values()) result.add(rank(category, group));
        return result;
    }

    private Ranking rank(Category category, Group group) {
        var eligible = new ArrayList<Entry>();
        players.forEach((uuid, player) -> {
            Bucket bucket = player.buckets().get(group);
            if (bucket == null) return;
            double value = bucket.value(category);
            if (!Double.isNaN(value))
                eligible.add(new Entry(0, uuid, player.name(), value, bucket.matches()));
        });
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
}
