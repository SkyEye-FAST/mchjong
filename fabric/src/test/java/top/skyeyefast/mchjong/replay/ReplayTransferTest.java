package top.skyeyefast.mchjong.replay;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.network.ChunkedPayload;
import top.skyeyefast.mchjong.network.ChunkedTransfer;
import static org.junit.jupiter.api.Assertions.*;

class ReplayTransferTest {
    @Test void chunkingRoundTripsSupplementaryUnicodeAtPacketBoundaries() {
        String original = "a".repeat(ChunkedPayload.CHUNK_SIZE - 1) + "𠮷" + "牌譜🀄".repeat(10_000);
        var transfer = new ChunkedTransfer();
        ChunkedTransfer.Completed completed = null;
        var chunks = ChunkedPayload.split(ChunkedPayload.Kind.REPLAY_MATCH, original);
        assertTrue(chunks.size() > 2);
        for (var chunk : chunks) {
            assertFalse(Character.isHighSurrogate(chunk.text().charAt(chunk.text().length() - 1)));
            assertEquals(chunk.text(), new String(chunk.text().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
            completed = transfer.accept(chunk, 100);
            if (chunk.part() + 1 < chunks.size()) assertNull(completed);
        }
        assertNotNull(completed);
        assertEquals(original, completed.text());
        assertEquals(ChunkedPayload.Kind.REPLAY_MATCH, completed.kind());
    }

    @Test void outOfOrderExpiredOrMixedTransfersCannotProduceAReplay() {
        var chunks = ChunkedPayload.split(ChunkedPayload.Kind.REPLAY_MATCH, "x".repeat(ChunkedPayload.CHUNK_SIZE + 1));
        var transfer = new ChunkedTransfer();
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(chunks.get(1), 0));
        assertNull(transfer.accept(chunks.get(0), 0));
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(chunks.get(1), 30_001));
        assertNull(transfer.accept(chunks.get(0), 0));
        var wrongKind = new ChunkedPayload(chunks.getFirst().transfer(), ChunkedPayload.Kind.REPLAY_INDEX, 1, 2, "x");
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(wrongKind, 1));
        assertNull(transfer.accept(chunks.get(0), 0));
        transfer.expire(30_000);
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(chunks.get(1), 30_000));
        assertNull(transfer.accept(chunks.get(0), 0));
        transfer.reset();
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(chunks.get(1), 1));
    }

    @Test void oneNewTransferSupersedesTheOldOneAndMalformedHeadersAreRejected() {
        var transfer = new ChunkedTransfer();
        var chunks = ChunkedPayload.split(ChunkedPayload.Kind.REPLAY_MATCH, "x".repeat(ChunkedPayload.CHUNK_SIZE + 1));
        assertNull(transfer.accept(chunks.getFirst(), 0));
        assertEquals("new", transfer.accept(ChunkedPayload.split(ChunkedPayload.Kind.STATISTICS_PROFILE, "new").getFirst(), 1).text());
        assertThrows(IllegalArgumentException.class, () -> transfer.accept(chunks.get(1), 2));
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new ChunkedPayload(id, ChunkedPayload.Kind.REPLAY_MATCH, -1, 1, ""));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedPayload(id, ChunkedPayload.Kind.REPLAY_MATCH, 0, 0, ""));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedPayload(id, ChunkedPayload.Kind.REPLAY_MATCH, 0, ChunkedPayload.MAX_PARTS + 1, ""));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedPayload(id, ChunkedPayload.Kind.REPLAY_MATCH, 0, 1, "a".repeat(ChunkedPayload.CHUNK_SIZE + 1)));
    }
}
