package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.StatisticsStore.Revision;

/** A world-owned queue bridges the table save and the worker's per-player writes. */
final class StatisticsPersistence {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final long IMPORT_RETRY_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final long REPLAY_RETRY_NANOS = TimeUnit.SECONDS.toNanos(60);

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

    private record PendingWork(Path file, Work work, Progress progress) {}
    private record ReplayRetry(FileTime modified, long retryAt) {}

    private static final class Progress {
        Revision journaled;
        Revision applied;
    }

    private static final class Submission {
        final ReplayMatch match;
        final Revision revision;
        Progress progress;
        boolean replaySaved;
        boolean replayQueued;
        long replayRetryAt;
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
    private final Path replayQueue;
    private final Gson json;
    private final StatisticsStore store;
    private final StatisticsIndex index;
    private final StatisticsImport backfill;
    private final ReplayStore replayStore;
    private final Executor server;
    private final Executor worker;

    // Only the server thread accesses table receipts and acknowledges session queues.
    private final Map<TableSession, Map<UUID, Submission>> tables = new WeakHashMap<>();
    private final Set<UUID> oversized = new HashSet<>();
    // Journal reads, replacement and conditional deletion share a lock. Player writes run outside it.
    private final Map<UUID, Progress> journal = new HashMap<>();
    private final Object replayJournal = new Object();
    private final Set<Path> failed = new HashSet<>();
    private final Map<Path, FileTime> unavailable = new HashMap<>();
    private final Map<Path, ReplayRetry> replayRetries = new HashMap<>();
    private boolean initialized;
    private long nextImportRetry = System.nanoTime();
    private volatile boolean stopped;

    StatisticsPersistence(Path data, Gson json, StatisticsStore store, StatisticsIndex index, Executor server) {
        this(data, json, store, index, server, Runnable::run, new ReplayStore(data.resolve("replays")));
    }

    StatisticsPersistence(Path data, Gson json, StatisticsStore store, StatisticsIndex index,
                          Executor server, Executor worker) {
        this(data, json, store, index, server, worker, null);
    }

    StatisticsPersistence(Path data, Gson json, StatisticsStore store, StatisticsIndex index,
                          Executor server, Executor worker, ReplayStore replayStore) {
        queue = data.resolve("statistics-pending");
        replayQueue = data.resolve("replays-pending");
        this.json = json;
        this.store = store;
        this.index = index;
        this.server = server;
        this.worker = worker;
        this.replayStore = replayStore;
        backfill = new StatisticsImport(store, data);
    }

    void stop() { stopped = true; }

    void retainOnRemoval(TableSession game) {
        retainOnRemoval(game, null);
    }

    void retainOnRemoval(TableSession game, ReplayStore replays) {
        if (!VariantDefinitions.keepsRecords(game.variant())) return;
        retain(game, true);
        if (replays == null) return;
        var pending = game.pendingReplays();
        if (pending.isEmpty()) return;
        var submitted = tables.get(game);
        for (var match : pending) {
            if (match.handCount() == 0 || match.participants().stream().allMatch(ReplayMatch.Participant::bot)
                || oversized.contains(match.id())) continue;
            var submission = submitted == null ? null : submitted.get(match.id());
            if (submission != null && submission.match == match && submission.replaySaved) continue;
            try {
                journalReplay(match);
            } catch (IOException | RuntimeException failure) {
                LOGGER.error("Cannot journal mahjong replay during table removal for match {}", match.id(), failure);
            }
        }
    }

