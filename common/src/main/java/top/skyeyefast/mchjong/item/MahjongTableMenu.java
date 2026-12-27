package top.skyeyefast.mchjong.item;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableEquipment;

/** Server-owned table equipment slots. All transfers use native container transactions. */
public final class MahjongTableMenu extends AbstractContainerMenu {
    public static final int ORDINARY_BOX_START = 0;
    public static final int SCORER_SLOT = 2;
    public static final int AUTO_BOX_START = 3;
    public static final int MAGAZINE_SLOT = 7;
    public static final int BAG_SLOT = 8;
    public static final int TABLE_SLOTS = 9;
    public static final int PHYSICAL_PAYMENTS_BUTTON = 0;
    public static final int ALTERNATE_BOXES_BUTTON = 1;
    private final Inventory inventory;
    private final MahjongTableBlockEntity table;
    private final DataSlot cloth = DataSlot.standalone();
    private final DataSlot selectedBox = DataSlot.standalone();
    private final DataSlot selectedGlassBox = DataSlot.standalone();
    private final DataSlot automatic = DataSlot.standalone();
    private final DataSlot manualPayments = DataSlot.standalone();
    private final DataSlot alternateBoxes = DataSlot.standalone();
    private final DataSlot glassSetRequired = DataSlot.standalone();
    private boolean active = true;

    public MahjongTableMenu(int id, Inventory inventory) { this(id, inventory, null); }

