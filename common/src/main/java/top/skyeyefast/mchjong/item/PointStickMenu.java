package top.skyeyefast.mchjong.item;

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

/** A physical drawer, accessible to nearby players between games and participants during play. */
public final class PointStickMenu extends AbstractContainerMenu {
    public static final int DRAWER_SLOTS = 4 * TableEquipment.STICK_SLOTS;
    public static final int PLAYER_SLOTS_END = DRAWER_SLOTS + 36;
    public static final int CENTRE_START = PLAYER_SLOTS_END;
    public static final int CENTRE_SLOTS = TableEquipment.CENTRE_SLOTS;
    public static final int ROW_TOP = 26, ROW_HEIGHT = 24;
    public static final int CENTRE_ROW_Y = ROW_TOP + 4 * ROW_HEIGHT;
    public static final int PAY_EXACT_BUTTON = 4;
    private static final int SOLVER_NODE_LIMIT = 10_000;
    private final Inventory inventory;
    private final MahjongTableBlockEntity table;
    private final int side;
    private boolean active = true;
    private final DataSlot ownerSide = DataSlot.standalone();
    private final DataSlot withdrawal = DataSlot.standalone();
    private final DataSlot recipientSide = DataSlot.standalone();
    private final DataSlot locked = DataSlot.standalone();
    private final DataSlot cards = DataSlot.standalone();
    private final DataSlot freePlay = DataSlot.standalone();
    private final DataSlot hasCentre = DataSlot.standalone();
    private final DataSlot seatCount = DataSlot.standalone();
    public boolean cards() { return table == null ? cards.get() != 0 : table.equipment().cards(); }
    public boolean freePlay() { return table == null ? freePlay.get() != 0 : table.isFreePlay(); }
    public boolean hasCentre() { return table == null ? hasCentre.get() != 0 : table.hasFreePlayCentre(); }
    public int seatCount() { return table == null ? seatCount.get() : table.seatCapacity(); }
    public int drawerRows() {
        if (!freePlay() || !locked()) return 4;
        int count = seatCount();
        return count >= 3 && count <= 4 ? count : 4;
    }
    private int clampRecipient(int row) { return row >= 0 && row < drawerRows() ? row : 0; }
    private int reserveValue() { return cards() ? -500 : -10000; }
    private boolean accepts(ItemStack stack) {
        return validStick(stack) && stack.is(cards() ? MahjongContent.SCORING_CARD : MahjongContent.POINT_STICK);
    }
    private static boolean isThousandPointStick(ItemStack stack) {
        return validStick(stack) && stack.is(MahjongContent.POINT_STICK)
            && stack.getOrDefault(MahjongComponents.POINTS, 0) == 1000;
    }
    private boolean isReserveItem(ItemStack stack) {
        return stack.getOrDefault(MahjongComponents.POINTS, 0) == reserveValue();
    }
    private boolean canReceive(int row) {
        return row >= 0 && (table == null ? row < seatCount() : table.canReceiveSticks(row));
    }
    private boolean internalCursor;
    private boolean cursorFromCentre;
    private int cursorSourceSide = -1;
    private boolean cursorFromReserve;
    public boolean belongsTo(MahjongTableBlockEntity candidate) { return table == candidate; }
    private final DataSlot[] scores = new DataSlot[8];

    public PointStickMenu(int id, Inventory inventory) { this(id, inventory, null, 0); }

