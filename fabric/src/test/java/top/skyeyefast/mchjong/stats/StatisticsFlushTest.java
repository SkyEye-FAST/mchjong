package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.BotDifficulty;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrAction;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.TableParticipant;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.WorldPolicy;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.replay.ReplayStore;
import static org.junit.jupiter.api.Assertions.*;

class StatisticsFlushTest {
    @TempDir Path directory;
    private final Gson json = new Gson();

    private McrSession pendingSession() {
        UUID table = new UUID(31, 1);
        var ids = List.of(new UUID(32, 1), new UUID(32, 2), new UUID(32, 3), new UUID(32, 4));
        UUID owner = ids.getFirst();
        var roster = List.of(new TableParticipant(owner, "East"), new TableParticipant(ids.get(1), "South"),
            new TableParticipant(ids.get(2), "West"),
            new TableParticipant(ids.get(3), "North", true, false, BotDifficulty.EASY, null, true));
        var session = McrSession.start(table, roster, 711, Tile.standard144Set());
        session.configureWorld(new WorldPolicy(true, false, true, 5000, false, true, true, true, null));
        session.synchronizeSeats(Map.of(owner, 0, ids.get(1), 1, ids.get(2), 2));
        for (int step = 0; step < 1000 && session.pendingReplays().isEmpty(); step++) {
            for (int seat = 0; seat < 3; seat++) {
                var view = session.view(ids.get(seat));
                var options = view.game().actions();
                if (options.isEmpty()) continue;
                int drawn = view.game().seats().get(seat).drawn();
                int choice = 0;
                for (int i = 0; i < options.size(); i++) {
                    var action = options.get(i);
                    if (action.type() == McrAction.Type.PASS || action.type() == McrAction.Type.DISCARD && action.tiles().getFirst() == drawn) {
                        choice = i;
                        break;
                    }
                }
                assertTrue(session.act(ids.get(seat), table, view.incarnation(), view.game().decision(), choice));
                break;
            }
            session.tick();
        }
        assertTrue(session.hasPendingSideEffects());
        return session;
    }

    @Test void disabledReplayFlushStillRecordsStatisticsAndClearsTheQueue() throws Exception {
        var session = pendingSession();
        var match = session.pendingReplays().getFirst();
        var owner = match.participants().getFirst().id();
        var store = new StatisticsStore(directory.resolve("statistics"), json);
        var index = new StatisticsIndex(store);
        var publications = new ArrayDeque<Runnable>();
        var persistence = new StatisticsPersistence(directory, json, store, index, publications::add);
        var summary = MatchSummary.of(match, owner);
        assertFalse(persistence.flush(session, null));
        assertNull(store.load(owner));
        persistence.drain();
        assertEquals(List.of(summary), store.load(owner).matches());
        assertFalse(persistence.flush(session, null));
        assertTrue(session.hasPendingSideEffects());
        while (!publications.isEmpty()) publications.remove().run();
        assertTrue(persistence.flush(session, null));
        assertFalse(session.hasPendingSideEffects());
        assertFalse(persistence.flush(session, null));
        assertNull(store.load(match.participants().getLast().id()));

        var profile = index.profile(owner);
        assertTrue(Double.isNaN(profile.entries().getFirst().statistics().readyAtDrawRate()));
        String json = StatisticsServer.JSON.toJson(profile);
        assertTrue(json.contains("\"readyAtDrawRate\":null"));
        assertEquals(profile, StatisticsServer.JSON.fromJson(json, ProfileView.class));

        var leaderboard = index.leaderboard(MahjongVariant.MCR, 4, owner);
        assertEquals(leaderboard, StatisticsServer.JSON.fromJson(StatisticsServer.JSON.toJson(leaderboard), LeaderboardView.class));
        assertEquals(1, leaderboard.boards().getFirst().own().position());
        assertTrue(leaderboard.boards().getFirst().entries().stream().allMatch(entry -> entry.position() == 1));
    }

