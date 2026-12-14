package top.skyeyefast.mchjong.replay;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayHand;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.ReplayWall;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.SichuanAction;
import top.skyeyefast.mchjong.engine.SichuanGame;
import top.skyeyefast.mchjong.engine.SichuanPreset;
import top.skyeyefast.mchjong.engine.SichuanReplay;
import top.skyeyefast.mchjong.engine.SichuanReplayRecorder;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.TaiwanAction;
import top.skyeyefast.mchjong.engine.TaiwanGame;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanPreset;
import top.skyeyefast.mchjong.engine.TaiwanReplay;
import top.skyeyefast.mchjong.engine.TaiwanReplayRecorder;
import top.skyeyefast.mchjong.engine.YakuCondition;
import top.skyeyefast.mchjong.engine.YakuSelection;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.stats.StatisticsStore;
import static org.junit.jupiter.api.Assertions.*;

class ReplayStoreTest {
    @TempDir Path directory;
    private final Gson json = new Gson();
    private final UUID owner = new UUID(1, 1), other = new UUID(1, 2), bot = new UUID(1, 3);

    private ReplayMatch match(UUID id, int hands) {
        return match(id, hands, false);
    }

    private ReplayMatch match(UUID id, int hands, boolean complete) {
        var players = List.of(new ReplayMatch.Participant(owner, "Owner", false),
            new ReplayMatch.Participant(other, "Guest", false), new ReplayMatch.Participant(bot, "Bot", true));
        List<List<Integer>> dealt = new ArrayList<>();
        List<RiichiView.Seat> seats = new ArrayList<>();
        var available = Tile.set(true);
        for (int seat = 0; seat < 3; seat++) {
            var tiles = List.copyOf(available.subList(seat * 13, (seat + 1) * 13));
            dealt.add(tiles);
            seats.add(new RiichiView.Seat(false, players.get(seat).name(), true, seat == 2, false, 35000, tiles, Tile.ABSENT,
                List.of(), List.of(), List.of(), false, false, false));
        }
        var wall = wall();
        var records = IntStream.range(0, hands).mapToObj(number -> new ReplayHand(number + 1, 0, 0, number, 0,
            List.of(35000,35000,35000), dealt, List.of(132), wall, List.of(), List.of(), seats, List.of(), "nine_terminals",
            List.of(0,0,0), List.of(132), List.of(),
            complete && number + 1 == hands ? List.of(10.0, 0.0, -10.0) : List.of(),
            complete && number + 1 == hands ? List.of(1, 2, 3) : List.of(), List.of())).toList();
        return new ReplayMatch(id, new UUID(2, 1), 1, 2, players, MahjongVariant.RIICHI, complete,
            new RiichiReplay(RiichiPreset.TENHOU_3.config(), 0, top.skyeyefast.mchjong.engine.RedFives.THREE, records));
    }

    private ReplayWall wall() {
        var tiles = Tile.set(true);
        int end = tiles.size();
        return new ReplayWall(tiles, 0, IntStream.range(0, RiichiPreset.TENHOU_3.replacementCapacity())
            .map(i -> end - 1 - i % 4).boxed().toList(),
            List.of(end - 5, end - 7, end - 9, end - 11, end - 13),
            List.of(end - 6, end - 8, end - 10, end - 12, end - 14));
    }

