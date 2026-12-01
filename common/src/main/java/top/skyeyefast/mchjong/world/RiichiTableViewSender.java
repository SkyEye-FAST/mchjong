package top.skyeyefast.mchjong.world;

import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RiichiViewPayload;
import top.skyeyefast.mchjong.network.TableNetworking;

final class RiichiTableViewSender {
    private RiichiTableViewSender() {}

    static void send(MahjongTableBlockEntity table, TableSession current, ServerPlayer player, boolean open, boolean controlReply) {
        var session = (RiichiSession) current;
        var policy = WorldSettings.of(table.getLevel().getServer()).policy();
        var viewer = table.authorizedViewer(player);
        var snapshot = viewer == null ? session.spectatorView(policy.spectatorHandVisibility()) : session.view(viewer);
        player.connection.send(PayloadPackets.clientbound(new RiichiViewPayload(table.getBlockPos(),
            snapshot == null ? "" : TableNetworking.JSON.toJson(snapshot), open, controlReply,
            session.leaveDecision(player.getUUID()), table.equipment().redOptions(), table.projectedRoom(viewer),
            session.roomSettings(), table.botState(session), policy, session.variant())));
    }
}
