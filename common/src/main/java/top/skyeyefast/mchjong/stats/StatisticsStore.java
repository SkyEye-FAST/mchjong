package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** One atomic archive per human player. The persistence worker serializes updates. */
public final class StatisticsStore {
    private static final int FORMAT = 1;
    record Revision(int hands, boolean complete, long updatedAt) implements Comparable<Revision> {
        private static final Comparator<Revision> ORDER = Comparator.comparingInt(Revision::hands)
            .thenComparing(Revision::complete).thenComparingLong(Revision::updatedAt);

        Revision(MatchSummary summary) { this(summary.hands(), summary.complete(), summary.updatedAt()); }
        @Override public int compareTo(Revision other) { return ORDER.compare(this, other); }
    }

    public record Archive(int format, String name, List<MatchSummary> matches) {
        public Archive {
            if (format != FORMAT || name == null || ReplayMatch.isBlankName(name) || name.length() > 128 || matches.isEmpty()
                || matches.stream().map(MatchSummary::matchId).distinct().count() != matches.size())
                throw new IllegalArgumentException("Invalid statistics archive");
            matches = List.copyOf(matches);
        }
    }

    record Update(String name, MatchSummary summary) {}
    record Write(Archive archive, boolean changed) {}

    private final Path root;
    private final Gson json;

    public StatisticsStore(Path root, Gson json) {
        this.root = root;
        this.json = json;
    }

    public Archive load(UUID player) throws IOException {
        try {
            return Objects.requireNonNull(json.fromJson(Files.readString(file(player)), Archive.class));
        } catch (NoSuchFileException missing) {
            return null;
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid statistics archive for " + player, invalid);
        }
    }

    public Archive upsert(UUID player, String name, MatchSummary summary) throws IOException {
        return upsert(player, List.of(new Update(name, summary))).archive();
    }

    Write upsert(UUID player, List<Update> updates) throws IOException {
        Archive before = load(player);
        var summaries = new HashMap<UUID, MatchSummary>();
        String name = before == null ? null : before.name();
        long latestStart = 0;
        if (before != null) for (var summary : before.matches()) {
            summaries.put(summary.matchId(), summary);
            latestStart = Math.max(latestStart, summary.startedAt());
        }
        for (var update : updates) {
            var summary = update.summary();
            var previous = summaries.get(summary.matchId());
            if (previous != null && new Revision(summary).compareTo(new Revision(previous)) < 0) continue;
            summaries.put(summary.matchId(), summary);
            if (summary.startedAt() >= latestStart) {
                name = update.name();
                latestStart = summary.startedAt();
            }
        }
        var after = new Archive(FORMAT, name, summaries.values().stream()
            .sorted(Comparator.comparing(MatchSummary::matchId)).toList());
        if (after.equals(before)) return new Write(before, false);
        ReplayStore.atomicWrite(file(player), json.toJson(after).getBytes(StandardCharsets.UTF_8));
        return new Write(after, true);
    }

    private Path file(UUID player) { return root.resolve(player + ".json"); }
}