    public PointStickMenu(int id, Inventory inventory, MahjongTableBlockEntity table, int side) {
        super(MahjongContent.STICK_MENU, id);
        this.inventory = inventory;
        this.table = table;
        this.side = side;
        freePlay.set(table != null && table.isFreePlay() ? 1 : 0);
        seatCount.set(table == null ? 4 : table.seatCapacity());
        locked.set(table != null && !table.equipmentEditable() ? 1 : 0);
        ownerSide.set(side);
        recipientSide.set(clampRecipient(side));
        addDataSlot(withdrawal);
        addDataSlot(recipientSide);
        addDataSlot(locked);
        for (int i = 0; i < scores.length; i++) addDataSlot(scores[i] = DataSlot.standalone());
        addDataSlot(cards);
        addDataSlot(ownerSide);
        addDataSlot(freePlay);
        addDataSlot(hasCentre);
        addDataSlot(seatCount);
        for (int row = 0; row < 4; row++) {
            int owner = row;
            Container contents = table == null ? new SimpleContainer(TableEquipment.STICK_SLOTS) : table.equipment().drawer(row);
            for (int slot = 0; slot < TableEquipment.STICK_SLOTS; slot++) {
                boolean reserve = slot == TableEquipment.BUST_SLOT;
                addSlot(new Slot(contents, slot, 113 + slot * 18 + (reserve ? 4 : 0), ROW_TOP + row * ROW_HEIGHT, Slot.Section.CONTAINER) {
                    @Override public boolean isActive() { return owner < drawerRows(); }
                    @Override public int getMaxStackSize() { return reserve ? 1 : super.getMaxStackSize(); }
                    @Override public boolean mayPlace(ItemStack stack) {
                        boolean reserveItem = isReserveItem(stack);
                        return isActive() && stillValid(inventory.player) && accepts(stack)
                            && (!locked() || internalCursor && canReceive(owner)
                                && (!cursorFromCentre && !reserveItem || canWithdraw(owner)))
                            && (!reserve || reserveItem);
                    }
                    @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player) && canWithdraw(owner); }
                });
            }
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            playerSlot(col + row * 9 + 9, 113 + col * 18, 132 + row * 18);
        for (int col = 0; col < 9; col++) playerSlot(col, 113 + col * 18, 190);
        Container centre = table == null ? new SimpleContainer(TableEquipment.CENTRE_SLOTS) : table.equipment().centre();
        for (int slot = 0; slot < TableEquipment.CENTRE_SLOTS; slot++) {
            addSlot(new Slot(centre, slot, 113 + slot * 18, CENTRE_ROW_Y, Slot.Section.CONTAINER) {
                @Override public boolean isActive() { return hasCentre(); }
                @Override public boolean mayPlace(ItemStack stack) {
                    return stillValid(inventory.player) && hasCentre() && locked() && internalCursor && isThousandPointStick(stack);
                }
                @Override public boolean mayPickup(Player player) { return stillValid(player) && hasCentre() && locked(); }
            });
        }
    }

    public boolean locked() { return table == null ? locked.get() != 0 : !table.equipmentEditable(); }

    private void playerSlot(int index, int x, int y) {
        addSlot(new Slot(inventory, index, x, y, index < 9 ? Slot.Section.HOTBAR : Slot.Section.INVENTORY) {
            @Override public boolean isActive() { return !hasCentre(); }
            @Override public boolean mayPlace(ItemStack stack) { return !locked() && !hasCentre(); }
            @Override public boolean mayPickup(Player player) { return !locked() && !hasCentre(); }
        });
    }

    public static boolean validStick(ItemStack stack) {
        return (stack.is(MahjongContent.POINT_STICK) || stack.is(MahjongContent.SCORING_CARD)) && MahjongSupplies.storable(stack)
            && stack.getOrDefault(MahjongComponents.POINTS, 0) != 0;
    }

    public int totalPoints(int row) {
        return TableEquipment.drawerPoints(slots.get(row * TableEquipment.STICK_SLOTS).container, cards());
    }

    public int centreSticks() {
        return TableEquipment.centreSticks(slots.get(CENTRE_START).container, cards());
    }

    public int centrePoints() { return centreSticks() * 1000; }

    public int ownerSide() { return table == null ? ownerSide.get() : side; }
    public int recipientSide() { return clampRecipient(recipientSide.get()); }
    public int payableAmount() {
        if (freePlay()) return 0;
        int from = ownerSide(), to = recipientSide();
        int[] plan = exactPayment(from, to);
        if (plan == null) return 0;
        return Math.min(score(to) - totalPoints(to), totalPoints(from) - score(from));
    }
    public int score(int row) { return freePlay() ? 0 : scores[row * 2].get() & 0xffff | scores[row * 2 + 1].get() << 16; }
    public boolean canWithdraw(int row) {
        return table == null ? (withdrawal.get() & 1 << row) != 0 : table.canWithdrawSticks(inventory.player, row);
    }

    @Override public void broadcastChanges() {
        if (table != null) {
            int mask = 0;
            boolean noReference = table.isFreePlay();
            ownerSide.set(side);
            locked.set(locked() ? 1 : 0);
            cards.set(cards() ? 1 : 0);
            freePlay.set(noReference ? 1 : 0);
            hasCentre.set(table.hasFreePlayCentre() ? 1 : 0);
            seatCount.set(table.seatCapacity());
            recipientSide.set(clampRecipient(recipientSide.get()));
            for (int row = 0; row < 4; row++) {
                if (canWithdraw(row)) mask |= 1 << row;
                int score = noReference ? 0 : table.pointScore(row);
                scores[row * 2].set(score & 0xffff);
                scores[row * 2 + 1].set(score >>> 16);
            }
            withdrawal.set(mask);
        }
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide()) return active;
        active &= table != null && player.containerMenu == this && table.canUseSticks(player, side);
        return active;
    }

    private static boolean isCentreSlot(int slot) {
        return slot >= CENTRE_START && slot < CENTRE_START + CENTRE_SLOTS;
    }

    private static boolean isTableSlot(int slot) {
        return slot >= 0 && (slot < DRAWER_SLOTS || isCentreSlot(slot));
    }

    @Override public void clicked(int slot, int button, ContainerInput type, Player player) {
        if (!stillValid(player) || slot >= slots.size()) return;
        if (slot >= 0 && !slots.get(slot).isActive()) return;
        if (locked() && (slot >= 0 && !isTableSlot(slot) || type == ContainerInput.SWAP || type == ContainerInput.CLONE
            || type == ContainerInput.QUICK_MOVE || type == ContainerInput.THROW || slot < 0 && type == ContainerInput.PICKUP
            || type == ContainerInput.QUICK_CRAFT && getQuickcraftType(button) == QUICKCRAFT_TYPE_CLONE
            || hasCentre() && type == ContainerInput.PICKUP_ALL
            || !getCarried().isEmpty() && !internalCursor)) return;
        if (locked() && isTableSlot(slot) && type == ContainerInput.PICKUP && internalCursor
            && mergeDelivery(slots.get(slot), button)) return;
        ItemStack beforeCarried = getCarried().copy();
        super.clicked(slot, button, type, player);
        if (getCarried().isEmpty()) {
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        } else if (beforeCarried.isEmpty()
            || slot >= 0 && type == ContainerInput.PICKUP && !ItemStack.isSameItemSameComponents(beforeCarried, getCarried())) {
            internalCursor = isTableSlot(slot);
            cursorFromCentre = isCentreSlot(slot);
            cursorSourceSide = slot >= 0 && slot < DRAWER_SLOTS ? slot / TableEquipment.STICK_SLOTS : -1;
            cursorFromReserve = slot >= 0 && slot < DRAWER_SLOTS && slot % TableEquipment.STICK_SLOTS == TableEquipment.BUST_SLOT;
        }
    }

    /** A double click gathers sticks of one drawer in a match, and never mixes the table's sticks with the player's own. */
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        int index = slot.index;
        if (!locked()) return internalCursor == isTableSlot(index);
        return index < DRAWER_SLOTS && index / TableEquipment.STICK_SLOTS == cursorSourceSide
            && (index % TableEquipment.STICK_SLOTS == TableEquipment.BUST_SLOT) == cursorFromReserve;
    }

    private boolean mergeDelivery(Slot target, int button) {
        ItemStack carried = getCarried(), stored = target.getItem();
        if (carried.isEmpty() || stored.isEmpty() || !validStick(carried) || !validStick(stored)
            || carried.getItem() != stored.getItem() || carried.getOrDefault(MahjongComponents.POINTS, 0).intValue()
                != stored.getOrDefault(MahjongComponents.POINTS, 0).intValue()
            || ItemStack.isSameItemSameComponents(carried, stored) || !target.mayPlace(carried)) return false;
        int moved = Math.min(button == 1 ? 1 : carried.getCount(), target.getMaxStackSize() - stored.getCount());
        if (moved <= 0) return false;
        stored.grow(moved);
        carried.shrink(moved);
        target.setChanged();
        if (carried.isEmpty()) {
            setCarried(ItemStack.EMPTY);
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        }
        return true;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        if (id == PAY_EXACT_BUTTON) {
            if (table == null || freePlay() || !getCarried().isEmpty()) return false;
            int from = side, to = recipientSide();
            if (from == to || !canWithdraw(from) || !table.canReceiveSticks(to)) return false;
            int[] plan = exactPayment(from, to);
            if (plan == null) return false;
            ItemStack[] targetStacks = planDrawerTransfer(from, plan, to);
            if (targetStacks == null) return false;
            for (int slotIndex = 0; slotIndex < TableEquipment.BUST_SLOT; slotIndex++) {
                int take = plan[slotIndex];
                if (take <= 0) continue;
                Slot source = slots.get(from * TableEquipment.STICK_SLOTS + slotIndex);
                ItemStack stack = source.getItem();
                stack.shrink(take);
                if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
                else source.setChanged();
            }
            int toBase = to * TableEquipment.STICK_SLOTS;
            for (int slotIndex = 0; slotIndex < TableEquipment.BUST_SLOT; slotIndex++) {
                slots.get(toBase + slotIndex).set(targetStacks[slotIndex]);
            }
            broadcastChanges();
            return true;
        }
        if (id < 0 || id >= drawerRows() || locked() && table != null && !table.canReceiveSticks(id)) return false;
        recipientSide.set(id);
        return true;
    }

    private int[] exactPayment(int fromRow, int toRow) {
        if (freePlay() || fromRow == toRow || fromRow < 0 || fromRow >= 4 || toRow < 0 || toRow >= 4 || !canWithdraw(fromRow)) return null;
        if (table != null && !table.canReceiveSticks(toRow)) return null;
        int surplus = totalPoints(fromRow) - score(fromRow);
        int deficit = score(toRow) - totalPoints(toRow);
        int amount = Math.min(surplus, deficit);
        if (amount <= 0) return null;

        record Source(int slot, int denom, int count) {}
        var sources = new java.util.ArrayList<Source>();
        int base = fromRow * TableEquipment.STICK_SLOTS;
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            ItemStack stack = slots.get(base + s).getItem();
            if (stack.isEmpty() || !accepts(stack)) continue;
            int cap = Math.min(stack.getCount(), maxReceivable(toRow, stack));
            int denom = stack.getOrDefault(MahjongComponents.POINTS, 0);
            if (denom > 0 && cap > 0) sources.add(new Source(s, denom, cap));
        }
        if (sources.isEmpty()) return null;
        sources.sort((a, b) -> Integer.compare(b.denom(), a.denom()));

        int n = sources.size();
        int[] suffixMax = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            long sum = (long) sources.get(i).denom() * sources.get(i).count() + suffixMax[i + 1];
            suffixMax[i] = (int) Math.min(Integer.MAX_VALUE, sum);
        }
        if (suffixMax[0] < amount) return null;

        int[] bestCounts = new int[TableEquipment.BUST_SLOT];
        int[] bestTotal = {Integer.MAX_VALUE};
        int[] working = new int[TableEquipment.BUST_SLOT];
        int[] nodes = {0};

        class Solver {
            void dfs(int idx, int remaining, int usedSticks) {
                if (nodes[0] >= SOLVER_NODE_LIMIT || usedSticks >= bestTotal[0]) return;
                nodes[0]++;
                if (remaining == 0) {
                    if (planDrawerTransfer(fromRow, working, toRow) != null) {
                        bestTotal[0] = usedSticks;
                        System.arraycopy(working, 0, bestCounts, 0, working.length);
                    }
                    return;
                }
                if (idx >= n || remaining > suffixMax[idx]) return;
                var src = sources.get(idx);
                int maxTake = Math.min(src.count(), remaining / src.denom());
                if (usedSticks + (remaining + src.denom() - 1) / src.denom() >= bestTotal[0]) return;
                for (int take = maxTake; take >= 0; take--) {
                    working[src.slot()] = take;
                    dfs(idx + 1, remaining - take * src.denom(), usedSticks + take);
                    if (nodes[0] >= SOLVER_NODE_LIMIT) break;
                }
                working[src.slot()] = 0;
            }
        }
        new Solver().dfs(0, amount, 0);
        return bestTotal[0] == Integer.MAX_VALUE ? null : bestCounts;
    }

    private int maxReceivable(int toRow, ItemStack sample) {
        int space = 0;
        int toBase = toRow * TableEquipment.STICK_SLOTS;
        int maxStack = sample.getMaxStackSize();
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            Slot slot = slots.get(toBase + s);
            ItemStack existing = slot.getItem();
            if (existing.isEmpty()) space += Math.min(slot.getMaxStackSize(), maxStack);
            else if (ItemStack.isSameItemSameComponents(existing, sample)) {
                int cap = Math.min(slot.getMaxStackSize(), existing.getMaxStackSize());
                if (cap > existing.getCount()) space += cap - existing.getCount();
            }
        }
        return space;
    }

    private ItemStack[] planDrawerTransfer(int fromRow, int[] counts, int toRow) {
        ItemStack[] simStacks = new ItemStack[TableEquipment.BUST_SLOT];
        int[] simMax = new int[TableEquipment.BUST_SLOT];
        int toBase = toRow * TableEquipment.STICK_SLOTS;
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            Slot slot = slots.get(toBase + s);
            simStacks[s] = slot.getItem().copy();
            simMax[s] = slot.getMaxStackSize();
        }
        int fromBase = fromRow * TableEquipment.STICK_SLOTS;
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            int take = counts[s];
            if (take <= 0) continue;
            ItemStack src = slots.get(fromBase + s).getItem();
            if (!accepts(src) || src.getCount() < take) return null;
            int remaining = take;
            for (int t = 0; t < TableEquipment.BUST_SLOT && remaining > 0; t++) {
                if (!simStacks[t].isEmpty() && ItemStack.isSameItemSameComponents(simStacks[t], src)) {
                    int cap = Math.min(simMax[t], simStacks[t].getMaxStackSize());
                    int add = Math.min(remaining, cap - simStacks[t].getCount());
                    if (add > 0) {
                        simStacks[t].grow(add);
                        remaining -= add;
                    }
                }
            }
            for (int t = 0; t < TableEquipment.BUST_SLOT && remaining > 0; t++) {
                if (simStacks[t].isEmpty()) {
                    int add = Math.min(remaining, Math.min(simMax[t], src.getMaxStackSize()));
                    if (add > 0) {
                        simStacks[t] = src.copyWithCount(add);
                        remaining -= add;
                    }
                }
            }
            if (remaining > 0) return null;
        }
        return simStacks;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || locked() || index < 0 || index >= PLAYER_SLOTS_END) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack source = slot.getItem(), original = source.copy();
        if (index < DRAWER_SLOTS) {
            if (!moveItemStackTo(source, DRAWER_SLOTS, PLAYER_SLOTS_END, true)) return ItemStack.EMPTY;
        } else {
            int targetRow = recipientSide();
            if (targetRow < 0 || targetRow >= drawerRows()) return ItemStack.EMPTY;
            boolean reserve = source.getOrDefault(MahjongComponents.POINTS, 0) == reserveValue();
            int start = targetRow * TableEquipment.STICK_SLOTS + (reserve ? TableEquipment.BUST_SLOT : 0);
            int end = targetRow * TableEquipment.STICK_SLOTS + (reserve ? TableEquipment.STICK_SLOTS : TableEquipment.BUST_SLOT);
            if (!accepts(source) || !moveItemStackTo(source, start, end, false)) return ItemStack.EMPTY;
        }
        if (source.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }

    @Override public void removed(Player player) {
        if (table != null && internalCursor && accepts(getCarried()) && (locked() || table.equipment().matchActive())) {
            int returnSide = cursorSourceSide >= 0 ? cursorSourceSide : side;
            if (cursorFromCentre) table.equipment().returnCentreSticks(getCarried(), returnSide);
            else table.equipment().returnSticks(getCarried(), returnSide, cursorFromReserve);
            // The drawers get their starting stock back after the match, so none of it may leave the table now.
            if (getCarried().isEmpty() || table.equipment().matchActive()) setCarried(ItemStack.EMPTY);
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        }
        active = false;
        resetQuickCraft();
        super.removed(player);
    }
}