    @Test void removalDuringFailedFlushLeavesWorkForTheNextServer() throws Exception {
        var session = pendingSession();
        var match = session.pendingReplays().getFirst();
        UUID owner = match.participants().getFirst().id();
        UUID guest = match.participants().get(1).id();
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        Path blocked = Files.createDirectory(statistics.resolve(guest + ".json"));
        var store = new StatisticsStore(statistics, json);
        var persistence = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);
        assertFalse(persistence.flush(session, null));
        persistence.drain();
        assertEquals(List.of(MatchSummary.of(match, owner)), store.load(owner).matches());
        assertTrue(session.hasPendingSideEffects());
        persistence.retainOnRemoval(session);
        persistence.stop();

        Files.delete(blocked);
        var restarted = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);
        restarted.drain();
        for (var player : match.participants()) if (!player.bot())
            assertEquals(List.of(MatchSummary.of(match, player.id())), store.load(player.id()).matches());
        try (var pending = Files.list(directory.resolve("statistics-pending"))) {
            assertEquals(0, pending.count());
        }
    }

    @Test void aStuckStatisticsReceiptDoesNotBlockTheNextReplay() throws Exception {
        var session = pendingSession();
        var first = session.pendingReplays().getFirst();
        var later = pendingSession().pendingReplays().getFirst();
        var state = session.save();
        session = McrSession.restore(new McrSession.State(state.format(), state.room(), state.stock(),
            state.timeControl(), state.clocks(), state.age(), state.game(), state.manualTimeout(), state.replay(),
            state.recorder(), List.of(first, later)));
        var owner = first.participants().getFirst().id();
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        var store = new StatisticsStore(statistics, json);
        var persistence = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);
        assertFalse(persistence.flush(session, null));
        Files.createDirectory(statistics.resolve(first.participants().get(1).id() + ".json"));
        persistence.drain();

        var replays = new ReplayStore(directory.resolve("replays"));
        assertFalse(persistence.flush(session, replays));
        assertEquals(first, replays.load(owner, first.id()));
        assertEquals(later, replays.load(owner, later.id()));
        assertEquals(List.of(first, later), session.pendingReplays());
    }

    @Test void failedArchiveImportWithholdsTheMarkerAndIndexUntilRetrySucceeds() throws Exception {
        var match = pendingSession().pendingReplays().getFirst();
        UUID owner = match.participants().getFirst().id();
        Path replays = directory.resolve("replays");
        new ReplayStore(replays).save(match);
        UUID malformed = UUID.randomUUID();
        Files.writeString(replays.resolve("by-player").resolve(owner.toString()).resolve(malformed + ".json"), "");
        Files.write(replays.resolve(malformed + ".json"), new byte[]{(byte) 0xFF});
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        Path blocked = Files.createDirectory(statistics.resolve(owner + ".json"));
        Path marker = statistics.resolve("imported");
        var store = new StatisticsStore(statistics, json);
        var index = new StatisticsIndex(store);
        var persistence = new StatisticsPersistence(directory, json, store, index, Runnable::run);

        assertThrows(IOException.class, persistence::initialize);
        assertFalse(index.ready());
        assertFalse(Files.exists(marker));

        Files.delete(blocked);
        persistence.initialize();
        assertTrue(Files.isRegularFile(marker));
        assertTrue(index.ready());
        assertEquals(List.of(MatchSummary.of(match, owner)), store.load(owner).matches());
        assertEquals(owner, index.find("East"));
    }

    @Test void malformedArchiveIsQuarantinedWithoutStallingIndexOrFlush() throws Exception {
        var session = pendingSession();
        var match = session.pendingReplays().getFirst();
        UUID owner = match.participants().getFirst().id();
        UUID guest = match.participants().get(1).id();
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        Files.writeString(statistics.resolve(owner + ".json"), "{not json");
        var store = new StatisticsStore(statistics, json);
        var index = new StatisticsIndex(store);
        var persistence = new StatisticsPersistence(directory, json, store, index, Runnable::run);

        persistence.initialize();
        assertTrue(index.ready());
        assertNull(store.load(owner));
        try (var archived = Files.list(statistics)) {
            assertEquals(List.of(), archived.filter(p -> p.getFileName().toString().equals(owner + ".json")).toList());
        }
        try (var quarantined = Files.list(statistics)) {
            assertEquals(1, quarantined.filter(p -> p.getFileName().toString().startsWith(owner + ".json.")
                && p.getFileName().toString().endsWith(".invalid")).count());
        }

        Files.writeString(statistics.resolve(guest + ".json"), "{\"format\":1,\"name\":\"\",\"matches\":[]}");
        assertFalse(persistence.flush(session, null));
        persistence.drain();
        assertTrue(persistence.flush(session, null));
        assertFalse(session.hasPendingSideEffects());
        assertEquals(List.of(MatchSummary.of(match, owner)), store.load(owner).matches());
        assertEquals(List.of(MatchSummary.of(match, guest)), store.load(guest).matches());
        try (var quarantined = Files.list(statistics)) {
            assertEquals(1, quarantined.filter(p -> p.getFileName().toString().startsWith(guest + ".json.")
                && p.getFileName().toString().endsWith(".invalid")).count());
        }
    }

    @Test void loadsLegacy0120StatisticsArchiveAndBuildsProfile() throws Exception {
        UUID player = new UUID(1, 1);
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        try (var input = StatisticsFlushTest.class.getResourceAsStream("/legacy-replays/statistics-archive.json")) {
            Files.copy(java.util.Objects.requireNonNull(input), statistics.resolve(player + ".json"));
        }
        var store = new StatisticsStore(statistics, json);
        var index = new StatisticsIndex(store);
        var persistence = new StatisticsPersistence(directory, json, store, index, Runnable::run);
        persistence.initialize();
        assertTrue(index.ready());
        var loaded = store.load(player);
        assertNotNull(loaded);
        assertEquals(1, loaded.matches().size());
        var profile = index.profile(player);
        assertNotNull(profile);
        assertEquals(1, profile.totalMatches());
        assertEquals("Player 0", profile.name());
    }

    @Test void failedReplayWritesWaitForRetryUnlessTheJournalChanges() throws Exception {
        var session = pendingSession();
        var match = session.pendingReplays().getFirst();
        var store = new StatisticsStore(directory.resolve("statistics"), json);
        var persistence = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);
        var blocked = Files.createFile(directory.resolve("replays"));
        var replays = new ReplayStore(blocked);
        persistence.retainOnRemoval(session, replays);
        persistence.drain();
        Files.delete(blocked);
        persistence.drain();
        var pending = directory.resolve("replays-pending").resolve(match.id() + ".json");
        assertTrue(Files.exists(pending));
        Files.setLastModifiedTime(pending, java.nio.file.attribute.FileTime.fromMillis(1000));
        persistence.drain();
        assertFalse(Files.exists(pending));
        assertEquals(match, replays.load(match.participants().getFirst().id(), match.id()));
    }

    @Test void removalJournalsPendingReplayForDrainAfterTableRemoval() throws Exception {
        var session = pendingSession();
        var match = session.pendingReplays().getFirst();
        UUID owner = match.participants().getFirst().id();
        Path statistics = Files.createDirectory(directory.resolve("statistics"));
        var store = new StatisticsStore(statistics, json);
        var replays = new ReplayStore(directory.resolve("replays"));
        var persistence = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);

        persistence.retainOnRemoval(session, replays);
        persistence.stop();
        assertThrows(IOException.class, () -> replays.load(owner, match.id()));

        var restarted = new StatisticsPersistence(directory, json, store, new StatisticsIndex(store), Runnable::run);
        restarted.drain();
        assertEquals(match, replays.load(owner, match.id()));
        try (var pending = Files.list(directory.resolve("replays-pending"))) {
            assertEquals(0, pending.count());
        }
    }
}