    @Test void onlyHumanParticipantsAreIndexedAndAuthorizedEvenWithAForgedIndex() throws Exception {
        var store = new ReplayStore(directory);
        var match = match(UUID.randomUUID(), 1);
        store.save(match);
        assertEquals(match, store.load(owner, match.id()));
        assertEquals(match, store.load(other, match.id()));
        assertTrue(store.list(bot, 0, "", false).matches().isEmpty());
        UUID stranger = UUID.randomUUID();
        assertThrows(IOException.class, () -> store.load(stranger, match.id()));
        Path forged = directory.resolve("by-player").resolve(stranger.toString()).resolve(match.id() + ".json");
        Files.createDirectories(forged.getParent());
        Files.copy(directory.resolve("by-player").resolve(owner.toString()).resolve(match.id() + ".json"), forged);
        assertThrows(IOException.class, () -> store.load(stranger, match.id()));
        assertThrows(IOException.class, () -> store.load(bot, match.id()));
        assertThrows(IOException.class, () -> store.delete(stranger, match.id()));
        assertThrows(IOException.class, () -> store.delete(bot, match.id()));
        assertFalse(Files.exists(forged.resolveSibling(match.id() + ".deleted")));
        assertEquals(match, store.load(owner, match.id()));
    }

    @Test void largeCustomAwardDefinitionsSurviveListingAndLoadingAfterRestart() throws Exception {
        var base = match(UUID.randomUUID(), 1);
        var replay = base.payload(RiichiReplay.class);
        var name = new YakuSet.Text("Award", "Award", "Award", "Award");
        var text = "Description ".repeat(25);
        var description = new YakuSet.Text(text, text, text, text);
        var closed = new YakuCondition(YakuCondition.Type.CLOSED, List.of(), List.of("true"), 0, 0);
        var reward = new YakuSet.Reward(YakuSet.RewardType.HAN, 1, 0);
        var awards = IntStream.range(0, 12).mapToObj(i ->
            new YakuSet.Definition("test:award" + i, name, description, closed, reward, List.of())).toList();
        var selection = YakuSelection.of(new YakuSet("test:large", base.variant(), name, awards));
        var match = new ReplayMatch(base.id(), base.tableId(), base.startedAt(), base.updatedAt(),
            base.participants(), base.variant(), false, new RiichiReplay(replay.rules().withYakuSelection(selection),
                replay.initialDealer(), replay.redFives(), replay.hands()));
        new ReplayStore(directory).save(match);
        var restarted = new ReplayStore(directory);
        assertEquals(List.of(match.header()), restarted.list(owner, 0, "", false).matches());
        assertEquals(match, restarted.load(owner, match.id()));
    }

    @Test void aLaterFinishedHandReplacesTheArchiveWithoutLeakingAnActiveHand() throws Exception {
        var store = new ReplayStore(directory);
        UUID id = UUID.randomUUID();
        store.save(match(id, 1));
        var earlier = store.load(owner, id);
        store.save(match(id, 2));
        assertEquals(1, earlier.handCount());
        assertEquals(2, store.load(owner, id).handCount());
        assertEquals(2, store.list(owner, 0, "", false).matches().getFirst().hands());
        String text = Files.readString(directory.resolve(id + ".json"));
        assertFalse(text.contains("\"seed\""));
        assertTrue(text.contains("\"wall\""), "Completed hands retain their sealed physical wall");
        assertFalse(text.contains("\"recorder\""));
        assertFalse(text.contains("\"options\""));
        try (var files = Files.walk(directory)) { assertTrue(files.noneMatch(path -> path.toString().endsWith(".tmp"))); }
    }

