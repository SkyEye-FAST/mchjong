package top.skyeyefast.mchjong.world;

import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TaiwanCodec;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.item.TaiwanDeck;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TaiwanViewPayload;

final class TaiwanTableViewSender {
    private TaiwanTableViewSender() {}

    static void send(MahjongTableBlockEntity table, TableSession current, ServerPlayer player, boolean open, boolean controlReply) {
        if (player.serverLevel() != table.getLevel()) return;
        var session = (TaiwanSession) current;
        var equipment = table.equipment();
        var viewer = table.authorizedViewer(player);
        var snapshot = session.matchView(viewer);
        var room = table.projectedRoom(viewer);
        var stock = equipment.stock(session);
        var appearance = stock == null ? null : stock.appearance();
        var deck = appearance == null ? null
            : new TaiwanDeck(session.usesFlowers(), appearance.material(), appearance.back(), appearance.face(), appearance.backPreset());
        player.connection.send(PayloadPackets.clientbound(new TaiwanViewPayload(table.getBlockPos(),
            snapshot == null ? "" : TaiwanCodec.encodeSessionView(snapshot), room, deck, equipment.clothColor(),
            open, controlReply, session.leaveDecision(player.getUUID()), session.roomSettings(),
            WorldSettings.of(table.getLevel().getServer()).policy())));
    }
}
