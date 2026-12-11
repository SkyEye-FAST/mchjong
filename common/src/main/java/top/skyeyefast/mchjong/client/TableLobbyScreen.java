package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Shared preparation lobby screen for mahjong tables of every variant. */
final class TableLobbyScreen extends Screen implements TableScreens.Lobby {
    private final ClientVariantDefinition definition;
    private final BlockPos pos;
    private final RoomLobby lobby;

    TableLobbyScreen(ClientVariantDefinition definition, BlockPos pos) {
        super(definition.name());
        this.definition = definition;
        this.pos = pos.immutable();
        lobby = new RoomLobby(this, this.pos, this::rebuild);
    }

    boolean matches(ClientVariantDefinition definition, BlockPos pos) {
        return this.definition == definition && this.pos.equals(pos);
    }

    @Override public BlockPos tablePos() { return pos; }

    TableRoomView room() {
        var current = table();
        return current == null ? null : current.clientRoom();
    }

    private MahjongTableBlockEntity table() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity found ? found : null;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
    @Override protected void init() { rebuild(); }

    void receivedView() { if (lobby.receivedView()) rebuild(); }

    private void rebuild() {
        clearWidgets();
        var room = room();
        if (room != null) {
            lobby.build(room, width, height).forEach(this::addRenderableWidget);
            addWidget(lobby.dropdown());
        } else {
            lobby.clearBotControls();
        }
        if (room != null && room.seating() == RoomSeating.Stage.POSITIONING
            && TableSettings.get().autoSeat && room.viewerSeat() >= 0
            && minecraft.player != null && minecraft.getConnection() != null
            && !(minecraft.player.getVehicle() instanceof SeatEntity seat
                && seat.tablePos().equals(pos) && seat.seat() == room.viewerSeat())) {
            minecraft.getConnection().send(PayloadPackets.serverbound(new TableSeatPayload(pos, room.tableId())));
        }
    }

    @Override public void removed() { lobby.dropdown().dismiss(); }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.level == null
            || minecraft.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 36
            || !(minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity)) {
            onClose();
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        var room = room();
        if (room != null) {
            lobby.extractRenderState(graphics, room, width, height, mouseX, mouseY, partialTick, super::extractRenderState);
        } else {
            lobby.dropdown().dismiss();
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return lobby.mouseClicked(event, doubleClick, () -> super.mouseClicked(event, doubleClick));
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return lobby.dropdown().mouseScrolled(x, y, horizontal, vertical) || lobby.scrollVariants(x, y, horizontal, vertical)
            || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        return event.isEscape() && lobby.dropdown().dismiss() || super.keyPressed(event);
    }
}