    @Test void statisticsUpsertsKeepOneSnapshotAndAtomicallyReplaceThePlayerArchive() throws Exception {
        var store = new StatisticsStore(directory, json);
        UUID id = UUID.randomUUID();
        var imported = MatchSummary.of(match(id, 1), owner);
        var initial = store.upsert(owner, "Owner", imported);
        assertEquals(initial, store.upsert(owner, "Owner", imported));
        assertEquals(List.of(imported), store.load(owner).matches());

        var live = MatchSummary.of(match(id, 2), owner);
        var latest = store.upsert(owner, "Owner", live);
        assertEquals(List.of(live), latest.matches());
        assertEquals(latest, store.upsert(owner, "Owner", imported));
        assertEquals(latest, new StatisticsStore(directory, json).load(owner));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(directory.resolve(owner + ".json")), files.toList());
        }
    }

    @Test void archiveListsArePaginatedAndEmptyMatchesAreNeverSaved() throws Exception {
        var store = new ReplayStore(directory);
        for (int i = 0; i < 13; i++) store.save(match(new UUID(3, i), 1));
        store.save(match(new UUID(3, 0), 1));
        var first = store.list(owner, 0, "", false);
        var second = store.list(owner, 1, "", false);
        assertEquals(12, first.matches().size()); assertTrue(first.more());
        assertEquals(1, second.matches().size()); assertFalse(second.more());
        assertTrue(first.matches().stream().noneMatch(header -> header.id().equals(second.matches().getFirst().id())));
        assertTrue(store.list(owner, 2, "", false).matches().isEmpty());
        assertTrue(store.list(UUID.randomUUID(), 0, "", false).matches().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.list(owner, -1, "", false));
        assertThrows(IllegalArgumentException.class, () -> store.save(match(UUID.randomUUID(), 0)));
    }

    @Test void statisticsKeepUnavailableMatchesWhenRecordingNewOnes() throws Exception {
        var store = new StatisticsStore(directory, json);
        var prior = MatchSummary.of(match(new UUID(4, 1), 1), owner);
        var current = MatchSummary.of(match(new UUID(4, 2), 1), owner);
        store.upsert(owner, "Owner", prior);
        Path archiveFile = directory.resolve(owner + ".json");
        var archive = JsonParser.parseString(Files.readString(archiveFile)).getAsJsonObject();
        var unavailable = archive.getAsJsonArray("matches").get(0).getAsJsonObject();
        unavailable.addProperty("variant", "UNINSTALLED_VARIANT");
        Files.writeString(archiveFile, archive.toString());

        assertNull(store.load(owner));
        assertEquals(List.of(current), store.upsert(owner, "Owner", current).matches());
        assertEquals(List.of(current), store.load(owner).matches());
        var rewritten = JsonParser.parseString(Files.readString(archiveFile)).getAsJsonObject();
        assertEquals(unavailable, rewritten.getAsJsonArray("matches").get(0));

        rewritten.getAsJsonArray("matches").get(0).getAsJsonObject().addProperty("variant", prior.variant().name());
        Files.writeString(archiveFile, rewritten.toString());
        assertEquals(List.of(prior, current), store.load(owner).matches());
    }

    @Test void archiveListSkipsMalformedIndexEntries() throws Exception {
        var store = new ReplayStore(directory);
        var first = match(new UUID(3, 1), 1);
        var second = match(new UUID(3, 2), 1);
        store.save(first);
        store.save(second);
        Path index = directory.resolve("by-player").resolve(owner.toString());
        Files.writeString(index.resolve(new UUID(3, 3) + ".json"), "{broken");

        assertEquals(List.of(first.header(), second.header()), store.list(owner, 0, "", false).matches());
    }

    @Test void unavailableVariantReplaysStayOnDiskAndAreHiddenFromTheBrowser() throws Exception {
        var store = new ReplayStore(directory);
        var available = match(new UUID(3, 1), 1);
        var unavailable = match(new UUID(3, 2), 1);
        store.save(available);
        store.save(unavailable);
        Path archive = directory.resolve(unavailable.id() + ".json");
        Path header = directory.resolve("by-player").resolve(owner.toString()).resolve(unavailable.id() + ".json");
        String originalArchive = Files.readString(archive);
        String originalHeader = Files.readString(header);
        String hiddenArchive = originalArchive.replace("\"variant\":\"RIICHI\"", "\"variant\":\"UNINSTALLED_VARIANT\"");
        String hiddenHeader = originalHeader.replace("\"variant\":\"RIICHI\"", "\"variant\":\"UNINSTALLED_VARIANT\"");
        Files.writeString(archive, hiddenArchive);
        assertThrows(IOException.class, () -> store.load(owner, unavailable.id()));
        Files.writeString(header, hiddenHeader);
        assertEquals(List.of(available.header()), store.list(owner, 0, "", false).matches());
        Files.writeString(archive, originalArchive);
        assertThrows(IOException.class, () -> store.load(owner, unavailable.id()));
        Files.writeString(archive, hiddenArchive);
        assertEquals(hiddenArchive, Files.readString(archive));
        assertEquals(hiddenHeader, Files.readString(header));

        Files.writeString(archive, originalArchive);
        Files.writeString(header, originalHeader);
        assertEquals(unavailable, store.load(owner, unavailable.id()));
    }

    @Test void deletionIsPrivateDurableAndNotUndoneByLaterHands() throws Exception {
        var store = new ReplayStore(directory);
        var original = match(UUID.randomUUID(), 1);
        store.save(original);
        store.delete(owner, original.id());
        assertTrue(store.list(owner, 0, "", false).matches().isEmpty());
        assertThrows(IOException.class, () -> store.load(owner, original.id()));
        assertEquals(original, store.load(other, original.id()), "Other participants keep their archive");
        var restarted = new ReplayStore(directory);
        restarted.save(match(original.id(), 2));
        assertTrue(restarted.list(owner, 0, "", false).matches().isEmpty());
        assertThrows(IOException.class, () -> restarted.load(owner, original.id()));
        assertEquals(2, restarted.load(other, original.id()).handCount());
        restarted.delete(other, original.id());
        assertFalse(Files.exists(directory.resolve(original.id() + ".json")), "Last reference releases the shared archive");
        restarted.save(match(original.id(), 3));
        assertFalse(Files.exists(directory.resolve(original.id() + ".json")));
    }

    @Test void deletionSurvivesLongSuspensionAndOnlyExpiresAfterTheFinalSnapshot() throws Exception {
        var store = new ReplayStore(directory);
        var id = UUID.randomUUID();
        store.save(match(id, 1));
        store.delete(owner, id);
        store.delete(other, id);
        var marker = directory.resolve("by-player").resolve(owner.toString()).resolve(id + ".deleted");
        Files.setLastModifiedTime(marker, FileTime.fromMillis(1));

        var restarted = new ReplayStore(directory);
        restarted.pruneOrphanedDeleted();
        restarted.save(match(id, 2));
        assertTrue(restarted.list(owner, 0, "", false).matches().isEmpty());
        assertFalse(Files.exists(directory.resolve(id + ".json")));
        restarted.save(match(id, 3, true));
        restarted.pruneOrphanedDeleted();
        assertTrue(Files.exists(marker), "The final snapshot starts the retry grace period");
        Files.setLastModifiedTime(marker, FileTime.fromMillis(1));
        restarted.pruneOrphanedDeleted();
        assertFalse(Files.exists(marker));
    }

    @Test void retryingAFinalSnapshotCannotRestoreDeletedReplaysOrRollBackHands() throws Exception {
        var store = new ReplayStore(directory);
        var id = UUID.randomUUID();
        var completed = match(id, 2, true);
        store.save(completed);
        // A crash can leave the canonical archive ahead of every participant index.
        for (UUID player : List.of(owner, other))
            Files.delete(directory.resolve("by-player").resolve(player.toString()).resolve(id + ".json"));
        var restarted = new ReplayStore(directory);
        restarted.save(match(id, 1));
        restarted.save(match(id, 2));
        assertEquals(completed, ReplayCodec.decode(Files.readString(directory.resolve(id + ".json")), ReplayMatch.class));
        restarted.save(completed);
        assertEquals(completed, restarted.load(owner, id));
        restarted.delete(owner, id);
        restarted.delete(other, id);
        restarted.save(completed);
        new ReplayStore(directory).save(completed);
        assertFalse(Files.exists(directory.resolve(id + ".json")));
        assertTrue(restarted.list(owner, 0, "", false).matches().isEmpty());
        assertTrue(restarted.list(other, 0, "", false).matches().isEmpty());
    }

    @Test void searchingAndSortingUseMatchMetadataBeforePagination() throws Exception {
        var store = new ReplayStore(directory);
        for (int number = 0; number < 14; number++) {
            var value = match(new UUID(7, number), 1);
            store.save(new ReplayMatch(value.id(), value.tableId(), 1, 20 + number, value.participants(),
                value.variant(), false, value.payload()));
        }
        assertEquals(new UUID(7, 13), store.list(owner, 0, "oWnEr", false).matches().getFirst().id());
        assertEquals(new UUID(7, 0), store.list(owner, 0, "  GUEST  ", true).matches().getFirst().id());
        assertEquals(2, store.list(owner, 1, "Owner", true).matches().size());
        var specific = store.list(owner, 0, new UUID(7, 3).toString(), false);
        assertEquals(1, specific.matches().size());
        assertEquals(new UUID(7, 3), specific.matches().getFirst().id());
        assertEquals(specific, ReplayCodec.decode(ReplayCodec.encode(specific), ReplayMatch.Index.class));
        assertTrue(store.list(owner, 0, "no such player", false).matches().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.list(owner, 0, "x".repeat(81), false));
        assertThrows(IllegalArgumentException.class, () -> store.list(owner, 100_001, "", true));
        assertEquals(2, store.list(owner, 1, "Owner", true, "riichi", ReplayMatch.CompletionFilter.ONGOING).matches().size());
        assertTrue(store.list(owner, 0, "", false, "riichi", ReplayMatch.CompletionFilter.FINISHED).matches().isEmpty());
        assertTrue(store.list(owner, 0, "", false, "sichuan", ReplayMatch.CompletionFilter.ALL).matches().isEmpty());
    }

    @Test void failedWritesAndOversizedOrCorruptReadsAreReported() throws Exception {
        Path blocked = directory.resolve("blocked");
        Files.writeString(blocked, "do not overwrite");
        assertThrows(IOException.class, () -> new ReplayStore(blocked).save(match(UUID.randomUUID(), 1)));
        assertEquals("do not overwrite", Files.readString(blocked));
        var store = new ReplayStore(directory.resolve("valid"));
        var match = match(UUID.randomUUID(), 1);
        store.save(match);
        Path archive = directory.resolve("valid").resolve(match.id() + ".json");
        for (String invalid : List.of("null", "{broken")) {
            Files.writeString(archive, invalid);
            assertThrows(IOException.class, () -> store.load(owner, match.id()));
        }
        Files.write(archive, new byte[ReplayStore.MAX_BYTES + 1]);
        assertThrows(IOException.class, () -> store.load(owner, match.id()));
    }

    @Test void sichuanArchivesAppearInTheSharedBrowserAndRejectTamperedEvents() throws Exception {
        var rules = SichuanPreset.SBR_2025.config();
        rules = new SichuanRules(rules.fanCap(), rules.selfDrawBonus(), rules.concealedKongPayment(), rules.discardKongPayment(),
            rules.addedKongPayment(), rules.activeFlowerPigPenalty(), rules.transferKongOnShoot(), rules.refundKongWhenNotReady(), 1, rules.separateKongFan(), rules.selectFirstDiscard(), rules.addedKongAfterKongIsShoot(), rules.eastWestLongWall());
        var game = new SichuanGame(711, rules, Tile.sichuanSet());
        var recorder = new SichuanReplayRecorder(game);
        for (int step = 0; step < 1000 && !game.ended(); step++) for (int seat = 0; seat < 4; seat++) {
            var actions = game.actions(seat);
            if (actions.isEmpty()) continue;
            int selected = 0;
            for (int index = 0; index < actions.size(); index++) if (actions.get(index).type() == SichuanAction.Type.PASS) {
                selected = index; break;
            }
            var before = game.save();
            assertTrue(game.act(seat, game.decision(), selected));
            recorder.accepted(before, seat, actions, selected, game);
            break;
        }
        assertTrue(game.ended());
        var players = List.of(new ReplayMatch.Participant(owner, "Owner", false), new ReplayMatch.Participant(other, "Guest", false),
            new ReplayMatch.Participant(bot, "Third", false), new ReplayMatch.Participant(new UUID(1, 4), "Fourth", false));
        var match = new ReplayMatch(UUID.randomUUID(), new UUID(2, 1), 1, 2, players, MahjongVariant.SICHUAN, true,
            new SichuanReplay(rules, List.of(recorder.finish(game))));
        var store = new ReplayStore(directory);
        store.save(match);
        var index = store.list(owner, 0, "Owner", false);
        assertEquals(List.of(match.header()), index.matches());
        assertEquals(1, store.list(owner, 0, "Owner", false, "sichuan", ReplayMatch.CompletionFilter.FINISHED).matches().size());
        assertTrue(store.list(owner, 0, "Owner", false, "sichuan", ReplayMatch.CompletionFilter.ONGOING).matches().isEmpty());
        assertTrue(store.list(owner, 0, "Owner", false, "riichi", ReplayMatch.CompletionFilter.ALL).matches().isEmpty());
        assertEquals(MahjongVariant.SICHUAN, index.matches().getFirst().variant());
        assertEquals(game.scores().stream().map(Integer::doubleValue).toList(), index.matches().getFirst().finalScores());
        assertEquals(match, store.load(owner, match.id()));
        assertThrows(IOException.class, () -> store.load(UUID.randomUUID(), match.id()));
        var tree = com.google.gson.JsonParser.parseString(Files.readString(directory.resolve(match.id() + ".json"))).getAsJsonObject();
        tree.getAsJsonObject("sichuan").getAsJsonArray("hands").get(0).getAsJsonObject().getAsJsonArray("events")
            .get(0).getAsJsonObject().addProperty("seat", 3);
        Files.writeString(directory.resolve(match.id() + ".json"), tree.toString());
        assertThrows(IOException.class, () -> store.load(owner, match.id()));
    }
    @Test void taiwanNativeArchivesUseSharedParticipantPermissionsAndRejectAlteredAutomaticEvents() throws Exception {
        for (var preset : TaiwanPreset.values()) {
            var game = TaiwanGame.shuffled(4,preset.rules(),0,Tile.EAST,0);
            var recorder = new TaiwanReplayRecorder(1,List.of(0L,0L,0L,0L),game);
            for (int move = 0; move < 1000 && game.getPhase() != TaiwanGame.Phase.FINISHED; move++) {
                var d = game.decisions().getFirst(); int selected = -1;
                for (int i = 0; i < d.getActions().size(); i++) if (d.getActions().get(i).getType() == TaiwanAction.Type.PASS
                    || d.getActions().get(i).getType() == TaiwanAction.Type.DISCARD) { selected = i; break; }
                var before = game.save(); game.submit(d.getSeat(),d.getToken(),selected);
                recorder.accepted(before,d.getSeat(),d.getActions(),selected,game);
            }
            var players = List.of(new ReplayMatch.Participant(owner,"Owner",false),new ReplayMatch.Participant(other,"Guest",false),
                new ReplayMatch.Participant(bot,"Bot",true),new ReplayMatch.Participant(new UUID(1,4),"Fourth",true));
            var match = new ReplayMatch(UUID.randomUUID(),new UUID(2,1),1,2,players,MahjongVariant.TAIWAN,false,
                new TaiwanReplay(TaiwanGameState.Rules.of(preset.rules()),List.of(recorder.finish(game))));
            var store = new ReplayStore(directory); store.save(match);
            assertEquals(match,store.load(owner,match.id())); assertEquals(match,store.load(other,match.id()));
            assertTrue(store.list(owner,0,preset.rules().getName(),false).matches().isEmpty());
            assertTrue(store.list(owner,0,"Owner",false).matches().contains(match.header()));
            assertThrows(IOException.class,() -> store.load(bot,match.id()));
            assertThrows(IOException.class,() -> store.load(UUID.randomUUID(),match.id()));
            var path = directory.resolve(match.id()+".json");
            var tree = com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            tree.getAsJsonObject("taiwan").getAsJsonArray("hands").get(0).getAsJsonObject().getAsJsonObject("recording")
                .getAsJsonArray("events").get(0).getAsJsonObject().addProperty("front",66);
            Files.writeString(path,tree.toString());
            assertThrows(IOException.class,() -> store.load(owner,match.id()));
            assertFalse(Files.exists(directory.resolve("by-player").resolve(bot.toString()).resolve(match.id()+".json")));
        }
    }

    @Test void retentionForFirstParticipantDoesNotDeleteReplayNeededBySecondParticipant() throws Exception {
        var store = new ReplayStore(directory);
        UUID stranger = new UUID(1, 99);
        var onlyOwnerAndStranger = List.of(
            new ReplayMatch.Participant(owner, "Owner", false),
            new ReplayMatch.Participant(stranger, "Stranger", false),
            new ReplayMatch.Participant(bot, "Bot", true));
        for (int i = 0; i < 200; i++) {
            var base = match(new UUID(8, i), 1);
            store.save(new ReplayMatch(base.id(), base.tableId(), 1000, 1000 + i,
                onlyOwnerAndStranger, base.variant(), base.complete(), base.payload()));
        }
        var older = match(new UUID(9, 1), 1);
        var olderWithOther = new ReplayMatch(older.id(), older.tableId(), 1, 2,
            older.participants(), older.variant(), older.complete(), older.payload());
        store.save(olderWithOther);
        assertEquals(olderWithOther, store.load(other, older.id()));
    }

    @Test void retentionEvictingOngoingMatchPreservesOtherParticipantsDeletionMarker() throws Exception {
        var store = new ReplayStore(directory);
        var ongoing = match(new UUID(10, 1), 1);
        store.save(ongoing);
        store.delete(owner, ongoing.id());
        var onlyOther = List.of(
            new ReplayMatch.Participant(other, "Guest", false),
            new ReplayMatch.Participant(new UUID(1, 98), "Third", false),
            new ReplayMatch.Participant(bot, "Bot", true));
        for (int i = 0; i < 200; i++) {
            var base = match(new UUID(11, i), 1);
            store.save(new ReplayMatch(base.id(), base.tableId(), 1000, 1000 + i,
                onlyOther, base.variant(), base.complete(), base.payload()));
        }
        store.save(match(ongoing.id(), 2));
        assertTrue(store.list(owner, 0, "", false).matches().isEmpty());
        assertThrows(IOException.class, () -> store.load(owner, ongoing.id()));
    }

    @Test void deletingLastRemainingIndexAfterRetentionEvictionRemovesArchive() throws Exception {
        var store = new ReplayStore(directory);
        var shared = match(new UUID(12, 1), 1);
        store.save(shared);
        UUID stranger = new UUID(1, 97);
        var onlyOwnerAndStranger = List.of(
            new ReplayMatch.Participant(owner, "Owner", false),
            new ReplayMatch.Participant(stranger, "Stranger", false),
            new ReplayMatch.Participant(bot, "Bot", true));
        for (int i = 0; i < 200; i++) {
            var base = match(new UUID(13, i), 1);
            store.save(new ReplayMatch(base.id(), base.tableId(), 1000, 1000 + i,
                onlyOwnerAndStranger, base.variant(), base.complete(), base.payload()));
        }
        assertTrue(Files.isRegularFile(directory.resolve(shared.id() + ".json")));
        store.delete(other, shared.id());
        assertFalse(Files.exists(directory.resolve(shared.id() + ".json")));
    }
}
