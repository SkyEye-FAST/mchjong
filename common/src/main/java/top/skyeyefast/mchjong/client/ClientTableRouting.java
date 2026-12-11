package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import top.skyeyefast.mchjong.engine.TableRoomView;

/** Shared screen-routing guards for clientbound table views. */
final class ClientTableRouting {
    private ClientTableRouting() {}

    static boolean syncLeaveScreen(Minecraft client, BlockPos pos, TableRoomView room, boolean leaveDecision) {
        if (leaveDecision) {
            if (!(client.gui.screen() instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId()))) {
                client.gui.setScreen(new TableLeaveScreen(pos, room.tableId(), room.decision()));
            }
            return true;
        }
        if (client.gui.screen() instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId())) {
            client.gui.setScreen(null);
        }
        return false;
    }

    static boolean closeIfViewerLeft(Minecraft client, TableRoomView previousRoom, TableRoomView room, boolean showing) {
        if (!room.lobby() && room.viewerSeat() < 0) {
            if (showing) client.gui.setScreen(null);
            return true;
        }
        if (previousRoom != null && previousRoom.viewerSeat() >= 0 && room.viewerSeat() < 0 && room.lobby() && showing) {
            client.gui.setScreen(null);
            return true;
        }
        return false;
    }

    static void syncLobbyScreen(Minecraft client, ClientVariantDefinition definition, BlockPos pos,
                                TableLobbyScreen lobby, boolean open, boolean showing) {
        if (!open && definition.supportsClock()
            && client.gui.screen() instanceof TableClockScreen clock && clock.showing(pos, definition)) return;
        if (open || showing || ClientVariantDefinitions.otherLobbyShowing(client.gui.screen(), pos, definition.variant())) {
            if (lobby != null) lobby.receivedView();
            else client.gui.setScreen(definition.lobbyScreen(pos));
        }
    }
}