    private void journalReplay(ReplayMatch match) throws IOException {
        byte[] contents = ReplayCodec.encode(match).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (contents.length > ReplayStore.MAX_BYTES) {
            oversized.add(match.id());
            LOGGER.warn("Cannot journal oversized mahjong replay {} during table removal", match.id());
            return;
        }
        Revision revision = new Revision(match.handCount(), match.complete(), match.updatedAt());
        Path file = replayQueue.resolve(match.id() + ".json");
        synchronized (replayJournal) {
            if (Files.isRegularFile(file)) {
                try {
                    ReplayMatch existing = ReplayCodec.decode(Files.readString(file), ReplayMatch.class);
                    if (existing != null && existing.id().equals(match.id())
                        && new Revision(existing.handCount(), existing.complete(), existing.updatedAt()).compareTo(revision) >= 0)
                        return;
                } catch (IOException | RuntimeException ignored) {}
            }
            ReplayStore.atomicWrite(file, contents);
        }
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
        if (!VariantDefinitions.keepsRecords(game.variant())) return false;
        IOException writeFailure = retain(game, false) ? null : new IOException("Pending mahjong statistics could not be journaled");
        var submitted = tables.get(game);
        if (submitted == null) return false;
        boolean changed = false;
        for (var match : game.pendingReplays()) {
            var submission = submitted.get(match.id());
            if (replays != null && !submission.replaySaved && !submission.replayQueued
                && !oversized.contains(match.id()) && System.nanoTime() - submission.replayRetryAt >= 0 && !stopped) {
                submission.replayQueued = true;
                final var pendingSubmission = submission;
                try {
                    worker.execute(() -> saveReplay(replays, match, pendingSubmission));
                } catch (RejectedExecutionException ignored) {
                    pendingSubmission.replayQueued = false;
                }
            }
            if (replays != null && !submission.replaySaved && !oversized.contains(match.id())) continue;
            if (!submission.statisticsSaved()) continue;
            game.acknowledgeReplay(match.id());
            submitted.remove(match.id());
            changed = true;
        }
        if (submitted.isEmpty()) tables.remove(game);
        if (writeFailure != null) throw writeFailure;
        return changed;
    }

    private void saveReplay(ReplayStore replays, ReplayMatch match, Submission submission) {
        if (stopped) return;
        try {
            replays.save(match);
            publish(() -> {
                submission.replaySaved = true;
                submission.replayQueued = false;
            });
        } catch (ReplayStore.Oversized failure) {
            LOGGER.warn("Cannot archive oversized mahjong replay {}", match.id(), failure);
            publish(() -> {
                oversized.add(match.id());
                submission.replayQueued = false;
            });
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot archive mahjong replay {}; the table will retry", match.id(), failure);
            publish(() -> {
                submission.replayQueued = false;
                submission.replayRetryAt = System.nanoTime() + REPLAY_RETRY_NANOS;
            });
        }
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
            if (summary != null) updates.add(new Update(participant.id(), participant.name(), summary));
        }
        if (updates.isEmpty()) {
            var progress = new Progress();
            progress.applied = submission.revision;
            return progress;
        }
        var work = new Work(match.id(), submission.revision, updates);
        byte[] contents = json.toJson(work).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        synchronized (journal) {
            ReplayStore.atomicWrite(file, contents);
            var progress = journal.computeIfAbsent(match.id(), ignored -> new Progress());
            progress.journaled = work.revision();
            return progress;
        }
    }

