package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.StatisticsStore.Revision;

/** A world-owned queue bridges the table save and the worker's per-player writes. */
final class StatisticsPersistence {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final long IMPORT_RETRY_NANOS = TimeUnit.SECONDS.toNanos(10);

    private record Update(UUID player, String name, MatchSummary summary) {
        Update {
            if (player == null || name == null || ReplayMatch.isBlankName(name) || name.length() > 128 || summary == null)
                throw new IllegalArgumentException("Invalid pending statistics update");
        }
    }

    private record Work(UUID id, Revision revision, List<Update> updates) {
        Work {
            updates = List.copyOf(updates);
            if (id == null || revision == null || revision.hands() < 1 || updates.isEmpty() || updates.size() > 4
                || updates.stream().map(Update::player).distinct().count() != updates.size()
                || updates.stream().anyMatch(update -> !id.equals(update.summary().matchId())
                    || !revision.equals(new Revision(update.summary()))))
                throw new IllegalArgumentException("Invalid pending statistics work");
        }
    }

    private static final class Progress {
        Revision journaled;
        Revision applied;
    }

    private static final class Submission {
        final ReplayMatch match;
        final Revision revision;
        Progress progress;
        boolean replaySaved;
        boolean writeFailed;

        Submission(ReplayMatch match) {
            this.match = match;
            revision = new Revision(match.handCount(), match.complete(), match.updatedAt());
        }

        boolean statisticsSaved() {
            return progress != null && progress.applied != null && progress.applied.compareTo(revision) >= 0;
        }
    }

    private final Path queue;
    private final Gson json;
    private final StatisticsStore store;
    private final StatisticsIndex index;
    private final StatisticsImport backfill;
    private final Executor server;

    // Only the server thread accesses table receipts and acknowledges session queues.
    private final Map<TableSession, Map<UUID, Submission>> tables = new WeakHashMap<>();
    private final Set<UUID> oversized = new HashSet<>();
    // Journal reads, replacement and conditional deletion share a lock. Player writes run outside it.
    private final Map<UUID, Progress> journal = new HashMap<>();
    private final Set<Path> failed = new HashSet<>();
    private boolean initialized;
    private long nextImportRetry = System.nanoTime();
    private volatile boolean stopped;

    StatisticsPersistence(Path data, Gson json, StatisticsStore store, StatisticsIndex index, Executor server) {
        queue = data.resolve("statistics-pending");
        this.json = json;
        this.store = store;
        this.index = index;
        this.server = server;
        backfill = new StatisticsImport(store, data);
    }

    void stop() { stopped = true; }

    void retainOnRemoval(TableSession game) {
        retain(game, true);
    }

    static void logRemovalFailure(ReplayMatch match, Exception failure) {
        var players = match.participants().stream().filter(player -> !player.bot()).map(ReplayMatch.Participant::id).toList();
        if (!players.isEmpty())
            LOGGER.error("Cannot journal mahjong statistics during table removal for match {} and players {}",
                match.id(), players, failure);
    }

    private boolean retain(TableSession game, boolean removing) {
        var pending = game.pendingReplays();
        if (pending.isEmpty()) return true;
        var submitted = tables.computeIfAbsent(game, ignored -> new HashMap<>());
        boolean retained = true;
        for (var match : pending) {
            var submission = submitted.get(match.id());
            if (submission == null || submission.match != match) {
                submission = new Submission(match);
                submitted.put(match.id(), submission);
            }
            if (submission.progress != null) continue;
            try {
                submission.progress = enqueue(submission);
            } catch (IOException | RuntimeException failure) {
                retained = false;
                if (removing) {
                    logRemovalFailure(match, failure);
                } else {
                    if (failure instanceof RuntimeException runtime) throw runtime;
                    if (!submission.writeFailed)
                        LOGGER.warn("Cannot journal pending mahjong statistics for {}; the table will retry", match.id(), failure);
                    submission.writeFailed = true;
                }
            }
        }
        return retained;
    }

    boolean flush(TableSession game, ReplayStore replays) throws IOException {
        IOException writeFailure = retain(game, false) ? null : new IOException("Pending mahjong statistics could not be journaled");
        var submitted = tables.get(game);
        if (submitted == null) return false;
        boolean changed = false;
        for (var match : game.pendingReplays()) {
            var submission = submitted.get(match.id());
            if (replays != null && !submission.replaySaved && !oversized.contains(match.id())) {
                try {
                    replays.save(match);
                    submission.replaySaved = true;
                } catch (ReplayStore.Oversized failure) {
                    oversized.add(match.id());
                    LOGGER.warn("Cannot archive oversized mahjong replay {}", match.id(), failure);
                } catch (IOException failure) {
                    if (writeFailure == null) writeFailure = failure;
                    else writeFailure.addSuppressed(failure);
                    continue;
                }
            }
            if (!submission.statisticsSaved()) continue;
            game.acknowledgeReplay(match.id());
            submitted.remove(match.id());
            changed = true;
        }
        if (submitted.isEmpty()) tables.remove(game);
        if (writeFailure != null) throw writeFailure;
        return changed;
    }

