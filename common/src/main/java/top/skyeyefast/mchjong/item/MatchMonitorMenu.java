package top.skyeyefast.mchjong.item;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.ComparatorMode;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.SeatChoice;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.Signal;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity.Status;

/** Slotless server-authoritative menu for choosing a match monitor's signal, seat and comparator output. */
public final class MatchMonitorMenu extends AbstractContainerMenu {
    public static final int ROW_SIGNAL = 0;
    public static final int ROW_SEAT = 1;
    public static final int ROW_COMPARATOR = 2;

    private final Inventory inventory;
    private final MatchMonitorBlockEntity monitor;
    private final DataSlot signal = DataSlot.standalone();
    private final DataSlot seat = DataSlot.standalone();
    private final DataSlot comparator = DataSlot.standalone();
    private final DataSlot status = DataSlot.standalone();
    private boolean active = true;

    public MatchMonitorMenu(int id, Inventory inventory) {
        this(id, inventory, null);
    }

    public MatchMonitorMenu(int id, Inventory inventory, MatchMonitorBlockEntity monitor) {
        super(MahjongContent.MONITOR_MENU, id);
        this.inventory = inventory;
        this.monitor = monitor;
        addDataSlot(signal);
        addDataSlot(seat);
        addDataSlot(comparator);
        addDataSlot(status);
        syncFromMonitor();
    }

    public static int buttonId(int row, int value) {
        return (row << 4) | (value & 0xf);
    }

    public Signal signal() {
        Signal[] values = Signal.values();
        int index = signal.get();
        return index >= 0 && index < values.length ? values[index] : Signal.MATCH_IN_PROGRESS;
    }

    public SeatChoice seat() {
        SeatChoice[] values = SeatChoice.values();
        int index = seat.get();
        return index >= 0 && index < values.length ? values[index] : SeatChoice.ALL;
    }

    public ComparatorMode comparator() {
        ComparatorMode[] values = ComparatorMode.values();
        int index = comparator.get();
        return index >= 0 && index < values.length ? values[index] : ComparatorMode.WALL;
    }

    public Status status() {
        Status[] values = Status.values();
        int index = status.get();
        return index >= 0 && index < values.length ? values[index] : Status.UNLINKED;
    }

    private void syncFromMonitor() {
        if (monitor == null) {
            status.set(Status.UNLINKED.ordinal());
            return;
        }
        signal.set(monitor.signal().ordinal());
        seat.set(monitor.seat().ordinal());
        comparator.set(monitor.comparatorMode().ordinal());
        status.set(monitor.status().ordinal());
    }

    @Override public void broadcastChanges() {
        syncFromMonitor();
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player) || monitor == null || id < 0) return false;
        int row = id >> 4;
        int value = id & 0xf;
        switch (row) {
            case ROW_SIGNAL -> {
                Signal[] signals = Signal.values();
                if (value >= signals.length) return false;
                monitor.setSignal(signals[value]);
            }
            case ROW_SEAT -> {
                SeatChoice[] seats = SeatChoice.values();
                if (value >= seats.length) return false;
                monitor.setSeat(seats[value]);
            }
            case ROW_COMPARATOR -> {
                ComparatorMode[] modes = ComparatorMode.values();
                if (value >= modes.length) return false;
                monitor.setComparatorMode(modes[value]);
            }
            default -> { return false; }
        }
        broadcastChanges();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide()) return active;
        active &= monitor != null && player.containerMenu == this && player.isAlive() && !player.isRemoved()
            && !player.isSpectator() && player.level() == monitor.getLevel() && !monitor.isRemoved()
            && player.level().getBlockState(monitor.getBlockPos()).is(MahjongContent.MATCH_MONITOR)
            && player.level().getBlockEntity(monitor.getBlockPos()) == monitor
            && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(monitor.getBlockPos())) <= 64;
        return active;
    }

    @Override public void removed(Player player) {
        active = false;
        super.removed(player);
    }
}
