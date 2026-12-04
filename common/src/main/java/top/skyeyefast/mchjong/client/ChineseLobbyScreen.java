package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** The preparation interface for a Chinese mahjong table. */
final class ChineseLobbyScreen extends Screen implements TableScreens.Lobby {
    private final ChineseClientDefinition definition;
    private final BlockPos pos;
    private final RoomLobby lobby;
    ChineseLobbyScreen(ChineseClientDefinition definition, BlockPos pos) {
        super(definition.name());
        this.definition = definition;
        this.pos = pos.immutable();
        lobby = new RoomLobby(this, this.pos, this::rebuild);
    }
    boolean matches(ChineseClientDefinition definition, BlockPos pos) {
        return this.definition == definition && this.pos.equals(pos);
    }
    @Override public BlockPos tablePos() { return pos; }
    public TableRoomView room() { return table() == null ? null : table().clientRoom(); }
    private MahjongTableBlockEntity table() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? table : null;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics) {}
    @Override protected void init() { rebuild(); }
    public void receivedView() { if (lobby.receivedView()) rebuild(); }
    private void rebuild() {
        clearWidgets();
        var room = room();
        if (room != null) {
            lobby.build(room, width, height).forEach(this::addRenderableWidget);
            addWidget(lobby.botMenu());
        } else lobby.clearBotControls();
        if (room != null && room.seating() == top.skyeyefast.mchjong.engine.RoomSeating.Stage.POSITIONING
            && TableSettings.get().autoSeat && room.viewerSeat() >= 0 && minecraft.player != null && minecraft.getConnection() != null
            && !(minecraft.player.getVehicle() instanceof SeatEntity seat && seat.tablePos().equals(pos) && seat.seat() == room.viewerSeat()))
            minecraft.getConnection().send(PayloadPackets.serverbound(new TableSeatPayload(pos, room.tableId())));
    }
    @Override public void removed() { lobby.botMenu().dismiss(); }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var room = room();
        if (room != null) lobby.render(graphics, room, width, height, mouseX, mouseY, partialTick, super::render);
        else {
            lobby.botMenu().dismiss();
            super.render(graphics, mouseX, mouseY, partialTick);
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        return lobby.mouseClicked(x, y, button, () -> super.mouseClicked(x, y, button));
    }
    @Override public boolean mouseScrolled(double x, double y, double vertical) {
        return lobby.botMenu().mouseScrolled(x, y, vertical) || super.mouseScrolled(x, y, vertical);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (lobby.botMenu().visible) return lobby.botMenu().mouseReleased(x, y, button);
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        return key == GLFW.GLFW_KEY_ESCAPE && lobby.botMenu().dismiss() || super.keyPressed(key, scanCode, modifiers);
    }
}