    private Progress enqueue(Submission submission) throws IOException {
        ReplayMatch match = submission.match;
        if (match.participants().stream().allMatch(ReplayMatch.Participant::bot)) {
            var progress = new Progress();
            progress.applied = submission.revision;
            return progress;
        }
        Path file = queue.resolve(match.id() + ".json");
        synchronized (journal) {
            var progress = journal.get(match.id());
            if (progress == null && Files.isDirectory(queue)) {
                readPending(file);
                progress = journal.get(match.id());
            }
            if (progress != null && progress.journaled.compareTo(submission.revision) >= 0) return progress;
        }
        var updates = new ArrayList<Update>();
        for (var participant : match.participants()) if (!participant.bot()) {
            var summary = MatchSummary.of(match, participant.id());
            updates.add(new Update(participant.id(), participant.name(), summary));
        }
        var work = new Work(match.id(), submission.revision, updates);
        byte[] contents = json.toJson(work).getBytes(StandardCharsets.UTF_8);
        synchronized (journal) {
            ReplayStore.atomicWrite(file, contents);
            var progress = journal.computeIfAbsent(match.id(), ignored -> new Progress());
            progress.journaled = work.revision();
            return progress;
        }
    }

    void cleanTemporaries(Path data) {
        for (var directory : List.of(data.resolve("statistics"), queue)) {
            if (Files.notExists(directory)) continue;
            try (var files = Files.newDirectoryStream(directory, ".mchjong-*.tmp")) {
                for (var file : files) if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    Files.deleteIfExists(file);
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Cannot clean abandoned mahjong statistics temporaries in {}", directory, failure);
            }
        }
    }

    void tick() {
        drain();
        if (stopped || initialized || System.nanoTime() - nextImportRetry < 0) return;
        try {
            initialize();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot finish loading mahjong statistics; the server will retry", failure);
            nextImportRetry = System.nanoTime() + IMPORT_RETRY_NANOS;
        }
    }

    void initialize() throws IOException, InterruptedException {
        var snapshot = backfill.load();
        publish(() -> index.publish(snapshot));
        initialized = true;
    }

    void drain() {
        if (stopped || Files.notExists(queue)) return;
        try (var files = Files.newDirectoryStream(queue, "*.json")) {
            for (Path file : files) {
                if (stopped) return;
                try {
                    apply(file);
                    failed.remove(file);
                } catch (IOException | RuntimeException failure) {
                    logFailure(file, failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            logFailure(queue, failure);
            return;
        }
        failed.remove(queue);
    }

    private void apply(Path file) throws IOException {
        Work work;
        Progress progress;
        synchronized (journal) {
            work = readPending(file);
            if (work == null) return;
            progress = journal.get(work.id());
        }
        for (var update : work.updates()) {
            if (stopped) return;
            var write = store.upsert(update.player(), List.of(new StatisticsStore.Update(update.name(), update.summary())));
            if (write.changed()) publish(() -> index.upsert(update.player(), write.archive(), update.summary()));
        }
        synchronized (journal) {
            if (work.revision().equals(progress.journaled)) {
                Files.deleteIfExists(file);
                journal.remove(work.id());
            }
        }
        publish(() -> progress.applied = work.revision());
    }

    private Work readPending(Path file) throws IOException {
        try {
            var work = json.fromJson(Files.readString(file), Work.class);
            if (work == null || !file.getFileName().toString().equals(work.id() + ".json"))
                throw new IllegalArgumentException("Pending statistics filename does not match its contents");
            journal.computeIfAbsent(work.id(), ignored -> new Progress()).journaled = work.revision();
            return work;
        } catch (NoSuchFileException missing) {
            return null;
        } catch (CharacterCodingException | RuntimeException malformed) {
            if (MahjongVariant.UnknownName.caused(malformed)) return null;
            var invalid = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".invalid");
            Files.move(file, invalid, StandardCopyOption.ATOMIC_MOVE);
            LOGGER.warn("Quarantined malformed mahjong statistics journal {}", invalid, malformed);
            return null;
        }
    }

    private void publish(Runnable task) {
        if (!stopped) server.execute(() -> {
            if (!stopped) task.run();
        });
    }

    private void logFailure(Path path, Exception failure) {
        if (failed.add(path)) LOGGER.warn("Cannot apply pending mahjong statistics from {}; the server will retry", path, failure);
    }
}
