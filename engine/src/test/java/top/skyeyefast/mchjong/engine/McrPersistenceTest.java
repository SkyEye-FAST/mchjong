package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.McrAction.Type.*;
import static top.skyeyefast.mchjong.engine.McrGameTest.*;

class McrPersistenceTest {
    @Test void readsLegacyReplayAndTableDocuments() throws IOException {
        var replay = ReplayCodec.decode(legacyFixture("replay"), ReplayMatch.class);
        var header = ReplayCodec.decode(legacyFixture("header"), ReplayMatch.Header.class);
        ReplayCodec.validate(replay);
        assertEquals(1, replay.handCount());
        assertEquals(header, replay.header());

        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            String saved = legacyFixture(variant.key() + "-table");
            var restored = TableSessionCodec.restore(saved);
            assertEquals(variant, restored.variant());
            if (restored instanceof TaiwanSession taiwan) assertEquals(1, taiwan.save().completed().size());
            var roundTripped = TableSessionCodec.restore(TableSessionCodec.save(restored));
            assertEquals(variant, roundTripped.variant());
            if (roundTripped instanceof TaiwanSession taiwan) assertEquals(1, taiwan.save().completed().size());
        }
    }

    private static String legacyFixture(String name) throws IOException {
        try (var input = McrPersistenceTest.class.getResourceAsStream("/legacy-replays/" + name + ".json")) {
            return new String(java.util.Objects.requireNonNull(input).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void partialResponsesSurviveAndOldActionTokensDoNot() {
        var game = fixed(4, new Fixture().hand(0, "279m147p258s2345z5m")
            .hand(1, "123456789p11s46m").hand(2, "123456789s22p46m")
            .hand(3, "555m123789m123p1z").build());
        discardKind(game, 0, "5m");
        long token = game.decision(), revision = game.revision();
        play(game, 2, WIN);
        assertEquals(token, game.decision());
        assertEquals(revision + 1, game.revision());
        var saved = game.save();
        var restored = roundTrip(game);
        assertEquals(token + 1, restored.decision());
        assertTrue(restored.actions(2).isEmpty());
        assertFalse(restored.act(1, token, index(restored, 1, WIN)));
        assertEquals(game.revision() + 1, restored.revision());
        assertThrows(UnsupportedOperationException.class, () -> saved.players().get(0).hand().clear());
        assertFalse(McrCodec.save(game).contains("choices"));
        for (var match : new McrGame[]{game, restored}) {
            play(match, 3, MELDED_KONG);
            play(match, 1, WIN);
            assertEquals(1, ((McrSettlement.Win) match.result()).winner());
        }
        assertSamePosition(game, restored);
        assertEquals(1, saved.replies().size(), "A saved state is detached from further play");
        roundTrip(restored); // A settled discard win does not take or pay for the tile again.
    }

    @Test void pendingAddedKongCanResumeEitherPassingOrRobbingWithoutReapplyingActions() {
        var game = addedKongPosition();
        play(game, 1, MELDED_KONG);
        int remaining = game.remaining();
        var restored = roundTrip(game);
        var robbed = roundTrip(game);
        rejected(McrCodec.save(game), object -> object.getAsJsonObject("pendingKong").addProperty("type", "CONCEALED_KONG"));
        assertEquals(Meld.Type.TRIPLET, restored.melds(1).get(0).type());
        assertEquals(McrWinContext.KongWin.ROBBED, restored.winningContext(2).kongWin());
        passAll(game);
        passAll(restored);
        assertSamePosition(game, restored);
        assertEquals(remaining - 1, restored.remaining());
        assertEquals(McrWinContext.KongWin.REPLACEMENT, restored.winningContext(1).kongWin());
        roundTrip(restored);
        play(robbed, 2, WIN);
        passAll(robbed);
        assertEquals(remaining, robbed.remaining());
        assertEquals(Meld.Type.TRIPLET, robbed.melds(1).get(0).type());
        roundTrip(robbed);
    }

    @Test void wrongWinSurvivesWithoutRepaymentAndNextHandClearsOnlyTheRestriction() {
        var game = fixed(5, new Fixture().hand(0, "12345m567p789s11z6m").build());
        play(game, 0, WIN);
        var restored = roundTrip(game);
        assertTrue(restored.winForbidden(0));
        assertFalse(has(restored, 0, WIN));
        assertEquals(-30, restored.points(0));
        assertEquals(game.penalties(), restored.penalties());
        rejected(McrCodec.save(game), object -> player(object, 0).addProperty("winForbidden", false));
        rejected(McrCodec.save(game), object -> object.getAsJsonArray("penalties").remove(0));
        for (var match : new McrGame[]{game, restored}) {
            exhaust(match);
            assertTrue(match.nextHand());
            assertFalse(match.winForbidden(0));
            assertEquals(-30, match.points(0));
            assertEquals(2, match.handNumber());
            assertEquals(1, match.dealer());
        }
        assertEquals(game.penalties(), restored.penalties());
        roundTrip(restored);
    }

    @Test void drawAndFlowerReplacementRestoreTheSameTailAndWinningFacts() {
        var game = fixed(2, new Fixture().hand(1, "19m19p19s1234567z")
            .at(53, FlowerTile.SPRING.id()).tail(0, FlowerTile.SUMMER.id()).tail(1, 0).build());
        discard(game, 0, game.drawn(0));
        passAll(game);
        var restored = roundTrip(game);
        play(game, 1, DRAW);
        play(restored, 1, DRAW);
        assertSamePosition(game, restored);
        restored = roundTrip(restored);
        assertEquals(McrGame.Phase.REPLACE_FLOWER, restored.phase());
        play(restored, 1, REPLACE_FLOWER);
        restored = roundTrip(restored);
        play(restored, 1, REPLACE_FLOWER);
        assertEquals(2, restored.winningContext(1).flowerCount());
        assertEquals(McrWinContext.KongWin.NONE, restored.winningContext(1).kongWin());
        play(restored, 1, WIN);
        roundTrip(restored);
    }

    @Test void completedSelfDrawRestoresWithoutRepayingAndAdvancesToNextHand() {
        var game = fixed(8, new Fixture().hand(0, "19m19p19s1234567z1m").build());
        play(game, 0, WIN);
        var restored = roundTrip(game);
        String json = McrCodec.save(game);
        rejected(json, object -> object.getAsJsonObject("result").getAsJsonObject("win")
            .getAsJsonObject("score").addProperty("totalFan", 999));
        rejected(json, object -> object.getAsJsonObject("result").addProperty("type", "unknown"));
        assertTrue(game.nextHand());
        assertTrue(restored.nextHand());
        assertEquals(2, restored.handNumber());
        assertEquals(1, restored.dealer());
        for (int seat = 0; seat < 4; seat++) assertEquals(game.points(seat), restored.points(seat));
    }

    @Test void malformedOrInconsistentSavesAreRejectedWithoutChangingTheLiveGame() {
        var game = fixed(4, new Fixture().hand(0, "279m147p258s2345z5m")
            .hand(1, "123456789p11s46m").hand(2, "123456789s22p46m").build());
        discardKind(game, 0, "5m");
        play(game, 2, WIN);
        String json = McrCodec.save(game);
        rejected(json, object -> object.addProperty("format", 1));
        rejected(json, object -> object.remove("seed"));
        rejected(json, object -> object.addProperty("seed", "4"));
        rejected(json, object -> object.addProperty("decision", Long.MAX_VALUE));
        rejected(json, object -> object.addProperty("drawKong", "ROBBED"));
        rejected(json, object -> player(object, 1).addProperty("winForbidden", "false"));
        rejected(json, object -> object.addProperty("phase", "MATCH_END"));
        rejected(json, object -> object.getAsJsonObject("wall").addProperty("front", 52));
        rejected(json, object -> object.getAsJsonObject("wall").addProperty("front", 53.5));
        rejected(json, object -> object.getAsJsonObject("wall").addProperty("back", 4_294_967_440L));
        rejected(json, object -> object.getAsJsonObject("wall").getAsJsonObject("opening").addProperty("breakStack", -1));
        rejected(json, object -> player(object, 3).add("drawn", player(object, 3).getAsJsonArray("hand").get(0)));
        rejected(json, object -> player(object, 1).getAsJsonArray("hand").set(0, player(object, 0).getAsJsonArray("hand").get(0)));
        rejected(json, object -> player(object, 0).addProperty("points", 100));
        rejected(json, object -> object.getAsJsonArray("replies").get(0).getAsJsonObject()
            .getAsJsonObject("action").addProperty("type", "NEXT"));
        rejected(json, object -> object.getAsJsonArray("replies").add(object.getAsJsonArray("replies").get(0).deepCopy()));
        for (String invalid : new String[]{"null", "{}", json + "{}", json.replace("\"format\"", "format"),
            json.replace("\"format\":" + McrGameState.FORMAT, "\"format\":" + McrGameState.FORMAT + ",\"format\":" + McrGameState.FORMAT),
            "{\"nested\":" + "[".repeat(1000) + "0" + "]".repeat(1000) + "}", " ".repeat(65_537)})
            assertThrows(IllegalArgumentException.class, () -> McrCodec.restore(invalid));
        assertEquals(json, McrCodec.save(game));
    }

    record IntKeyedSample(java.util.Map<Integer, Integer> counts) {}

    @Test void strictJsonDecodesNumericMapsMcrPreservesOpeningSeedAndOldMcrSavesStillLoad() throws IOException {
        var decoded = StrictJson.decode("{\"counts\":{\"1\":5,\"2\":9}}", IntKeyedSample.class, 4096);
        assertEquals(java.util.Map.of(1, 5, 2, 9), decoded.counts());
        assertThrows(IllegalArgumentException.class, () -> StrictJson.decode("{\"counts\":{\"abc\":1}}", IntKeyedSample.class, 4096));

        var stock = Tile.standard144Set();
        var unrolled = McrGame.fromStock(123L, 456L, stock, true);
        var saved = McrCodec.save(unrolled);
        var restored = McrCodec.restore(saved);
        assertTrue(unrolled.act(0, unrolled.decision(), 0)); // SHUFFLE
        assertTrue(restored.act(0, restored.decision(), 0)); // SHUFFLE
        var afterShuffle = McrCodec.restore(McrCodec.save(restored));
        for (int step = 0; step < 16 && (unrolled.opening() == null || afterShuffle.opening() == null); step++) {
            for (int seat = 0; seat < 4 && unrolled.opening() == null; seat++) {
                if (!unrolled.actions(seat).isEmpty()) {
                    assertTrue(unrolled.act(seat, unrolled.decision(), 0));
                    break;
                }
            }
            for (int seat = 0; seat < 4 && afterShuffle.opening() == null; seat++) {
                if (!afterShuffle.actions(seat).isEmpty()) {
                    assertTrue(afterShuffle.act(seat, afterShuffle.decision(), 0));
                    break;
                }
            }
        }
        assertNotNull(unrolled.opening());
        assertEquals(unrolled.opening(), afterShuffle.opening());

        String longCompanion = "Companion-" + "X".repeat(180);
        var mcrWithLongCompanion = McrSession.start(new java.util.UUID(80, 1), List.of(
            new TableParticipant(new java.util.UUID(81, 1), "Owner"),
            new TableParticipant(new java.util.UUID(81, 2), longCompanion, true, false, BotDifficulty.EASY, null, true),
            new TableParticipant(new java.util.UUID(81, 3), "Bot 3"),
            new TableParticipant(new java.util.UUID(81, 4), "Bot 4")), 123, stock);
        assertEquals(MahjongVariant.MCR, TableSessionCodec.restore(TableSessionCodec.save(mcrWithLongCompanion)).variant());

        var legacyJson = JsonParser.parseString(saved).getAsJsonObject();
        legacyJson.remove("openingSeed");
        assertNotNull(McrCodec.restore(legacyJson.toString()));

        var baseEnvelope = JsonParser.parseString(legacyFixture("riichi-table")).getAsJsonObject();
        var replayText = legacyFixture("replay");
        var replayTemplate = JsonParser.parseString(replayText).getAsJsonObject();
        var tableId = baseEnvelope.getAsJsonObject("state").getAsJsonObject("room").get("tableId").getAsString();
        var queue = baseEnvelope.getAsJsonObject("state").getAsJsonArray("archiveQueue");
        var replays = baseEnvelope.getAsJsonObject("replays");
        int copies = (8 * 1024 * 1024) / replayText.length() + 10;
        for (int i = 0; i < copies; i++) {
            var id = new java.util.UUID(99, i).toString();
            var copy = replayTemplate.deepCopy();
            copy.addProperty("id", id);
            copy.addProperty("tableId", tableId);
            queue.add(id);
            replays.add(id, copy);
        }
        String largeEnvelope = baseEnvelope.toString();
        assertTrue(largeEnvelope.length() > 8 * 1024 * 1024);
        var restoredSession = TableSessionCodec.restore(largeEnvelope);
        assertEquals(MahjongVariant.RIICHI, restoredSession.variant());
        assertTrue(TableSessionCodec.save(restoredSession).length() > 8 * 1024 * 1024);
    }

    static McrGame roundTrip(McrGame game) {
        var restored = McrCodec.restore(McrCodec.save(game));
        restored.validate();
        assertSamePosition(game, restored);
        return restored;
    }

    private static void assertSamePosition(McrGame first, McrGame second) {
        var left = JsonParser.parseString(McrCodec.save(first)).getAsJsonObject();
        var right = JsonParser.parseString(McrCodec.save(second)).getAsJsonObject();
        for (String key : new String[]{"revision", "decision"}) { left.remove(key); right.remove(key); }
        assertEquals(left, right);
        for (int seat = 0; seat < 4; seat++) assertEquals(first.actions(seat), second.actions(seat));
    }

    private static JsonObject player(JsonObject state, int seat) { return state.getAsJsonArray("players").get(seat).getAsJsonObject(); }

    private static void rejected(String json, Consumer<JsonObject> corrupt) {
        var object = JsonParser.parseString(json).getAsJsonObject();
        corrupt.accept(object);
        assertThrows(IllegalArgumentException.class, () -> McrCodec.restore(object.toString()));
    }
}
