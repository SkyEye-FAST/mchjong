package top.skyeyefast.mchjong.stats;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Backfills player archives and reads the initial index on the persistence worker. */
final class StatisticsImport {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private final StatisticsStore store;
    private final Path replayRoot;
    private final Path statisticsRoot;

    StatisticsImport(StatisticsStore store, Path data) {
        this.store = store;
        replayRoot = data.resolve("replays");
        statisticsRoot = data.resolve("statistics");
    }

    Map<UUID, StatisticsIndex.PlayerEntry> load() throws IOException, InterruptedException {
        Path marker = statisticsRoot.resolve("imported");
        boolean imported = Files.isRegularFile(marker);
        if (!imported) importReplays();
        var snapshot = readIndex();
        checkRunning();
        if (!imported) ReplayStore.atomicWrite(marker, new byte[0]);
        return snapshot;
    }

    private void importReplays() throws IOException, InterruptedException {
        Path byPlayer = replayRoot.resolve("by-player");
        if (Files.notExists(byPlayer)) return;
        try (var players = Files.newDirectoryStream(byPlayer, Files::isDirectory)) {
            for (Path directory : players) {
                checkRunning();
                UUID player;
                try {
                    player = UUID.fromString(directory.getFileName().toString());
                } catch (IllegalArgumentException invalid) {
                    LOGGER.warn("Skipping invalid mahjong replay directory {}", directory, invalid);
                    continue;
                }
                importPlayer(directory, player);
            }
        }
    }

    private void importPlayer(Path directory, UUID player) throws IOException, InterruptedException {
        var updates = new ArrayList<StatisticsStore.Update>();
        try (var headers = Files.newDirectoryStream(directory, "*.json")) {
            for (Path header : headers) {
                checkRunning();
                try {
                    UUID matchId = fileId(header);
                    if (Files.exists(directory.resolve(matchId + ".deleted"))) continue;
                    Path canonical = replayRoot.resolve(matchId + ".json");
                    var file = Files.readAttributes(canonical, BasicFileAttributes.class);
                    if (!file.isRegularFile() || file.size() > ReplayStore.MAX_BYTES)
                        throw new IllegalArgumentException("Invalid replay file or size");
                    var match = ReplayCodec.decode(Files.readString(canonical), ReplayMatch.class);
                    if (match == null || !match.id().equals(matchId) || match.handCount() == 0)
                        throw new IllegalArgumentException("Invalid replay match");
                    var summary = MatchSummary.of(match, player);
                    if (summary != null)
                        updates.add(new StatisticsStore.Update(match.participants().get(summary.seat()).name(), summary));
                } catch (NoSuchFileException | CharacterCodingException | RuntimeException failure) {
                    LOGGER.warn("Skipping mahjong statistics import for {}", header, failure);
                }
            }
        }
        if (!updates.isEmpty()) store.upsert(player, updates);
    }

    private Map<UUID, StatisticsIndex.PlayerEntry> readIndex() throws IOException, InterruptedException {
        var entries = new HashMap<UUID, StatisticsIndex.PlayerEntry>();
        if (!Files.notExists(statisticsRoot)) try (var files = Files.newDirectoryStream(statisticsRoot, "*.json")) {
            for (Path file : files) {
                checkRunning();
                UUID player;
                try {
                    player = fileId(file);
                } catch (IllegalArgumentException invalid) {
                    LOGGER.warn("Skipping invalid mahjong statistics archive filename {}", file, invalid);
                    continue;
                }
                var archive = store.load(player);
                if (archive != null) entries.put(player, StatisticsIndex.PlayerEntry.of(archive));
            }
        }
        return entries;
    }

    private static void checkRunning() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private static UUID fileId(Path file) {
        String name = file.getFileName().toString();
        return UUID.fromString(name.substring(0, name.length() - ".json".length()));
    }
}