    public MahjongTableMenu(int id, Inventory inventory, MahjongTableBlockEntity table) {
        super(MahjongContent.TABLE_MENU, id);
        this.inventory = inventory;
        this.table = table;
        Container contents = table == null ? new SimpleContainer(TableEquipment.BOX_SLOTS) : table.equipment().boxes();
        Container scorer = table == null ? new SimpleContainer(1) : table.equipment().scorer();
        Container magazine = table == null ? new SimpleContainer(1) : table.equipment().magazine();
        Container tileBag = table == null ? new SimpleContainer(1) : table.equipment().tileBag();
        addDataSlot(cloth);
        selectedBox.set(-1);
        addDataSlot(selectedBox);
        selectedGlassBox.set(-1);
        addDataSlot(selectedGlassBox);
        automatic.set(table != null && table.automatic() ? 1 : 0);
        addDataSlot(automatic);
        manualPayments.set(table != null && table.equipment().manualPayments() ? 1 : 0);
        addDataSlot(manualPayments);
        alternateBoxes.set(table != null && table.equipment().alternateBoxes() ? 1 : 0);
        addDataSlot(alternateBoxes);
        glassSetRequired.set(table != null && table.equipment().requiresGlassSet() ? 1 : 0);
        addDataSlot(glassSetRequired);
        for (int slot = 0; slot < TableEquipment.BASE_BOX_SLOTS; slot++)
            addSlot(new Slot(contents, slot, 24 + slot * 48, 36, Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean isActive() { return !isAutomatic(); }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && stillValid(inventory.player) && MahjongSupplies.validBox(stack);
                }
                @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
            });
        addSlot(new Slot(scorer, 0, 146, 36, Slot.Section.CONTAINER) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean isActive() { return !isAutomatic(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && stillValid(inventory.player) && stack.is(MahjongContent.ELECTRONIC_SCORER);
            }
            @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
        });
        for (int box = 0; box < TableEquipment.BOX_SLOTS; box++) {
            final int boxIndex = box;
            addSlot(new Slot(contents, boxIndex, 24 + boxIndex * 48, 36, Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean isActive() { return isAutomatic(); }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && (boxIndex < TableEquipment.BASE_BOX_SLOTS || hasMagazine())
                        && stillValid(inventory.player) && MahjongSupplies.validBox(stack);
                }
                @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
                @Override public boolean isHighlightable() { return boxIndex < TableEquipment.BASE_BOX_SLOTS || hasMagazine(); }
            });
        }
        addSlot(new Slot(magazine, 0, 238, 36, Slot.Section.CONTAINER) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean isActive() { return isAutomatic(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && stillValid(inventory.player) && stack.is(MahjongContent.BOX_MAGAZINE);
            }
            @Override public boolean mayPickup(Player player) {
                return isActive() && stillValid(player) && !extraBoxesOccupied();
            }
        });
        addSlot(new Slot(tileBag, 0, 238, 36, Slot.Section.CONTAINER) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean isActive() { return !isAutomatic(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && stillValid(inventory.player) && stack.is(MahjongContent.TILE_BAG);
            }
            @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
        });
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 69 + col * 18, 106 + row * 18, Slot.Section.INVENTORY));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 69 + col * 18, 164, Slot.Section.HOTBAR));
    }

    public static int boxSlot(boolean automatic, int box) {
        return (automatic ? AUTO_BOX_START : ORDINARY_BOX_START) + box;
    }

    public boolean hasCloth() { return cloth.get() != 0; }
    public int activeBox() { return selectedBox.get(); }
    public int glassBox() { return selectedGlassBox.get(); }
    public boolean isAutomatic() { return automatic.get() != 0; }
    public boolean manualPayments() { return manualPayments.get() != 0; }
    public boolean alternateBoxes() { return alternateBoxes.get() != 0; }
    public boolean requiresGlassSet() { return glassSetRequired.get() != 0; }
    public boolean hasMagazine() {
        return table != null ? table.equipment().hasMagazine() : slots.get(MAGAZINE_SLOT).hasItem();
    }
    public boolean extraBoxesOccupied() {
        return table != null
            ? !table.equipment().boxes().getItem(2).isEmpty() || !table.equipment().boxes().getItem(3).isEmpty()
            : slots.get(AUTO_BOX_START + 2).hasItem() || slots.get(AUTO_BOX_START + 3).hasItem();
    }

    @Override public void broadcastChanges() {
        if (table != null) {
            cloth.set(table.equipment().hasCloth() ? 1 : 0);
            selectedBox.set(table.equipment().activeBox());
            selectedGlassBox.set(table.equipment().glassBox());
            automatic.set(table.automatic() ? 1 : 0);
            manualPayments.set(table.equipment().manualPayments() ? 1 : 0);
            alternateBoxes.set(table.equipment().alternateBoxes() ? 1 : 0);
            glassSetRequired.set(table.equipment().requiresGlassSet() ? 1 : 0);
        }
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide()) return active;
        active &= table != null && player.containerMenu == this && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && player.level() == table.getLevel() && !table.isRemoved() && table.equipmentEditable() && table.equipmentMember(player.getUUID())
            && player.level().getBlockEntity(table.getBlockPos()) == table && player.distanceToSqr(Vec3.atCenterOf(table.getBlockPos())) <= 64;
        return active;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player) || table == null || !table.automatic()) return false;
        if (id == PHYSICAL_PAYMENTS_BUTTON) table.toggleManualPayments(player);
        else if (id == ALTERNATE_BOXES_BUTTON && !table.equipment().requiresGlassSet()) table.toggleAlternateBoxes();
        else return false;
        broadcastChanges();
        return true;
    }

    @Override public void clicked(int slot, int button, ContainerInput type, Player player) {
        if (!stillValid(player) || slot >= slots.size() || slot >= 0 && !slots.get(slot).isActive()) return;
        super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack source = slot.getItem(), original = source.copy();
        if (index < TABLE_SLOTS) {
            if (!moveItemStackTo(source, TABLE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (source.is(MahjongContent.ELECTRONIC_SCORER)) {
            if (!slots.get(SCORER_SLOT).isActive()
                || !moveItemStackTo(source, SCORER_SLOT, SCORER_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (source.is(MahjongContent.TILE_BAG)) {
            if (!slots.get(BAG_SLOT).isActive()
                || !moveItemStackTo(source, BAG_SLOT, BAG_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (source.is(MahjongContent.BOX_MAGAZINE)) {
            if (!slots.get(MAGAZINE_SLOT).isActive()
                || !moveItemStackTo(source, MAGAZINE_SLOT, MAGAZINE_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (!MahjongSupplies.validBox(source)) {
            return ItemStack.EMPTY;
        } else if (isAutomatic()) {
            int end = hasMagazine() ? AUTO_BOX_START + TableEquipment.BOX_SLOTS : AUTO_BOX_START + TableEquipment.BASE_BOX_SLOTS;
            if (!moveItemStackTo(source, AUTO_BOX_START, end, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(source, ORDINARY_BOX_START, ORDINARY_BOX_START + TableEquipment.BASE_BOX_SLOTS, false)) {
            return ItemStack.EMPTY;
        }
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
