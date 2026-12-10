package top.skyeyefast.mchjong.item;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableEquipment;

/** Server-owned table equipment slots. All transfers use native container transactions. */
public final class MahjongTableMenu extends AbstractContainerMenu {
    public static final int SCORER_SLOT = TableEquipment.BOX_SLOTS;
    public static final int TABLE_SLOTS = TableEquipment.BOX_SLOTS + 1;
    public static final int PHYSICAL_PAYMENTS_BUTTON = 0;
    private final Inventory inventory;
    private final MahjongTableBlockEntity table;
    private final DataSlot cloth = DataSlot.standalone();
    private final DataSlot selectedBox = DataSlot.standalone();
    private final DataSlot automatic = DataSlot.standalone();
    private final DataSlot manualPayments = DataSlot.standalone();
    private boolean active = true;

    public MahjongTableMenu(int id, Inventory inventory) { this(id, inventory, null); }

    public MahjongTableMenu(int id, Inventory inventory, MahjongTableBlockEntity table) {
        super(MahjongContent.TABLE_MENU, id);
        this.inventory = inventory;
        this.table = table;
        Container contents = table == null ? new SimpleContainer(TableEquipment.BOX_SLOTS) : table.equipment().boxes();
        Container scorer = table == null ? new SimpleContainer(1) : table.equipment().scorer();
        addDataSlot(cloth);
        selectedBox.set(-1);
        addDataSlot(selectedBox);
        automatic.set(table != null && table.automatic() ? 1 : 0);
        addDataSlot(automatic);
        manualPayments.set(table != null && table.equipment().manualPayments() ? 1 : 0);
        addDataSlot(manualPayments);
        for (int slot = 0; slot < TableEquipment.BOX_SLOTS; slot++)
            addSlot(new Slot(contents, slot, 36 + slot * 56, 36) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPlace(ItemStack stack) { return stillValid(inventory.player) && MahjongSupplies.validBox(stack); }
                @Override public boolean mayPickup(Player player) { return stillValid(player); }
            });
        addSlot(new Slot(scorer, 0, 164, 36) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean isActive() { return !isAutomatic(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && stillValid(inventory.player) && stack.is(MahjongContent.ELECTRONIC_SCORER);
            }
            @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
        });
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 34 + col * 18, 106 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 34 + col * 18, 164));
    }

    public boolean hasCloth() { return cloth.get() != 0; }
    public int activeBox() { return selectedBox.get(); }
    public boolean isAutomatic() { return automatic.get() != 0; }
    public boolean manualPayments() { return manualPayments.get() != 0; }

    @Override public void broadcastChanges() {
        if (table != null) {
            cloth.set(table.equipment().hasCloth() ? 1 : 0);
            selectedBox.set(table.equipment().activeBox());
            automatic.set(table.automatic() ? 1 : 0);
            manualPayments.set(table.equipment().manualPayments() ? 1 : 0);
        }
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide) return active;
        active &= table != null && player.containerMenu == this && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && player.level() == table.getLevel() && !table.isRemoved() && table.equipmentEditable() && table.equipmentMember(player.getUUID())
            && player.level().getBlockEntity(table.getBlockPos()) == table && player.distanceToSqr(table.getBlockPos().getCenter()) <= 64;
        return active;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (id != PHYSICAL_PAYMENTS_BUTTON || !stillValid(player) || table == null || !table.automatic()) return false;
        table.toggleManualPayments(player);
        broadcastChanges();
        return true;
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!stillValid(player) || slot >= slots.size()) return;
        super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack source = slot.getItem(), original = source.copy();
        if (index < TABLE_SLOTS) {
            if (!moveItemStackTo(source, TABLE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (source.is(MahjongContent.ELECTRONIC_SCORER)) {
            if (!slots.get(SCORER_SLOT).isActive()
                || !moveItemStackTo(source, SCORER_SLOT, SCORER_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (!MahjongSupplies.validBox(source)
            || !moveItemStackTo(source, 0, TableEquipment.BOX_SLOTS, false)) return ItemStack.EMPTY;
        if (source.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }

    @Override public void removed(Player player) {
        active = false;
        resetQuickCraft();
        super.removed(player);
    }
}
