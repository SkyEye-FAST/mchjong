package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import top.skyeyefast.mchjong.item.MatchMonitorMenu;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.ComparatorMode;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.SeatChoice;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.Signal;

/** Configuration screen for choosing a match monitor's redstone signal, seat and comparator output. */
public final class MatchMonitorScreen extends AbstractContainerScreen<MatchMonitorMenu> {
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 4;

    private MahjongDropdown dropdown;
    private MahjongButton signalButton;
    private MahjongButton seatButton;
    private MahjongButton comparatorButton;
    private Signal builtSignal;
    private SeatChoice builtSeat;
    private ComparatorMode builtComparator;
    private int statusY;
    private int rowsTop;
    private int panelWidth;
    private int panelHeight;

    public MatchMonitorScreen(MatchMonitorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 304, 120);
    }

    @Override protected void init() {
        panelWidth = Math.clamp(width - 16, 240, 304);
        int innerWidth = panelWidth - 2 * MahjongUi.INSET;
        int titleHeight = font.lineHeight;
        int statusHeight = font.lineHeight;
        statusY = MahjongUi.INSET + titleHeight + 6;
        rowsTop = statusY + statusHeight + 8;
        panelHeight = rowsTop + 3 * ROW_HEIGHT + 2 * ROW_GAP + MahjongUi.INSET;
        super.init();
        leftPos = (width - panelWidth) / 2;
        topPos = (height - panelHeight) / 2;
        updateScreenPositions();

        builtSignal = menu.signal();
        builtSeat = menu.seat();
        builtComparator = menu.comparator();

        dropdown = new MahjongDropdown(this, title, () -> {});
        int rowX = leftPos + MahjongUi.INSET;
        signalButton = addRenderableWidget(MahjongButton.create(Component.empty(), pressed -> openSignalDropdown((MahjongButton) pressed))
            .bounds(rowX, topPos + rowsTop, innerWidth, ROW_HEIGHT).build().dropdown());
        seatButton = addRenderableWidget(MahjongButton.create(Component.empty(), pressed -> openSeatDropdown((MahjongButton) pressed))
            .bounds(rowX, topPos + rowsTop + ROW_HEIGHT + ROW_GAP, innerWidth, ROW_HEIGHT).build().dropdown());
        comparatorButton = addRenderableWidget(MahjongButton.create(Component.empty(), pressed -> openComparatorDropdown((MahjongButton) pressed))
            .bounds(rowX, topPos + rowsTop + 2 * (ROW_HEIGHT + ROW_GAP), innerWidth, ROW_HEIGHT).build().dropdown());
        addWidget(dropdown);
        refreshRows();
    }

    private void refreshRows() {
        builtSignal = menu.signal();
        builtSeat = menu.seat();
        builtComparator = menu.comparator();

        Component signalLabel = Component.translatable("monitor.mchjong.signal");
        Component signalValue = signalName(builtSignal);
        signalButton.setMessage(Component.translatable("settings.mchjong.toggle", signalLabel, signalValue));
        signalButton.option(signalLabel, signalValue);
        signalButton.setTooltip(Tooltip.create(Component.translatable("monitor.mchjong.signal." + builtSignal.key() + ".description")));

        Component seatLabel = Component.translatable("monitor.mchjong.seat");
        Component seatValue = seatName(builtSeat);
        seatButton.setMessage(Component.translatable("settings.mchjong.toggle", seatLabel, seatValue));
        seatButton.option(seatLabel, seatValue);
        seatButton.active = !builtSignal.ignoresSeat();
        seatButton.setTooltip(Tooltip.create(Component.translatable("monitor.mchjong.seat.description")));

        Component comparatorLabel = Component.translatable("monitor.mchjong.comparator");
        Component comparatorValue = comparatorName(builtComparator);
        comparatorButton.setMessage(Component.translatable("settings.mchjong.toggle", comparatorLabel, comparatorValue));
        comparatorButton.option(comparatorLabel, comparatorValue);
        comparatorButton.setTooltip(Tooltip.create(Component.translatable("monitor.mchjong.comparator." + builtComparator.key() + ".description")));
    }

    private void openSignalDropdown(MahjongButton anchor) {
        if (dropdown.isVisible()) {
            dropdown.dismiss();
            return;
        }
        List<Component> labels = Arrays.stream(Signal.values()).map(MatchMonitorScreen::signalName).toList();
        dropdown.open(anchor, labels, builtSignal.ordinal(),
            index -> sendSelection(MatchMonitorMenu.ROW_SIGNAL, index), null,
            leftPos + MahjongUi.INSET, MahjongUi.PANEL_MARGIN, height - MahjongUi.PANEL_MARGIN);
    }

    private void openSeatDropdown(MahjongButton anchor) {
        if (dropdown.isVisible()) {
            dropdown.dismiss();
            return;
        }
        List<Component> labels = Arrays.stream(SeatChoice.values()).map(MatchMonitorScreen::seatName).toList();
        dropdown.open(anchor, labels, builtSeat.ordinal(),
            index -> sendSelection(MatchMonitorMenu.ROW_SEAT, index), null,
            leftPos + MahjongUi.INSET, MahjongUi.PANEL_MARGIN, height - MahjongUi.PANEL_MARGIN);
    }

    private void openComparatorDropdown(MahjongButton anchor) {
        if (dropdown.isVisible()) {
            dropdown.dismiss();
            return;
        }
        List<Component> labels = Arrays.stream(ComparatorMode.values()).map(MatchMonitorScreen::comparatorName).toList();
        dropdown.open(anchor, labels, builtComparator.ordinal(),
            index -> sendSelection(MatchMonitorMenu.ROW_COMPARATOR, index), null,
            leftPos + MahjongUi.INSET, MahjongUi.PANEL_MARGIN, height - MahjongUi.PANEL_MARGIN);
    }

    private void sendSelection(int row, int value) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MatchMonitorMenu.buttonId(row, value));
        }
    }

    private static Component signalName(Signal signal) {
        return Component.translatable("monitor.mchjong.signal." + signal.key());
    }

    private static Component seatName(SeatChoice seat) {
        return Component.translatable("monitor.mchjong.seat." + seat.key());
    }

    private static Component comparatorName(ComparatorMode mode) {
        return Component.translatable("monitor.mchjong.comparator." + mode.key());
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(graphics, leftPos, topPos, panelWidth, panelHeight);
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics) {
        int innerWidth = panelWidth - 2 * MahjongUi.INSET;
        MahjongUi.text(graphics, font, title, MahjongUi.INSET, MahjongUi.INSET, innerWidth, MahjongUi.TEXT, true);
        var status = menu.status();
        int statusColor = switch (status) {
            case BELOW, LINKED -> MahjongUi.POSITIVE;
            case MISSING -> MahjongUi.ACCENT;
            case UNLINKED -> MahjongUi.MUTED;
        };
        MahjongUi.text(graphics, font, Component.translatable("monitor.mchjong.status." + status.key()),
            MahjongUi.INSET, statusY, innerWidth, statusColor, true);
    }

    @Override protected boolean hasClickedOutside(double mouseX, double mouseY) {
        return mouseX < leftPos || mouseY < topPos || mouseX >= leftPos + panelWidth || mouseY >= topPos + panelHeight;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        if (menu.signal() != builtSignal || menu.seat() != builtSeat || menu.comparator() != builtComparator) {
            refreshRows();
            if (!seatButton.active && dropdown.isVisible()) dropdown.dismiss();
        }
        if (dropdown.isVisible()) graphics.extractWithoutMouse(() -> super.extractRenderState(graphics));
        else super.extractRenderState(graphics);
        if (dropdown.isVisible()) dropdown.extractRenderState(graphics);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (dropdown.isVisible()) return dropdown.mouseClicked(event, doubleClick);
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (dropdown.isVisible()) return dropdown.mouseScrolled(x, y, horizontal, vertical);
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dropdown.isVisible()) return dropdown.mouseDragged(event, dx, dy);
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (dropdown.isVisible()) return dropdown.mouseReleased(event);
        return super.mouseReleased(event);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (dropdown.isVisible()) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                dropdown.dismiss();
                return true;
            }
            return dropdown.keyPressed(event);
        }
        return super.keyPressed(event);
    }

    @Override public void removed() {
        if (dropdown != null) dropdown.dismiss();
        super.removed();
    }
}
