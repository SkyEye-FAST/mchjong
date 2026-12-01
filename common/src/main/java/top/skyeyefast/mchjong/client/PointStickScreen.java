package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import top.skyeyefast.mchjong.item.PointStickMenu;

public final class PointStickScreen extends AbstractContainerScreen<PointStickMenu> {
    public net.minecraft.client.gui.navigation.ScreenRectangle browserBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(leftPos, topPos, imageWidth, imageHeight);
    }
    private final net.minecraft.client.gui.screens.Screen parent;
    private final net.minecraft.core.BlockPos tablePos;
    public PointStickScreen(PointStickMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 304, 216);
        var screen = net.minecraft.client.Minecraft.getInstance().screen;
        var riichi = RiichiTableScreen.active(screen);
        var mcr = McrTableScreen.active(screen);
        var sichuan = SichuanTableScreen.active(screen);
        var taiwan = TaiwanTableScreen.active(screen);
        var results = TableChildScreen.root(screen) instanceof TableResultsScreen result ? result : null;
        parent = riichi != null ? riichi : mcr != null ? mcr : sichuan != null ? sichuan : taiwan != null ? taiwan : results;
        tablePos = riichi != null ? riichi.tablePos() : mcr != null ? mcr.tablePos()
            : sichuan != null ? sichuan.tablePos() : taiwan != null ? taiwan.tablePos() : results != null ? results.tablePos() : null;
    }

    @Override protected void init() {
        super.init();
        topPos = Math.min(topPos, height - imageHeight - 24);
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        extractPanel(graphics, partialTick, mouseX, mouseY);
    }

    private void extractPanel(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
        for (var slot : menu.slots) MahjongUi.slot(graphics, leftPos + slot.x, topPos + slot.y,
            slot.index < PointStickMenu.DRAWER_SLOTS && slot.index / top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS == menu.recipientSide());
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        MahjongUi.text(graphics, font, title, 10, 8, 266, MahjongUi.TEXT, true);
        var room = tablePos != null && minecraft.level != null
            && minecraft.level.getBlockEntity(tablePos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            ? table.clientRoom() : null;
        for (int row = 0; row < 4; row++) {
            int y = 22 + row * 24;
            Component name = room != null && row < room.seats().size() ? RoomMembers.name(room, row)
                : Component.translatable(menu.cards() ? "cards.mchjong.seat" : "sticks.mchjong.seat", row + 1);
            MahjongUi.text(graphics, font, name, 10, y, 96, menu.canWithdraw(row) ? MahjongUi.POSITIVE : MahjongUi.TEXT, false);
            int total = menu.totalPoints(row);
            MahjongUi.text(graphics, font, Component.literal(total + " / " + menu.score(row)), 10, y + 10, 96,
                total == menu.score(row) ? MahjongUi.POSITIVE : MahjongUi.ACCENT, false);
        }
        MahjongUi.text(graphics, font, playerInventoryTitle, 113, 116, 162, MahjongUi.MUTED, false);
    }

    /** The player row under the pointer, or -1; a row covers its name and its total. */
    private int row(double mouseX, double mouseY) {
        double x = mouseX - leftPos, y = mouseY - topPos - 22;
        if (x < 10 || x >= 106 || y < 0 || y >= 4 * 24 || y % 24 >= 20) return -1;
        int row = (int) (y / 24);
        return row < players() ? row : -1;
    }

    private int players() {
        return tablePos != null && minecraft.level != null
            && minecraft.level.getBlockEntity(tablePos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            && table.clientRoom() != null ? table.clientRoom().seats().size() : 4;
    }

    private void choose(int row) {
        menu.clickMenuButton(minecraft.player, row);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, row);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        int row = row(event.x(), event.y());
        if (event.button() == 0 && row >= 0) { choose(row); return true; }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (hoveredSlot != null && hoveredSlot.index < PointStickMenu.DRAWER_SLOTS
            && hoveredSlot.index % top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS == top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT) {
            var lines = new java.util.ArrayList<Component>();
            if (hoveredSlot.hasItem()) lines.addAll(getTooltipFromItem(minecraft, hoveredSlot.getItem()));
            lines.add(Component.translatable(menu.cards() ? "cards.mchjong.debt_reserve" : "sticks.mchjong.bust_reserve"));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        } else if (row(mouseX, mouseY) >= 0) {
            // What the figures of the rows mean.
            graphics.setTooltipForNextFrame(font, font.split(Component.translatable(menu.cards() ? "cards.mchjong.balance" : "sticks.mchjong.balance"), 200),
                mouseX, mouseY);
        }
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0 || mouseX < leftPos || mouseX >= leftPos + imageWidth
            || mouseY < topPos || mouseY >= topPos + 118) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        choose(Math.floorMod(menu.recipientSide() + (vertical > 0 ? -1 : 1), players()));
        return true;
    }

    @Override public void onClose() {
        super.onClose();
        if (parent != null && minecraft.player != null && minecraft.player.isAlive()
            && minecraft.player.getVehicle() instanceof top.skyeyefast.mchjong.world.SeatEntity seat
            && seat.tablePos().equals(tablePos)) {
            var next = parent;
            if (parent instanceof TableResultsScreen results && minecraft.level != null
                && minecraft.level.getBlockEntity(tablePos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table) {
                if (results instanceof McrResultsScreen && table.clientMcrView() != null && table.clientMcrView().game().result() == null)
                    next = new McrTableScreen(tablePos, results.immersive());
                else if (results instanceof SichuanResultsScreen && table.clientSichuanView() != null
                    && table.clientSichuanView().game().result() == null)
                    next = new SichuanTableScreen(tablePos, results.immersive());
                else if (results instanceof TaiwanResultsScreen && table.clientTaiwanView() != null
                    && table.clientTaiwanView().game().result() == null)
                    next = new TaiwanTableScreen(tablePos, results.immersive());
            }
            minecraft.setScreen(next);
        }
    }
}
