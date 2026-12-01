package top.skyeyefast.mchjong.world;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;

/** Selects the clientbound payload used for each table session. */
final class TableViewSenders {
    @FunctionalInterface
    private interface Sender {
        void send(MahjongTableBlockEntity table, TableSession session, ServerPlayer player, boolean open, boolean controlReply);
    }

    private record Registration(MahjongVariant variant, Sender sender) {}
    private static final List<Registration> SENDERS = List.of(
        new Registration(MahjongVariant.RIICHI, RiichiTableViewSender::send),
        new Registration(MahjongVariant.MCR, McrTableViewSender::send),
        new Registration(MahjongVariant.SICHUAN, SichuanTableViewSender::send),
        new Registration(MahjongVariant.TAIWAN, TaiwanTableViewSender::send)
    );

    private TableViewSenders() {}

    static void send(MahjongTableBlockEntity table, TableSession session, ServerPlayer player, boolean open, boolean controlReply) {
        for (var registration : SENDERS) if (registration.variant() == session.variant()) {
            registration.sender().send(table, session, player, open, controlReply);
            return;
        }
        throw new IllegalStateException("Missing table view sender for " + session.variant());
    }
}
