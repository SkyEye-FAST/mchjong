package top.skyeyefast.mchjong.client;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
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

    public MatchMonitorScreen(MatchMonitorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override protected void init() {
        imageWidth = Math.clamp(width - 16, 240, 304);
        int innerWidth = imageWidth - 2 * MahjongUi.INSET;
        int titleHeight = font.lineHeight;
        int statusHeight = font.lineHeight;
        statusY = MahjongUi.INSET + titleHeight + 6;
        rowsTop = statusY + statusHeight + 8;
        imageHeight = rowsTop + 3 * ROW_HEIGHT + 2 * ROW_GAP + MahjongUi.INSET;
        super.init();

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
        if (dropdown.visible) {
            dropdown.dismiss();
            return;
        }
        List<Component> labels = Arrays.stream(Signal.values()).map(MatchMonitorScreen::signalName).toList();
        dropdown.open(anchor, labels, builtSignal.ordinal(),
            index -> sendSelection(MatchMonitorMenu.ROW_SIGNAL, index), null,
            leftPos + MahjongUi.INSET, MahjongUi.PANEL_MARGIN, height - MahjongUi.PANEL_MARGIN);
    }

    private void openSeatDropdown(MahjongButton anchor) {
        if (dropdown.visible) {
            dropdown.dismiss();
            return;
        }
        List<Component> labels = Arrays.stream(SeatChoice.values()).map(MatchMonitorScreen::seatName).toList();
        dropdown.open(anchor, labels, builtSeat.ordinal(),
            index -> sendSelection(MatchMonitorMenu.ROW_SEAT, index), null,
            leftPos + MahjongUi.INSET, MahjongUi.PANEL_MARGIN, height - MahjongUi.PANEL_MARGIN);
    }

    private void openComparatorDropdown(MahjongButton anchor) {
        if (dropdown.visible) {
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

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int innerWidth = imageWidth - 2 * MahjongUi.INSET;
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

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (menu.signal() != builtSignal || menu.seat() != builtSeat || menu.comparator() != builtComparator) {
            refreshRows();
            if (!seatButton.active && dropdown.visible) dropdown.dismiss();
        }
        int widgetMouseX = dropdown.visible ? -1 : mouseX;
        int widgetMouseY = dropdown.visible ? -1 : mouseY;
        super.render(graphics, widgetMouseX, widgetMouseY, partialTick);
        if (dropdown.visible) dropdown.render(graphics, mouseX, mouseY, partialTick);
        else renderTooltip(graphics, mouseX, mouseY);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (dropdown.visible) return dropdown.mouseClicked(x, y, button);
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (dropdown.visible) return dropdown.mouseScrolled(x, y, horizontal, vertical);
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dropdown.visible) return dropdown.mouseDragged(x, y, button, dx, dy);
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (dropdown.visible) return dropdown.mouseReleased(x, y, button);
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (dropdown.visible) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                dropdown.dismiss();
                return true;
            }
            return dropdown.keyPressed(key, scanCode, modifiers);
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void removed() {
        if (dropdown != null) dropdown.dismiss();
        super.removed();
    }
}