    void cleanTemporaries(Path data) {
        for (var directory : List.of(data.resolve("statistics"), queue, replayQueue)) {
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
        drainPendingStatistics();
        drainPendingReplays();
    }

    private void drainPendingStatistics() {
        if (stopped || Files.notExists(queue)) return;
        var seen = new HashSet<Path>();
        var pending = new ArrayList<PendingWork>();
        try (var files = Files.newDirectoryStream(queue, "*.json")) {
            for (Path file : files) {
                if (stopped) return;
                seen.add(file);
                try {
                    FileTime cached = unavailable.get(file);
                    if (cached != null && cached.equals(Files.getLastModifiedTime(file))) continue;
                    Work work;
                    Progress progress;
                    synchronized (journal) {
                        work = readPending(file);
                        if (work == null) continue;
                        progress = journal.get(work.id());
                    }
                    unavailable.remove(file);
                    pending.add(new PendingWork(file, work, progress));
                } catch (IOException | RuntimeException failure) {
                    logFailure(file, failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            logFailure(queue, failure);
            return;
        }
        failed.remove(queue);
        unavailable.keySet().removeIf(path -> queue.equals(path.getParent()) && !seen.contains(path));
        if (pending.isEmpty()) return;

        var byPlayer = new LinkedHashMap<UUID, List<StatisticsStore.Update>>();
        var summariesByPlayer = new LinkedHashMap<UUID, List<MatchSummary>>();
        var workFailures = new HashMap<Path, Exception>();
        for (var item : pending) {
            for (var update : item.work().updates()) {
                byPlayer.computeIfAbsent(update.player(), ignored -> new ArrayList<>())
                    .add(new StatisticsStore.Update(update.name(), update.summary()));
                summariesByPlayer.computeIfAbsent(update.player(), ignored -> new ArrayList<>())
                    .add(update.summary());
            }
        }
        var failedPlayers = new HashSet<UUID>();
        for (var entry : byPlayer.entrySet()) {
            if (stopped) return;
            UUID player = entry.getKey();
            try {
                var write = store.upsert(player, entry.getValue());
                var touched = List.copyOf(summariesByPlayer.get(player));
                if (write.changed()) publish(() -> index.upsert(player, write.archive(), touched));
            } catch (IOException | RuntimeException failure) {
                failedPlayers.add(player);
                for (var item : pending) {
                    if (item.work().updates().stream().anyMatch(u -> u.player().equals(player)))
                        workFailures.putIfAbsent(item.file(), failure);
                }
            }
        }
        for (var item : pending) {
            if (stopped) return;
            if (item.work().updates().stream().anyMatch(u -> failedPlayers.contains(u.player()))) {
                logFailure(item.file(), workFailures.get(item.file()));
                continue;
            }
            try {
                synchronized (journal) {
                    if (item.work().revision().equals(item.progress().journaled)) {
                        Files.deleteIfExists(item.file());
                        journal.remove(item.work().id());
                    }
                }
                publish(() -> item.progress().applied = item.work().revision());
                failed.remove(item.file());
            } catch (IOException | RuntimeException failure) {
                logFailure(item.file(), failure);
            }
        }
    }

    private void drainPendingReplays() {
        if (stopped || replayStore == null || Files.notExists(replayQueue)) return;
        var seen = new HashSet<Path>();
        try (var files = Files.newDirectoryStream(replayQueue, "*.json")) {
            for (Path file : files) {
                if (stopped) return;
                seen.add(file);
                try {
                    FileTime modified = Files.getLastModifiedTime(file);
                    var retry = replayRetries.get(file);
                    if (retry != null) {
                        if (modified.equals(retry.modified()) && System.nanoTime() - retry.retryAt() < 0) continue;
                        replayRetries.remove(file);
                    }
                    FileTime cached = unavailable.get(file);
                    if (cached != null && cached.equals(modified)) continue;
                    ReplayMatch match = readPendingReplay(file);
                    if (match == null) continue;
                    unavailable.remove(file);
                    try {
                        replayStore.save(match);
                        deleteUnchangedPendingReplay(file, modified);
                        failed.remove(file);
                    } catch (ReplayStore.Oversized failure) {
                        LOGGER.warn("Cannot archive oversized pending mahjong replay {}", match.id(), failure);
                        deleteUnchangedPendingReplay(file, modified);
                        failed.remove(file);
                    } catch (IOException | RuntimeException failure) {
                        replayRetries.put(file, new ReplayRetry(modified, System.nanoTime() + REPLAY_RETRY_NANOS));
                        logFailure(file, failure);
                    }
                } catch (IOException | RuntimeException failure) {
                    logFailure(file, failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            logFailure(replayQueue, failure);
            return;
        }
        failed.remove(replayQueue);
        replayRetries.keySet().retainAll(seen);
        unavailable.keySet().removeIf(path -> replayQueue.equals(path.getParent()) && !seen.contains(path));
    }

    private ReplayMatch readPendingReplay(Path file) throws IOException {
        synchronized (replayJournal) {
            if (!Files.isRegularFile(file)) return null;
            try {
                ReplayMatch match = ReplayCodec.decode(Files.readString(file), ReplayMatch.class);
                if (match == null || !file.getFileName().toString().equals(match.id() + ".json"))
                    throw new IllegalArgumentException("Pending replay filename does not match its contents");
                return match;
            } catch (NoSuchFileException missing) {
                return null;
            } catch (CharacterCodingException | RuntimeException malformed) {
                if (MahjongVariant.UnknownName.caused(malformed)) {
                    unavailable.put(file, Files.getLastModifiedTime(file));
                    return null;
                }
                var invalid = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".invalid");
                Files.move(file, invalid, StandardCopyOption.ATOMIC_MOVE);
                LOGGER.warn("Quarantined malformed mahjong replay journal {}", invalid, malformed);
                return null;
            }
        }
    }

    private void deleteUnchangedPendingReplay(Path file, FileTime expectedModified) throws IOException {
        synchronized (replayJournal) {
            if (Files.isRegularFile(file) && Files.getLastModifiedTime(file).equals(expectedModified))
                Files.deleteIfExists(file);
        }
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
            if (MahjongVariant.UnknownName.caused(malformed)) {
                unavailable.put(file, Files.getLastModifiedTime(file));
                return null;
            }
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
