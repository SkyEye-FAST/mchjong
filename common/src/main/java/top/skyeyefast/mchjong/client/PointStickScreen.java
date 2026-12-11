package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.item.PointStickMenu.ROW_HEIGHT;
import static top.skyeyefast.mchjong.item.PointStickMenu.ROW_TOP;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import top.skyeyefast.mchjong.item.PointStickMenu;

public final class PointStickScreen extends AbstractContainerScreen<PointStickMenu> {
    private static final int ROW_LABEL_WIDTH = 96;
    public net.minecraft.client.gui.navigation.ScreenRectangle browserBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(leftPos, topPos, imageWidth, imageHeight);
    }
    private final net.minecraft.client.gui.screens.Screen parent;
    private final net.minecraft.core.BlockPos tablePos;
    private MahjongButton payExact;
    public PointStickScreen(PointStickMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 308, 220);
        var root = TableChildScreen.root(net.minecraft.client.Minecraft.getInstance().gui.screen());
        tablePos = root instanceof TableScreen table ? table.tablePos()
            : root instanceof TableResultsScreen results ? results.tablePos() : null;
        parent = tablePos == null ? null : root;
    }

    @Override protected void init() {
        super.init();
        // Leave room for a recipe browser's bottom controls when the viewport can fit both.
        if (height - imageHeight >= 24 + MahjongUi.PANEL_MARGIN) topPos = Math.min(topPos, height - imageHeight - 24);
        payExact = addRenderableWidget(MahjongButton.create(Component.translatable("sticks.mchjong.pay_exact"), ignored ->
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, PointStickMenu.PAY_EXACT_BUTTON))
            .bounds(leftPos + MahjongUi.INSET, topPos + 132, ROW_LABEL_WIDTH, 20).build().primary());
        updatePayExact();
    }

    @Override protected void containerTick() {
        super.containerTick();
        updatePayExact();
    }

    private void updatePayExact() {
        if (payExact == null) return;
        payExact.setVisible(!menu.freePlay());
        payExact.active = payExact.isVisible() && menu.payableAmount() > 0 && menu.getCarried().isEmpty() && menu.recipientSide() < players();
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        extractPanel(graphics, partialTick, mouseX, mouseY);
    }

    private void extractPanel(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
        int visibleRows = menu.drawerRows();
        for (var slot : menu.slots) {
            if (!slot.isActive()) continue;
            if (slot.index < PointStickMenu.DRAWER_SLOTS
                && slot.index / top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS >= visibleRows) continue;
            MahjongUi.slot(graphics, leftPos + slot.x, topPos + slot.y,
                slot.index < PointStickMenu.DRAWER_SLOTS && slot.index / top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS == menu.recipientSide());
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics) {
        MahjongUi.text(graphics, font, title, MahjongUi.INSET, MahjongUi.INSET, imageWidth - 2 * MahjongUi.INSET, MahjongUi.TEXT, true);
        var room = tablePos != null && minecraft.level != null
            && minecraft.level.getBlockEntity(tablePos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            ? table.clientRoom() : null;
        int visibleRows = menu.drawerRows();
        for (int row = 0; row < visibleRows; row++) {
            int y = ROW_TOP + row * ROW_HEIGHT;
            Component name = room != null && row < room.seats().size() ? RoomMembers.name(room, row)
                : Component.translatable(menu.cards() ? "cards.mchjong.seat" : "sticks.mchjong.seat", row + 1);
            MahjongUi.text(graphics, font, name, MahjongUi.INSET, y, ROW_LABEL_WIDTH,
                menu.canWithdraw(row) ? MahjongUi.POSITIVE : MahjongUi.TEXT, false);
            int total = menu.totalPoints(row);
            if (menu.freePlay()) {
                MahjongUi.text(graphics, font, Component.literal(Integer.toString(total)), MahjongUi.INSET, y + 10,
                    ROW_LABEL_WIDTH, MahjongUi.TEXT, false);
            } else {
                MahjongUi.text(graphics, font, Component.literal(total + " / " + menu.score(row)), MahjongUi.INSET, y + 10, ROW_LABEL_WIDTH,
                    total == menu.score(row) ? MahjongUi.POSITIVE : MahjongUi.ACCENT, false);
            }
        }
        if (menu.hasCentre()) {
            int centreY = PointStickMenu.CENTRE_ROW_Y;
            MahjongUi.text(graphics, font, Component.translatable("free_play.mchjong.drawer_centre"),
                MahjongUi.INSET, centreY, ROW_LABEL_WIDTH, MahjongUi.TEXT, false);
            int centrePoints = menu.centrePoints();
            MahjongUi.text(graphics, font, Component.literal(Integer.toString(centrePoints)),
                MahjongUi.INSET, centreY + 10, ROW_LABEL_WIDTH, centrePoints > 0 ? MahjongUi.ACCENT : MahjongUi.MUTED, false);
        } else {
            MahjongUi.text(graphics, font, playerInventoryTitle, 113, 120, 162, MahjongUi.MUTED, false);
        }
        int payable = menu.payableAmount();
        if (!menu.freePlay() && payable > 0) {
            MahjongUi.text(graphics, font, Component.translatable("sticks.mchjong.pay_exact_amount", payable),
                MahjongUi.INSET, 156, ROW_LABEL_WIDTH, MahjongUi.ACCENT, false);
        }
    }

    /** The player row under the pointer, or -1; a row covers its name and its total. */
    private int row(double mouseX, double mouseY) {
        double x = mouseX - leftPos, y = mouseY - topPos - ROW_TOP;
        if (x < MahjongUi.INSET || x >= MahjongUi.INSET + ROW_LABEL_WIDTH || y < 0 || y >= 4 * ROW_HEIGHT || y % ROW_HEIGHT >= 20) return -1;
        int row = (int) (y / ROW_HEIGHT);
        return row < players() ? row : -1;
    }

    private int players() {
        if (menu.freePlay()) return menu.drawerRows();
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

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        super.extractRenderState(graphics);
        var hoveredSlot = getHoveredSlot() == null ? null : getHoveredSlot().slot();
        if (hoveredSlot != null && hoveredSlot.index < PointStickMenu.DRAWER_SLOTS
            && hoveredSlot.index % top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS == top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT) {
            var lines = new java.util.ArrayList<Component>();
            if (hoveredSlot.hasItem()) lines.addAll(getTooltipFromItem(minecraft, hoveredSlot.getItem()));
            lines.add(Component.translatable(menu.cards() ? "cards.mchjong.debt_reserve" : "sticks.mchjong.bust_reserve"));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        } else if (!menu.freePlay() && row(mouseX, mouseY) >= 0) {
            // What the figures of the rows mean.
            graphics.setTooltipForNextFrame(font, font.split(Component.translatable(menu.cards() ? "cards.mchjong.balance" : "sticks.mchjong.balance"), 200),
                mouseX, mouseY);
        }
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0 || mouseX < leftPos || mouseX >= leftPos + imageWidth
            || mouseY < topPos || mouseY >= topPos + ROW_TOP + 4 * ROW_HEIGHT) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        choose(Math.floorMod(menu.recipientSide() + (vertical > 0 ? -1 : 1), players()));
        return true;
    }

    @Override public void onClose() {
        super.onClose();
        if (parent != null && minecraft.player != null && minecraft.player.isAlive()
            && minecraft.player.getVehicle() instanceof top.skyeyefast.mchjong.world.SeatEntity seat
            && seat.tablePos().equals(tablePos)) {
            minecraft.gui.setScreen(parent instanceof TableResultsScreen results ? results.afterDrawer() : parent);
        }
    }
}
