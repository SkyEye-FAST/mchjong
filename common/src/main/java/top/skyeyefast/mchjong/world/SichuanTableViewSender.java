package top.skyeyefast.mchjong.world;

import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.SichuanCodec;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.item.SichuanDeck;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.SichuanViewPayload;

final class SichuanTableViewSender {
    private SichuanTableViewSender() {}

    static void send(MahjongTableBlockEntity table, TableSession current, ServerPlayer player, boolean open, boolean controlReply) {
        if (player.serverLevel() != table.getLevel()) return;
        var session = (SichuanSession) current;
        var equipment = table.equipment();
        var viewer = table.authorizedViewer(player);
        var snapshot = session.view(viewer);
        var room = table.projectedRoom(viewer);
        var stock = equipment.stock(session);
        var appearance = stock == null ? null : stock.appearance();
        var deck = appearance == null ? null : new SichuanDeck(appearance.material(), appearance.back(), appearance.face(), appearance.backPreset());
        player.connection.send(PayloadPackets.clientbound(new SichuanViewPayload(table.getBlockPos(),
            snapshot == null ? "" : SichuanCodec.encodeSessionView(snapshot), room, deck, equipment.clothColor(),
            open, controlReply, session.leaveDecision(player.getUUID()), session.roomSettings(),
            WorldSettings.of(table.getLevel().getServer()).policy())));
    }
}
