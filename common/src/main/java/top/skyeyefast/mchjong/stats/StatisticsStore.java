package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.StrictJson;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** One atomic archive per human player. The persistence worker serializes updates. */
public final class StatisticsStore {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final int FORMAT = 1;
    record Revision(int hands, boolean complete, long updatedAt) implements Comparable<Revision> {
        private static final Comparator<Revision> ORDER = Comparator.comparingInt(Revision::hands)
            .thenComparing(Revision::complete).thenComparingLong(Revision::updatedAt);

        Revision(MatchSummary summary) { this(summary.hands(), summary.complete(), summary.updatedAt()); }
        @Override public int compareTo(Revision other) { return ORDER.compare(this, other); }
    }

    public record Archive(int format, String name, List<MatchSummary> matches) {
        public Archive {
            validateHeader(format, name, matches);
            if (matches.stream().map(MatchSummary::matchId).distinct().count() != matches.size())
                throw new IllegalArgumentException("Invalid statistics archive");
            matches = List.copyOf(matches);
        }
    }

    private record StoredArchive(int format, String name, List<JsonObject> matches) {
        StoredArchive { validateHeader(format, name, matches); }
    }

    private record Loaded(String name, Map<UUID, MatchSummary> summaries,
                          Map<UUID, JsonObject> raw, Map<UUID, JsonObject> unavailable) {
        Archive visible() {
            return summaries.isEmpty() ? null : new Archive(FORMAT, name, List.copyOf(summaries.values()));
        }
    }

    record Update(String name, MatchSummary summary) {}
    record Write(Archive archive, boolean changed) {}

    private final Path root;
    private final Gson json;
    private final Gson archiveWriter;

    public StatisticsStore(Path root, Gson json) {
        this.root = root;
        this.json = json;
        archiveWriter = json.newBuilder().serializeNulls().create();
    }

    public Archive load(UUID player) throws IOException {
        return read(player).visible();
    }

    private Loaded read(UUID player) throws IOException {
        var summaries = new LinkedHashMap<UUID, MatchSummary>();
        var raw = new LinkedHashMap<UUID, JsonObject>();
        var unavailable = new LinkedHashMap<UUID, JsonObject>();
        try {
            var archive = Objects.requireNonNull(json.fromJson(Files.readString(file(player)), StoredArchive.class));
            var ids = new HashSet<UUID>();
            for (var record : archive.matches()) {
                UUID id;
                try {
                    var summary = Objects.requireNonNull(json.fromJson(record, MatchSummary.class));
                    id = summary.matchId();
                    summaries.put(id, summary);
                    raw.put(id, record);
                } catch (RuntimeException invalid) {
                    if (!MahjongVariant.UnknownName.caused(invalid)) throw invalid;
                    // Serializing without null fields omits the nullable bestWin; keep the original tree for writing.
                    var fields = record.deepCopy();
                    if (!fields.has("bestWin")) fields.add("bestWin", JsonNull.INSTANCE);
                    StrictJson.requireFields(fields, MatchSummary.class);
                    id = Objects.requireNonNull(json.fromJson(record.get("matchId"), UUID.class));
                    unavailable.put(id, record);
                }
                if (!ids.add(id)) throw new IllegalArgumentException("Duplicate statistics match ID: " + id);
            }
            return new Loaded(archive.name(), summaries, raw, unavailable);
        } catch (NoSuchFileException missing) {
            return new Loaded(null, summaries, raw, unavailable);
        } catch (CharacterCodingException | RuntimeException invalid) {
            Path source = file(player);
            Path quarantined = source.resolveSibling(source.getFileName() + "." + UUID.randomUUID() + ".invalid");
            Files.move(source, quarantined, StandardCopyOption.ATOMIC_MOVE);
            LOGGER.warn("Quarantined malformed mahjong statistics archive {}", quarantined, invalid);
            return new Loaded(null, new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        }
    }

    public Archive upsert(UUID player, String name, MatchSummary summary) throws IOException {
        return upsert(player, List.of(new Update(name, summary))).archive();
    }

    Write upsert(UUID player, List<Update> updates) throws IOException {
        var stored = read(player);
        Archive before = stored.visible();
        var summaries = new TreeMap<>(stored.summaries());
        var raw = new TreeMap<>(stored.raw());
        String name = stored.name();
        long latestStart = summaries.values().stream().mapToLong(MatchSummary::startedAt).max().orElse(0);
        boolean modified = false;
        for (var update : updates) {
            var summary = update.summary();
            if (stored.unavailable().containsKey(summary.matchId())) continue;
            var previous = summaries.get(summary.matchId());
            if (previous != null && new Revision(summary).compareTo(new Revision(previous)) < 0) continue;
            if (!Objects.equals(previous, summary)) {
                summaries.put(summary.matchId(), summary);
                raw.put(summary.matchId(), json.toJsonTree(summary).getAsJsonObject());
                modified = true;
            }
            if (summary.startedAt() >= latestStart && !Objects.equals(name, update.name())) {
                name = update.name();
                latestStart = summary.startedAt();
                modified = true;
            } else if (summary.startedAt() >= latestStart) {
                latestStart = summary.startedAt();
            }
        }
        var after = summaries.isEmpty() ? null : new Archive(FORMAT, name, List.copyOf(summaries.values()));
        if (!modified || Objects.equals(after, before)) return new Write(before, false);
        var records = new TreeMap<>(stored.unavailable());
        records.putAll(raw);
        var output = new StoredArchive(FORMAT, name, List.copyOf(records.values()));
        ReplayStore.atomicWrite(file(player), archiveWriter.toJson(output).getBytes(StandardCharsets.UTF_8));
        return new Write(after, true);
    }

    private static void validateHeader(int format, String name, List<?> matches) {
        if (format != FORMAT || name == null || ReplayMatch.isBlankName(name) || name.length() > 128 || matches.isEmpty())
            throw new IllegalArgumentException("Invalid statistics archive");
    }

    private Path file(UUID player) { return root.resolve(player + ".json"); }
}
