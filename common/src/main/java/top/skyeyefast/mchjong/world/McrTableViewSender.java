package top.skyeyefast.mchjong.world;

import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.item.McrDeck;
import top.skyeyefast.mchjong.network.McrViewPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;

final class McrTableViewSender {
    private McrTableViewSender() {}

    static void send(MahjongTableBlockEntity table, TableSession current, ServerPlayer player, boolean open, boolean controlReply) {
        if (player.serverLevel() != table.getLevel()) return;
        var session = (McrSession) current;
        var equipment = table.equipment();
        var stock = equipment.stock(session);
        var viewer = table.authorizedViewer(player);
        var snapshot = session.view(viewer);
        var appearance = stock == null ? null : stock.appearance();
        var deck = appearance == null ? null : new McrDeck(appearance.material(), appearance.back(), appearance.face(), appearance.backPreset());
        player.connection.send(PayloadPackets.clientbound(new McrViewPayload(table.getBlockPos(),
            snapshot == null ? "" : McrCodec.encodeSessionView(snapshot), table.projectedRoom(viewer), deck, equipment.clothColor(),
            open, controlReply, session.leaveDecision(player.getUUID()), session.timeControl(),
            WorldSettings.of(table.getLevel().getServer()).policy())));
    }
}
