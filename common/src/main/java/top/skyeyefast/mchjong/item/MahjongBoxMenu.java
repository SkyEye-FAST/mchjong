package top.skyeyefast.mchjong.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.advancement.MahjongAdvancements;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Server-owned carrier inventory with native slot synchronization and a dedicated client screen. */
public final class MahjongBoxMenu extends AbstractContainerMenu {
    public static final int DYE_BACK_BUTTON = 0;
    public static final int FILL_TILES_BUTTON = 1;
    private final Inventory inventory;
    private final DataSlot ownerSlot = DataSlot.standalone();
    private ItemStack box = ItemStack.EMPTY;
    private final SimpleContainer contents = new SimpleContainer(MahjongSupplies.BOX_SLOTS) {
        @Override public void setChanged() {
            super.setChanged();
            save();
        }
    };
    private boolean active = true;
    private boolean updating;

    public MahjongBoxMenu(int id, Inventory inventory) {
        super(top.skyeyefast.mchjong.world.MahjongContent.BOX_MENU, id);
        this.inventory = inventory;
        ownerSlot.set(-1);
        addDataSlot(ownerSlot);
        for (int index = 0; index < MahjongSupplies.BOX_SLOTS; index++) {
            int slot = index;
            int x = slot == MahjongSupplies.DYE_SLOT ? 196 : slot == MahjongSupplies.DICE_SLOT ? 176 : 14 + (slot % 9) * 18;
            int y = slot < MahjongSupplies.TILE_SLOTS ? 23 + slot / 9 * 18 : slot == MahjongSupplies.DYE_SLOT ? 90 : 121;
            addSlot(new Slot(contents, slot, x, y, Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return stillValid(inventory.player) && MahjongSupplies.boxAccepts(slot, stack);
                }
                @Override public boolean mayPickup(Player player) { return stillValid(player); }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            playerSlot(col + row * 9 + 9, 14 + col * 18, 149 + row * 18);
        for (int col = 0; col < 9; col++) playerSlot(col, 14 + col * 18, 205);
    }

    public MahjongBoxMenu(int id, Inventory inventory, int ownerSlot) {
        this(id, inventory);
        this.ownerSlot.set(ownerSlot);
        box = inventory.getItem(ownerSlot);
        if (!MahjongSupplies.validBox(box)) throw new IllegalArgumentException("Invalid mahjong box");
        var stored = MahjongSupplies.contents(box);
        updating = true;
        try {
            for (int i = 0; i < stored.size(); i++) contents.setItem(i, stored.get(i));
        } finally { updating = false; }
    }

    private void save() {
        if (updating || box.isEmpty() || inventory.player.level().isClientSide() || !stillValid(inventory.player)) return;
        MahjongSupplies.setContents(box, items());
        inventory.setChanged();
    }

    public boolean canApplyAppearance(TileFacePreset face, net.minecraft.resources.Identifier back) {
        return MahjongSupplies.mahjongDye(contents.getItem(MahjongSupplies.DYE_SLOT))
            && !MahjongSupplies.appearanceContents(items(), face, back).isEmpty();
    }

    public boolean canDyeBack() {
        var reagent = contents.getItem(MahjongSupplies.DYE_SLOT);
        if (reagent.is(top.skyeyefast.mchjong.world.MahjongContent.UNDO_DYE)) {
            return items().subList(0, MahjongSupplies.TILE_SLOTS).stream()
                .anyMatch(stack -> stack.is(top.skyeyefast.mchjong.world.MahjongContent.TILE_ITEM)
                    && MahjongSupplies.back(stack) != null);
        }
        var color = MahjongSupplies.dyeColor(reagent);
        if (color == null) return false;
        return items().subList(0, MahjongSupplies.TILE_SLOTS).stream()
            .anyMatch(stack -> stack.is(top.skyeyefast.mchjong.world.MahjongContent.TILE_ITEM)
                && MahjongSupplies.back(stack) != color);
    }

    public boolean canFillTiles() {
        for (int index = MahjongSupplies.BOX_SLOTS; index < slots.size(); index++) {
            Slot inv = slots.get(index);
            if (inv.container == inventory && inv.getContainerSlot() == ownerSlot()) continue;
            ItemStack stack = inv.getItem();
            if (stack.isEmpty() || !MahjongSupplies.boxAccepts(0, stack)) continue;
            for (int target = 0; target < MahjongSupplies.TILE_SLOTS; target++) {
                ItemStack existing = contents.getItem(target);
                if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < existing.getMaxStackSize()) return true;
            }
        }
        return false;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (player.level().isClientSide() || !stillValid(player)) return false;
        return switch (id) {
            case DYE_BACK_BUTTON -> dyeBack();
            case FILL_TILES_BUTTON -> fillTiles(player);
            default -> false;
        };
    }

    private boolean fillTiles(Player player) {
        boolean moved = false;
        for (int index = MahjongSupplies.BOX_SLOTS; index < slots.size(); index++) {
            Slot inv = slots.get(index);
            if (inv.container == inventory && inv.getContainerSlot() == ownerSlot()) continue;
            if (!inv.mayPickup(player) || !inv.hasItem()) continue;
            ItemStack source = inv.getItem();
            if (!MahjongSupplies.boxAccepts(0, source)) continue;
            int before = source.getCount();
            moveItemStackTo(source, 0, MahjongSupplies.TILE_SLOTS, false);
            if (source.getCount() < before) {
                moved = true;
                if (source.isEmpty()) inv.setByPlayer(ItemStack.EMPTY);
                else inv.setChanged();
            }
        }
        if (moved) {
            save();
            broadcastChanges();
        }
        return moved;
    }

    public boolean applyAppearance(Player player, TileFacePreset face, net.minecraft.resources.Identifier back) {
        if (player.level().isClientSide() || !stillValid(player)) return false;
        var dye = contents.getItem(MahjongSupplies.DYE_SLOT);
        if (!MahjongSupplies.mahjongDye(dye)) return false;
        var input = items();
        var output = MahjongSupplies.appearanceContents(input, face, back);
        if (output.isEmpty()) return false;
        boolean printed = input.stream().anyMatch(stack -> stack.is(MahjongContent.TILE_ITEM)
            && (MahjongSupplies.tile(stack).blank() || !MahjongSupplies.facePreset(stack).equals(face)));
        if (dye.is(top.skyeyefast.mchjong.world.MahjongContent.MAHJONG_DYE)) output.get(MahjongSupplies.DYE_SLOT).shrink(1);
        updating = true;
        try {
            for (int i = 0; i < output.size(); i++) contents.setItem(i, output.get(i));
        } finally { updating = false; }
        save();
        broadcastChanges();
        if (printed && player instanceof ServerPlayer server) {
            // The printing transaction already checks every tile and requires a uniform complete set.
            var tile = output.subList(0, MahjongSupplies.TILE_SLOTS).stream().filter(stack -> !stack.isEmpty()).findFirst().orElseThrow();
            var material = MahjongSupplies.tile(tile).material();
            MahjongAdvancements.supply(server, "basics/print_deck");
            MahjongAdvancements.supply(server, "basics/material_collector/" + material.texture());
        }
        return true;
    }

    private boolean dyeBack() {
        var reagent = contents.getItem(MahjongSupplies.DYE_SLOT);
        boolean undo = reagent.is(top.skyeyefast.mchjong.world.MahjongContent.UNDO_DYE);
        var color = undo ? null : MahjongSupplies.dyeColor(reagent);
        if ((!undo && color == null) || !canDyeBack()) return false;
        var output = MahjongSupplies.dyedContents(items(), color);
        if (output.isEmpty()) return false;
        output.get(MahjongSupplies.DYE_SLOT).shrink(1);
        updating = true;
        try {
            for (int i = 0; i < output.size(); i++) contents.setItem(i, output.get(i));
        } finally { updating = false; }
        save();
        broadcastChanges();
        return true;
    }

    public int ownerSlot() { return ownerSlot.get(); }
    public java.util.List<ItemStack> items() {
        return java.util.stream.IntStream.range(0, contents.getContainerSize()).mapToObj(contents::getItem).toList();
    }

    private void playerSlot(int inventorySlot, int x, int y) {
        addSlot(new Slot(inventory, inventorySlot, x, y, inventorySlot < 9 ? Slot.Section.HOTBAR : Slot.Section.INVENTORY) {
            @Override public boolean mayPickup(Player player) { return inventorySlot != ownerSlot() && stillValid(player); }
            @Override public boolean mayPlace(ItemStack stack) { return inventorySlot != ownerSlot() && stillValid(inventory.player); }
        });
    }

    @Override public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide()) return active && ownerSlot() >= 0;
        // Once detached, dead or closed, this menu must never become live again.
        active &= player.containerMenu == this && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && inventory.getItem(ownerSlot()) == box && box.getCount() == 1;
        return active;
    }

    @Override public void clicked(int slot, int button, ContainerInput type, Player player) {
        if (!stillValid(player) || slot >= slots.size() || type == ContainerInput.SWAP && button == ownerSlot()) return;
        if (slot >= 0 && slots.get(slot).container == inventory && slots.get(slot).getContainerSlot() == ownerSlot()) return;
        super.clicked(slot, button, type, player);
    }

    @Override public void removed(Player player) {
        active = false;
        resetQuickCraft();
        // Vanilla returns/drops the cursor stack. Stored contents stay in the carrier.
        super.removed(player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.mayPickup(player) || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack source = slot.getItem();
        if (index >= MahjongSupplies.BOX_SLOTS && !MahjongSupplies.storable(source) && !MahjongSupplies.dyeSlotItem(source)) return ItemStack.EMPTY;
        ItemStack original = source.copy();
        if (index < MahjongSupplies.BOX_SLOTS) {
            if (!moveItemStackTo(source, MahjongSupplies.BOX_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            int start = source.is(top.skyeyefast.mchjong.world.MahjongContent.TILE_ITEM) ? 0
                : source.is(top.skyeyefast.mchjong.world.MahjongContent.POINT_STICK)
                    || source.is(top.skyeyefast.mchjong.world.MahjongContent.SCORING_CARD) ? MahjongSupplies.TILE_SLOTS
                : source.is(top.skyeyefast.mchjong.world.MahjongContent.DICE) ? MahjongSupplies.DICE_SLOT : MahjongSupplies.DYE_SLOT;
            int end = start == 0 ? MahjongSupplies.TILE_SLOTS : start == MahjongSupplies.TILE_SLOTS
                ? MahjongSupplies.DYE_SLOT : start + 1;
            if (!moveItemStackTo(source, start, end, false)) return ItemStack.EMPTY;
        }
        if (source.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }
}
