package top.skyeyefast.mchjong.world;

import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RiichiTablePayloads;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.network.TableViewPayload;

/** Sends the clientbound table view payload for any table session. */
final class TableViewSenders {
    private TableViewSenders() {}

    static void send(MahjongTableBlockEntity table, TableSession session, ServerPlayer player, boolean open, boolean controlReply) {
        if (player.serverLevel() != table.getLevel()) return;
        var viewer = table.authorizedViewer(player);
        var equipment = table.equipment();
        var stock = table.cachedStock();
        var deck = stock == null ? null : stock.appearance();
        var world = WorldSettings.of(player.serverLevel().getServer()).policy();
        var body = session instanceof RiichiSession riichi
            ? RiichiTablePayloads.project(riichi, viewer, world.spectatorHandVisibility(),
                table.cachedRedOptions(), table.botState())
            : TablePayloadVariants.project(session, viewer);
        player.connection.send(PayloadPackets.clientbound(new TableViewPayload(table.getBlockPos(), table.projectedRoom(viewer),
            deck, equipment.clothColor(), open, controlReply, session.leaveDecision(player.getUUID()), world, body)));
    }
}
