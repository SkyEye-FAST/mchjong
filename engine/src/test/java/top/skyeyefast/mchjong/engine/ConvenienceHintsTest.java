package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConvenienceHintsTest {
    @Test void everyBuiltInLobbyOffersConvenienceHintsAndPersistsSetting() {
        UUID host = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        for (TableSession room : List.of(
                new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1),
                new McrSession(UUID.randomUUID(), 1),
                new SichuanSession(UUID.randomUUID(), 1),
                new TaiwanSession(UUID.randomUUID(), 1),
                new HongKongSession(UUID.randomUUID(), 1),
                new ZungJungSession(UUID.randomUUID(), 1))) {
            room.join(host, "Host", 0);
            room.join(guest, "Guest", 1);
            assertFalse(room.convenienceHints());
            assertTrue(room.roomView(host).supportsConvenienceHints());
            assertTrue(room.roomView(host).allowConvenienceHints());
            assertFalse(room.configureConvenienceHints(guest, room.decision(), true));
            assertTrue(room.configureConvenienceHints(host, room.decision(), true));
            assertTrue(room.convenienceHints());

            var restored = TableSessionCodec.restore(TableSessionCodec.save(room));
            assertTrue(restored.convenienceHints());
            restored.configureWorld(new WorldPolicy(false, false, true, 5000, true, true, true, true, null));
            assertFalse(restored.convenienceHints());
            assertFalse(restored.configureConvenienceHints(host, restored.decision(), true));
        }
    }

    @Test void changingBetweenSupportedVariantsRetainsHintsAndDefaultOffSavesStillLoad() {
        UUID host = UUID.randomUUID();
        var room = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 1);
        room.join(host, "Host", 0);
        assertTrue(room.configureConvenienceHints(host, room.decision(), true));

        var next = room.selectVariant(host, room.incarnation(), room.decision(), MahjongVariant.MCR);
        assertNotNull(next);
        assertTrue(next.convenienceHints());
        assertTrue(next.roomView(host).allowConvenienceHints());

        var mcrOff = new McrSession(UUID.randomUUID(), 1);
        mcrOff.join(host, "Host", 0);
        assertFalse(TableSessionCodec.restore(TableSessionCodec.save(mcrOff)).convenienceHints());
    }
}
