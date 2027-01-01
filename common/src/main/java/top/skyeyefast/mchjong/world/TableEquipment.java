package top.skyeyefast.mchjong.world;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.DeckAdmission;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.PreparationProblem;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;

/** Removable physical equipment and a strictly public appearance projection. Never holds game state. */
public final class TableEquipment {
    public static final int BOX_SLOTS = 4;
    public static final int BASE_BOX_SLOTS = 2;
    public static final int STICK_SLOTS = 10;
    public static final int BUST_SLOT = 9;
    public static final int CENTRE_SLOTS = BUST_SLOT;
    private static final Identifier DEFAULT_BACK_PRESET = Identifier.fromNamespaceAndPath("mchjong", "default");
    private final SimpleContainer boxes;
    private final SimpleContainer scorer;
    private final SimpleContainer magazine;
    private final SimpleContainer tileBag;
    private final SimpleContainer[] drawers = new SimpleContainer[4];
    private final SimpleContainer centrePot;
    private ItemStack cloth = ItemStack.EMPTY;
    private List<Integer> requiredTiles;
    private boolean requiresGlassSet;
    private boolean sessionSelected;
    private boolean matchInProgress;
    private int activeBox = -1;
    private int glassBox = -1;
    private PaymentMedium paymentMedium = PaymentMedium.POINT_STICKS;
    private int startingBalance;
    private boolean paymentReserve;
    private int paymentSeats;
    private int diceCount = 2;

    /** Selects equipment requirements and reports changes to the public appearance. */
    public boolean selectSession(TableSession session) {
        boolean previousForceManual = forceManualPayments;
        selectSupplies(session);
        var previousMaterial = material;
        var previousBack = back;
        var previousPreset = preset;
        var previousBackPreset = backPreset;
        var previousGlassAppearance = glassAppearance;
        sessionSelected = true;
        matchInProgress = !session.lobby();
        requiredTiles = List.copyOf(session.requiredTiles());
        requiresGlassSet = session.requiresGlassSet();
        refreshSelection();
        return previousMaterial != material || previousBack != back
            || !Objects.equals(previousPreset, preset) || !Objects.equals(previousBackPreset, backPreset)
            || !Objects.equals(previousGlassAppearance, glassAppearance)
            || previousForceManual != forceManualPayments;
    }

    private void selectSupplies(TableSession session) {
        paymentMedium = session.paymentMedium();
        startingBalance = session.startingPaymentBalance();
        paymentReserve = session.requiresPaymentReserve();
        paymentSeats = session.capacity();
        diceCount = session.diceCount();
        forceManualPayments = session instanceof FreePlaySession;
    }

    public boolean cards() { return paymentMedium == PaymentMedium.SCORING_CARDS; }
    public net.minecraft.world.item.Item paymentItem() { return cards() ? MahjongContent.SCORING_CARD : MahjongContent.POINT_STICK; }
    public int reserveValue() { return paymentMedium.reserveValue(); }
    private boolean loading;
    private long version = 1;
    private java.util.List<ItemStack> matchSticks = java.util.List.of();
    private int clothColor = -1;
    private boolean hasScorer;
    private boolean hasMagazine;
    private boolean manualPayments;
    private boolean forceManualPayments;
    private boolean alternateBoxes;
    private final Runnable changed;
    private final BooleanSupplier automatic;
    private TileMaterial material = TileMaterial.BONE;
    private DyeColor back;
    private TileFacePreset preset = TileFacePreset.KANSAI;
    private Identifier backPreset = DEFAULT_BACK_PRESET;
    private DeckAdmission.Appearance glassAppearance;

    public TableEquipment(Runnable changed, BooleanSupplier automatic) {
        this.changed = changed;
        this.automatic = automatic;
        RiichiRules initial = RiichiSession.initialRules();
        this.requiredTiles = Tile.set(initial.sanma(), initial.redFives());
        this.startingBalance = initial.startingPoints();
        this.paymentReserve = !initial.bankruptcy();
        this.paymentSeats = initial.players();
        boxes = trackedContainer(BOX_SLOTS, container -> {
            version++;
            refreshSelection();
            if (!loading) changed.run();
        });
        scorer = trackedContainer(1, container -> {
            version++;
            hasScorer = !container.getItem(0).isEmpty();
            if (!loading) changed.run();
        });
        magazine = trackedContainer(1, container -> {
            version++;
            hasMagazine = !container.getItem(0).isEmpty();
            refreshSelection();
            if (!loading) changed.run();
        });
        tileBag = trackedContainer(1, container -> {
            version++;
            if (!loading) changed.run();
        });
        for (int side = 0; side < drawers.length; side++) {
            drawers[side] = trackedContainer(STICK_SLOTS, container -> {
                version++;
                if (!loading) changed.run();
            });
        }
        centrePot = trackedContainer(CENTRE_SLOTS, container -> {
            version++;
            if (!loading) changed.run();
        });
    }

    private static SimpleContainer trackedContainer(int size, java.util.function.Consumer<SimpleContainer> changed) {
        return new SimpleContainer(size) {
            @Override public void setChanged() {
                super.setChanged();
                changed.accept(this);
            }
        };
    }

    public long version() { return version; }

    public net.minecraft.world.Container boxes() { return boxes; }
    public net.minecraft.world.Container scorer() { return scorer; }
    public net.minecraft.world.Container magazine() { return magazine; }
    public net.minecraft.world.Container tileBag() { return tileBag; }
    public boolean hasScorer() { return hasScorer; }
    public boolean hasMagazine() { return hasMagazine; }
    public int usableSlots() { return automatic.getAsBoolean() && hasMagazine ? BOX_SLOTS : BASE_BOX_SLOTS; }
    public boolean manualPayments() { return manualPayments; }
    public boolean effectiveManualPayments() { return manualPayments || forceManualPayments; }
    public void setManualPayments(boolean enabled) {
        if (manualPayments == enabled) return;
        manualPayments = enabled;
        version++;
        if (!loading) changed.run();
    }
    public boolean requiresGlassSet() { return requiresGlassSet; }
    public boolean alternateBoxes() { return alternateBoxes; }
    public void setAlternateBoxes(boolean enabled) {
        if (alternateBoxes == enabled) return;
        alternateBoxes = enabled;
        version++;
        if (!loading) changed.run();
    }
    public net.minecraft.world.Container drawer(int side) { return drawers[side]; }
    public net.minecraft.world.Container centre() { return centrePot; }

    /** Sums a drawer's non-reserve slots for the active payment medium. */
    public static int drawerPoints(net.minecraft.world.Container drawer, boolean cards) {
        var expected = cards ? MahjongContent.SCORING_CARD : MahjongContent.POINT_STICK;
        long total = 0;
        for (int slot = 0; slot < BUST_SLOT; slot++) {
            var stack = drawer.getItem(slot);
            if (stack.is(expected) && MahjongSupplies.storable(stack)) {
                int points = stack.getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0);
                if (points != 0) total += (long) stack.getCount() * points;
            }
        }
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, total));
    }

    public int drawerPoints(int side) { return drawerPoints(drawers[side], cards()); }

    /** Counts 1,000-point sticks in the table centre, or zero when the table uses scoring cards. */
    public static int centreSticks(net.minecraft.world.Container centre, boolean cards) {
        if (cards) return 0;
        int sticks = 0;
        for (int slot = 0; slot < centre.getContainerSize(); slot++) {
            var stack = centre.getItem(slot);
            if (stack.is(MahjongContent.POINT_STICK) && MahjongSupplies.storable(stack)
                && stack.getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) == 1000) {
                sticks += stack.getCount();
            }
        }
        return sticks;
    }

    public int centreSticks() { return centreSticks(centrePot, cards()); }
    public boolean hasCloth() { return clothColor >= 0; }
    public DyeColor clothColor() { return DyeColor.byId(clothColor); }
    public TileMaterial material() { return material; }
    public DyeColor back() { return back; }
    public TileFacePreset preset() { return preset; }
    public Identifier backPreset() { return backPreset; }
    public DeckAdmission.Appearance glassAppearance() { return glassAppearance; }
    public int activeBox() { return activeBox; }
    public int glassBox() { return glassBox; }

    public record Stock(int boxSlot, List<Integer> tiles, DeckAdmission.Appearance appearance,
                        int glassBoxSlot, DeckAdmission.Appearance glassAppearance) {
        public Stock(int boxSlot, List<Integer> tiles, DeckAdmission.Appearance appearance) {
            this(boxSlot, tiles, appearance, -1, null);
        }
    }
    public record Preparation(List<PreparationProblem> problems, Stock stock) {}
    private record CaseCheck(int slot, DeckAdmission.Check check) {}
    private record GlassCheck(int opaqueSlot, DeckAdmission.Appearance opaque,
                              int glassSlot, DeckAdmission.Appearance glass,
                              List<PreparationProblem> problems) {
        boolean ready() { return opaque != null && glass != null; }
    }

    /** Selects the required uniform set without changing any box. */
    public Stock stock(TableSession session) {
        var tiles = session.requiredTiles();
        if (session.requiresGlassSet()) {
            if (requiresGlassSet && tiles.equals(requiredTiles)) {
                int usable = usableSlots();
                if (activeBox < 0 || activeBox >= usable || glassBox < 0 || glassBox >= usable) return null;
                var opaque = DeckAdmission.inspect(boxes.getItem(activeBox), glassRequirementCounts(tiles, false), TableEquipment::opaqueMaterial);
                var glass = DeckAdmission.inspect(boxes.getItem(glassBox), glassRequirementCounts(tiles, true), TableEquipment::glassMaterial);
                if (opaque.appearance() == null || glass.appearance() == null || !opaque.appearance().face().equals(glass.appearance().face()))
                    return null;
                return new Stock(activeBox, List.copyOf(tiles), opaque.appearance(), glassBox, glass.appearance());
            }
            var selected = inspectGlassCases(tiles, false);
            return selected.ready()
                ? new Stock(selected.opaqueSlot(), List.copyOf(tiles), selected.opaque(), selected.glassSlot(), selected.glass())
                : null;
        }
        if (!requiresGlassSet && tiles.equals(requiredTiles)) {
            if (activeBox < 0 || activeBox >= usableSlots()) return null;
            var check = DeckAdmission.inspect(boxes.getItem(activeBox), requirementCounts(tiles));
            return check.appearance() == null ? null : new Stock(activeBox, List.copyOf(tiles), check.appearance());
        }
        var selected = inspectCases(tiles);
        return selected.check().appearance() == null ? null
            : new Stock(selected.slot(), List.copyOf(tiles), selected.check().appearance());
    }
    public boolean matchActive() { return !matchSticks.isEmpty(); }

    private void beginMatch() {
        version++;
        matchSticks = java.util.stream.IntStream.range(0, 4 * STICK_SLOTS)
            .mapToObj(index -> drawers[index / STICK_SLOTS].getItem(index % STICK_SLOTS).copy()).toList();
    }

    public void endMatch() {
        if (!matchActive()) return;
        version++;
        loading = true;
        try {
            for (int index = 0; index < matchSticks.size(); index++)
                drawers[index / STICK_SLOTS].setItem(index % STICK_SLOTS, matchSticks.get(index).copy());
            centrePot.clearContent();
        } finally { loading = false; }
        matchSticks = java.util.List.of();
    }

    /** Redistributes the match's physical supplies only when every balance can be represented. */
    boolean settleAutomatically(java.util.List<Integer> changes, int deposits) {
        if (!matchActive()) return false;
        var pool = new java.util.ArrayList<ItemStack>();
        var debts = new java.util.ArrayList<ItemStack>();
        for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
            var stack = centrePot.getItem(slot);
            if (!stack.isEmpty()) pool.add(stack.copy());
        }
        var balances = new long[changes.size()];
        var rows = new java.util.ArrayList<java.util.List<ItemStack>>();
        for (int seat = 0; seat < changes.size(); seat++) {
            var row = new java.util.ArrayList<ItemStack>();
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                var current = drawers[seat].getItem(slot);
                if (!current.isEmpty()) {
                    if (!MahjongSupplies.storable(current)) return false;
                    if (denomination(current) > 0) pool.add(current.copy());
                    else if (denomination(current) == reserveValue() && current.getCount() == 1) debts.add(current.copy());
                    else return false;
                }
                if (slot != BUST_SLOT) balances[seat] += (long) denomination(matchSticks.get(seat * STICK_SLOTS + slot))
                    * matchSticks.get(seat * STICK_SLOTS + slot).getCount();
            }
            balances[seat] += changes.get(seat);
            rows.add(row);
        }
        for (int seat = 0; seat < balances.length; seat++) if (balances[seat] < 0 && !debts.isEmpty()) {
            rows.get(seat).add(debts.removeLast());
            balances[seat] -= reserveValue();
        }
        // The escrow must consist of the same 1,000-point sticks displayed on the table.
        var pot = new java.util.ArrayList<ItemStack>();
        for (var stack : pool) if (deposits > 0 && denomination(stack) == 1000) {
            int count = Math.min(deposits, stack.getCount());
            pot.add(stack.split(count));
            deposits -= count;
        }
        if (deposits != 0) return false;
        var mergedPot = new java.util.ArrayList<ItemStack>();
        for (var stack : pot) {
            for (var existing : mergedPot) {
                if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < existing.getMaxStackSize()) {
                    int add = Math.min(stack.getCount(), existing.getMaxStackSize() - existing.getCount());
                    existing.grow(add);
                    stack.shrink(add);
                }
            }
            if (!stack.isEmpty()) mergedPot.add(stack);
        }
        if (mergedPot.size() > CENTRE_SLOTS) return false;
        pool.removeIf(ItemStack::isEmpty);
        pool.sort(java.util.Comparator.comparingInt(this::denomination).reversed());
        var seats = java.util.stream.IntStream.range(0, balances.length).boxed()
            .sorted(java.util.Comparator.comparingLong(seat -> balances[seat])).toList();
        for (int seat : seats) {
            var row = rows.get(seat);
            long remaining = balances[seat];
            if (remaining < 0 || remaining > Integer.MAX_VALUE || !takePayment(pool, row, (int) remaining)) return false;
            while (row.size() < BUST_SLOT) row.add(ItemStack.EMPTY);
            row.add(row.stream().anyMatch(stack -> denomination(stack) == reserveValue()) || debts.isEmpty()
                ? ItemStack.EMPTY : debts.removeLast());
        }
        if (!debts.isEmpty() || pool.stream().anyMatch(stack -> !stack.isEmpty())) return false;
        loading = true;
        try {
            for (int seat = 0; seat < rows.size(); seat++) for (int slot = 0; slot < STICK_SLOTS; slot++)
                drawers[seat].setItem(slot, rows.get(seat).get(slot));
            centrePot.clearContent();
            for (int slot = 0; slot < mergedPot.size(); slot++) centrePot.setItem(slot, mergedPot.get(slot));
            version++;
        } finally { loading = false; }
        return true;
    }

    private boolean takePayment(java.util.List<ItemStack> pool, java.util.List<ItemStack> row, int remaining) {
        if (remaining == 0) return true;
        int unit = paymentMedium.unit();
        if (remaining % unit != 0) return false;
        long total = pool.stream().mapToLong(stack -> (long) denomination(stack) * stack.getCount()).sum();
        if (remaining > total) return false;
        remaining /= unit;
        // Search only reachable sums, with a separate pass per physical copy.
        var source = new int[remaining + 1];
        java.util.Arrays.fill(source, -1);
        source[0] = -2;
        for (int index = 0; index < pool.size() && source[remaining] < 0; index++) {
            var stack = pool.get(index);
            int value = denomination(stack) / unit;
            for (int copy = 0; copy < stack.getCount() && source[remaining] < 0; copy++)
                for (int sum = remaining; sum >= value; sum--)
                    if (source[sum] == -1 && source[sum - value] != -1) source[sum] = index;
        }
        if (source[remaining] == -1) return false;
        while (remaining > 0) {
            var stack = pool.get(source[remaining]);
            remaining -= denomination(stack) / unit;
            var item = stack.split(1);
            var target = row.stream().filter(slot -> ItemStack.isSameItemSameComponents(slot, item)
                && slot.getCount() < slot.getMaxStackSize()).findFirst().orElse(null);
            if (target != null) target.grow(1);
            else if (row.size() < BUST_SLOT) row.add(item);
            else return false;
        }
        return true;
    }

    public void returnSticks(ItemStack carried, int side, boolean fromReserve) {
        if (!carried.isEmpty() && (!carried.is(paymentItem()) || !MahjongSupplies.storable(carried)
            || denomination(carried) == 0)) throw new IllegalArgumentException("Not an active table payment supply");
        returnToDrawers(carried, side, fromReserve);
        if (carried.isEmpty()) return;
        // Split stacks can take up every slot. What does not fit after joining them is left in the hand.
        for (var drawer : drawers) joinStacks(drawer);
        returnToDrawers(carried, side, fromReserve);
    }

    private void returnToDrawers(ItemStack carried, int side, boolean fromReserve) {
        int own = Math.floorMod(side, drawers.length);
        returnToDrawer(carried, drawers[own], fromReserve);
        int seats = Math.max(1, Math.min(drawers.length, paymentSeats));
        int start = Math.floorMod(side, seats);
        for (int offset = 0; offset < seats && !carried.isEmpty(); offset++) {
            int index = (start + offset) % seats;
            if (index != own) returnToDrawer(carried, drawers[index], fromReserve);
        }
    }

    private static void joinStacks(SimpleContainer drawer) {
        for (int slot = 1; slot < BUST_SLOT; slot++) {
            var stack = drawer.getItem(slot);
            for (int first = 0; first < slot && !stack.isEmpty(); first++) {
                var target = drawer.getItem(first);
                int count = ItemStack.isSameItemSameComponents(target, stack)
                    ? Math.min(stack.getCount(), target.getMaxStackSize() - target.getCount()) : 0;
                if (count <= 0) continue;
                target.grow(count);
                stack.shrink(count);
            }
            if (stack.isEmpty()) drawer.setItem(slot, ItemStack.EMPTY);
        }
    }

    private void returnToDrawer(ItemStack carried, SimpleContainer drawer, boolean fromReserve) {
        if (carried.isEmpty()) return;
        if (denomination(carried) != reserveValue()) {
            returnToNormalSlots(carried, drawer);
            return;
        }
        if (fromReserve) {
            returnToReserveSlot(carried, drawer);
            returnToNormalSlots(carried, drawer);
        } else {
            returnToNormalSlots(carried, drawer);
            returnToReserveSlot(carried, drawer);
        }
    }

    private static void returnToReserveSlot(ItemStack carried, SimpleContainer drawer) {
        if (!carried.isEmpty() && drawer.getItem(BUST_SLOT).isEmpty()) drawer.setItem(BUST_SLOT, carried.split(1));
    }

    private static void returnToNormalSlots(ItemStack carried, SimpleContainer drawer) {
        for (int pass = 0; pass < 2 && !carried.isEmpty(); pass++) {
            for (int slot = 0; slot < BUST_SLOT && !carried.isEmpty(); slot++) {
                var target = drawer.getItem(slot);
                if (pass == 0 && ItemStack.isSameItemSameComponents(target, carried)) {
                    int count = Math.min(carried.getCount(), target.getMaxStackSize() - target.getCount());
                    if (count > 0) {
                        target.grow(count); carried.shrink(count); drawer.setChanged();
                    }
                } else if (pass == 1 && target.isEmpty()) drawer.setItem(slot, carried.split(carried.getMaxStackSize()));
            }
        }
    }

    public void returnCentreSticks(ItemStack carried, int fallbackSide) {
        if (!carried.isEmpty() && (!carried.is(MahjongContent.POINT_STICK) || !MahjongSupplies.storable(carried)
            || denomination(carried) != 1000)) {
            returnSticks(carried, fallbackSide, false);
            return;
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < CENTRE_SLOTS && !carried.isEmpty(); slot++) {
                var target = centrePot.getItem(slot);
                if (pass == 0 && ItemStack.isSameItemSameComponents(target, carried)) {
                    int count = Math.min(carried.getCount(), target.getMaxStackSize() - target.getCount());
                    target.grow(count);
                    carried.shrink(count);
                    centrePot.setChanged();
                } else if (pass == 1 && target.isEmpty()) {
                    centrePot.setItem(slot, carried.split(carried.getMaxStackSize()));
                }
            }
        }
        if (!carried.isEmpty()) returnSticks(carried, fallbackSide, false);
    }

    public Preparation prepareSummary(TableSession session, boolean automatic) {
        selectSupplies(session);
        var tiles = session.requiredTiles();
        var problems = new java.util.ArrayList<PreparationProblem>();
        if (!hasCloth()) problems.add(PreparationProblem.CLOTH);
        // A wall would show the faces of its glass tiles, so an ordinary table draws them from a bag.
        if (session.requiresGlassSet() && !automatic && tileBag.isEmpty()) problems.add(PreparationProblem.TILE_BAG);
        Stock stock;
        if (session.requiresGlassSet()) {
            var selected = inspectGlassCases(tiles, requiresGlassSet && tiles.equals(requiredTiles));
            stock = selected.ready()
                ? new Stock(selected.opaqueSlot(), List.copyOf(tiles), selected.opaque(), selected.glassSlot(), selected.glass())
                : null;
            problems.addAll(selected.problems());
        } else {
            CaseCheck selected;
            if (!requiresGlassSet && tiles.equals(requiredTiles) && activeBox >= 0 && activeBox < usableSlots()) {
                var check = DeckAdmission.inspect(boxes.getItem(activeBox), requirementCounts(tiles));
                selected = check.appearance() != null ? new CaseCheck(activeBox, check) : inspectCases(tiles);
            } else {
                selected = inspectCases(tiles);
            }
            stock = selected.check().appearance() == null ? null
                : new Stock(selected.slot(), List.copyOf(tiles), selected.check().appearance());
            problems.addAll(selected.check().problems());
        }
        if (!automatic || manualPayments || forceManualPayments) problems.addAll(preparedSupplies(automatic).problems());
        return new Preparation(List.copyOf(problems), stock);
    }

    private static boolean opaqueMaterial(TileMaterial material) { return material != TileMaterial.GLASS; }
    private static boolean glassMaterial(TileMaterial material) { return material == TileMaterial.GLASS; }

    private static int[] requirementCounts(List<Integer> tiles) {
        var required = new int[2 * (TileData.FIRST_FLOWER + TileData.FLOWER_COUNT)];
        for (int tile : tiles) {
            var flower = FlowerTile.of(tile);
            int face = flower == null ? Tile.kind(tile) : TileData.FIRST_FLOWER + flower.ordinal();
            required[2 * face + (Tile.red(tile) ? 1 : 0)]++;
        }
        return required;
    }

    private static int[] glassRequirementCounts(List<Integer> tiles, boolean glass) {
        var required = new int[2 * (TileData.FIRST_FLOWER + TileData.FLOWER_COUNT)];
        for (int tile : tiles) {
            var flower = FlowerTile.of(tile);
            boolean tileGlass = flower == null && Tile.physicalId(tile) % 4 != 0;
            if (tileGlass != glass) continue;
            int face = flower == null ? Tile.kind(tile) : TileData.FIRST_FLOWER + flower.ordinal();
            required[2 * face + (Tile.red(tile) ? 1 : 0)]++;
        }
        return required;
    }

    private GlassCheck inspectGlassCases(List<Integer> tiles, boolean preferActive) {
        var opaqueRequired = glassRequirementCounts(tiles, false);
        var glassRequired = glassRequirementCounts(tiles, true);
        int usable = usableSlots();
        var opaqueChecks = new DeckAdmission.Check[usable];
        var glassChecks = new DeckAdmission.Check[usable];
        for (int slot = 0; slot < usable; slot++) {
            var box = boxes.getItem(slot);
            opaqueChecks[slot] = DeckAdmission.inspect(box, opaqueRequired, TableEquipment::opaqueMaterial);
            glassChecks[slot] = DeckAdmission.inspect(box, glassRequired, TableEquipment::glassMaterial);
        }
        if (preferActive && activeBox >= 0 && activeBox < usable && glassBox >= 0 && glassBox < usable) {
            var opaque = opaqueChecks[activeBox].appearance();
            var glass = glassChecks[glassBox].appearance();
            if (opaque != null && glass != null && opaque.face().equals(glass.face()))
                return new GlassCheck(activeBox, opaque, glassBox, glass, List.of());
        }
        for (int opaqueSlot = 0; opaqueSlot < usable; opaqueSlot++) {
            var opaque = opaqueChecks[opaqueSlot].appearance();
            if (opaque == null) continue;
            for (int glassSlot = 0; glassSlot < usable; glassSlot++) {
                var glass = glassChecks[glassSlot].appearance();
                if (glass != null && opaque.face().equals(glass.face()))
                    return new GlassCheck(opaqueSlot, opaque, glassSlot, glass, List.of());
            }
        }
        boolean hasOpaque = false, hasGlass = false;
        CaseCheck bestOpaque = null;
        for (int slot = 0; slot < usable; slot++) {
            if (opaqueChecks[slot].appearance() != null) hasOpaque = true;
            if (glassChecks[slot].appearance() != null) hasGlass = true;
            var check = opaqueChecks[slot];
            if (check.appearance() == null && (bestOpaque == null || check.missing() < bestOpaque.check().missing()
                || check.missing() == bestOpaque.check().missing() && !boxes.getItem(slot).isEmpty())) {
                bestOpaque = new CaseCheck(slot, check);
            }
        }
        var problems = new java.util.ArrayList<PreparationProblem>();
        if (hasOpaque && hasGlass) {
            problems.add(PreparationProblem.FACE);
        } else {
            if (!hasOpaque && bestOpaque != null) problems.addAll(bestOpaque.check().problems());
            if (!hasGlass) problems.add(PreparationProblem.GLASS_TILES);
        }
        return new GlassCheck(-1, null, -1, null, List.copyOf(problems));
    }

    private CaseCheck inspectCases(List<Integer> tiles) {
        var required = requirementCounts(tiles);
        CaseCheck best = null;
        int usable = usableSlots();
        for (int slot = 0; slot < usable; slot++) {
            var box = boxes.getItem(slot);
            var check = DeckAdmission.inspect(box, required);
            if (check.appearance() != null) return new CaseCheck(slot, check);
            if (best == null || check.missing() < best.check().missing()
                || check.missing() == best.check().missing() && !box.isEmpty()) best = new CaseCheck(slot, check);
        }
        return best;
    }

    public boolean prepareMatch(boolean automatic) {
        var prepared = preparedSupplies(automatic);
        if (!prepared.problems().isEmpty()) return false;
        loading = true;
        try {
            int usable = usableSlots();
            for (int slot = 0; slot < usable; slot++) boxes.setItem(slot, prepared.boxes().get(slot));
            for (int seat = 0; seat < 4; seat++) for (int slot = 0; slot < STICK_SLOTS; slot++)
                drawers[seat].setItem(slot, prepared.drawers().get(seat).get(slot));
        } finally { loading = false; }
        beginMatch();
        return true;
    }

    private record Supplies(java.util.List<ItemStack> boxes, java.util.List<java.util.List<ItemStack>> drawers, java.util.List<PreparationProblem> problems) {
        static Supplies rejected(java.util.List<PreparationProblem> problems) { return new Supplies(java.util.List.of(), java.util.List.of(), java.util.List.copyOf(problems)); }
    }

    private Supplies preparedSupplies(boolean automatic) {
        var problems = new java.util.ArrayList<PreparationProblem>();
        int dice = 0;
        var boxCopies = new java.util.ArrayList<ItemStack>();
        var contents = new java.util.ArrayList<java.util.List<ItemStack>>();
        int usable = usableSlots();
        for (int slot = 0; slot < usable; slot++) {
            var box = boxes.getItem(slot).copy();
            boxCopies.add(box);
            var items = MahjongSupplies.validBox(box) ? MahjongSupplies.contents(box).stream().map(ItemStack::copy).toList() : java.util.List.<ItemStack>of();
            contents.add(items);
            if (!items.isEmpty()) dice += items.get(MahjongSupplies.DICE_SLOT).getCount();
        }
        if (!automatic && dice < diceCount) problems.add(PreparationProblem.DICE);
        var copies = new java.util.ArrayList<java.util.List<ItemStack>>();
        for (int seat = 0; seat < 4; seat++) {
            var row = new java.util.ArrayList<ItemStack>();
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                var stack = matchActive() ? matchSticks.get(seat * STICK_SLOTS + slot) : drawers[seat].getItem(slot);
                if (!stack.isEmpty() && (!stack.is(paymentItem()) || !MahjongSupplies.storable(stack) || denomination(stack) == 0)
                    && !problems.contains(PreparationProblem.DRAWER_SPACE)) problems.add(PreparationProblem.DRAWER_SPACE);
                row.add(stack.copy());
            }
            copies.add(row);
        }
        var kit = paymentMedium.startingKit(startingBalance, paymentReserve);
        for (var entry : kit.entrySet()) {
            int needed = 0;
            int start = entry.getKey() < 0 ? BUST_SLOT : 0, end = entry.getKey() < 0 ? STICK_SLOTS : BUST_SLOT;
            for (int seat = 0; seat < paymentSeats; seat++) {
                int present = 0;
                for (int slot = start; slot < end; slot++) {
                    var stack = copies.get(seat).get(slot);
                    if (denomination(stack) == entry.getKey()) present += stack.getCount();
                }
                needed += Math.max(0, entry.getValue() - present);
            }
            int available = 0;
            for (var items : contents) for (int slot = MahjongSupplies.TILE_SLOTS; !items.isEmpty() && slot < MahjongSupplies.DYE_SLOT; slot++)
                if (denomination(items.get(slot)) == entry.getKey()) available += items.get(slot).getCount();
            if (available < needed) {
                var problem = cards() ? entry.getKey() < 0 ? PreparationProblem.DEBT_CARDS : PreparationProblem.SCORING_CARDS
                    : entry.getKey() < 0 ? PreparationProblem.BUST_STICKS : PreparationProblem.POINT_STICKS;
                if (!problems.contains(problem)) problems.add(problem);
            }
        }
        if (!problems.isEmpty()) return Supplies.rejected(problems);
        for (int seat = 0; seat < paymentSeats; seat++) {
            var row = copies.get(seat);
            for (var entry : kit.entrySet()) {
                int denomination = entry.getKey(), missing = entry.getValue();
                int start = denomination < 0 ? BUST_SLOT : 0, end = denomination < 0 ? STICK_SLOTS : BUST_SLOT;
                for (int slot = start; slot < end; slot++) if (denomination(row.get(slot)) == denomination) missing -= row.get(slot).getCount();
                for (var items : contents) for (int slot = MahjongSupplies.TILE_SLOTS; !items.isEmpty() && slot < MahjongSupplies.DYE_SLOT && missing > 0; slot++) {
                    var source = items.get(slot);
                    if (denomination(source) != denomination) continue;
                    for (int pass = 0; pass < 2; pass++) for (int target = start; target < end && missing > 0 && !source.isEmpty(); target++) {
                        var stack = row.get(target);
                        if (pass == 0 && ItemStack.isSameItemSameComponents(source, stack)) {
                            int count = Math.min(missing, Math.min(source.getCount(), stack.getMaxStackSize() - stack.getCount()));
                            stack.grow(count); source.shrink(count); missing -= count;
                        } else if (pass == 1 && stack.isEmpty()) {
                            int count = Math.min(missing, Math.min(source.getCount(), source.getMaxStackSize()));
                            row.set(target, source.split(count)); missing -= count;
                        }
                    }
                }
                if (missing > 0) return Supplies.rejected(java.util.List.of(PreparationProblem.DRAWER_SPACE));
            }
            // Free Play uses the actual holdings. Other games settle against a fixed starting balance.
            if (!forceManualPayments && row.subList(0, BUST_SLOT).stream()
                .mapToLong(stack -> (long) denomination(stack) * stack.getCount()).sum() != startingBalance)
                return Supplies.rejected(List.of(PreparationProblem.DRAWER_SPACE));
        }
        for (int slot = 0; slot < usable; slot++) if (!contents.get(slot).isEmpty())
            MahjongSupplies.setContents(boxCopies.get(slot), contents.get(slot));
        return new Supplies(boxCopies, copies, java.util.List.of());
    }

    private int denomination(ItemStack stack) {
        return stack.is(paymentItem()) ? stack.getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) : 0;
    }

    public java.util.List<ItemStack> abandonMatch() {
        version++;
        matchSticks = java.util.List.of();
        var pot = new java.util.ArrayList<ItemStack>();
        loading = true;
        try {
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                var stack = centrePot.removeItemNoUpdate(slot);
                if (!stack.isEmpty()) pot.add(stack);
            }
            centrePot.setChanged();
        } finally { loading = false; }
        return List.copyOf(pot);
    }

    public boolean canSupply(List<Integer> tiles) {
        var required = requirementCounts(tiles);
        int usable = usableSlots();
        for (int slot = 0; slot < usable; slot++)
            if (DeckAdmission.inspect(boxes.getItem(slot), required).appearance() != null) return true;
        return false;
    }

    public boolean canSupplyReds(boolean sanma, top.skyeyefast.mchjong.engine.RedFives reds) {
        int usable = usableSlots();
        for (int slot = 0; slot < usable; slot++)
            if (MahjongSupplies.canSupplyReds(boxes.getItem(slot), sanma, reds)) return true;
        return false;
    }

    /** Six public capability bits, not an inventory dump: three compositions per player count. */
    public int redOptions() {
        int mask = 0;
        for (boolean sanma : new boolean[]{false, true}) for (var reds : top.skyeyefast.mchjong.engine.RedFives.values())
            if (canSupplyReds(sanma, reds)) mask |= 1 << ((sanma ? 3 : 0) + reds.ordinal());
        return mask;
    }

    private CaseCheck nextQualifyingBox() {
        if (!automatic.getAsBoolean() || !alternateBoxes || requiresGlassSet) return null;
        int usable = usableSlots();
        int[] required = requirementCounts(requiredTiles);
        int start = activeBox >= 0 && activeBox < usable ? activeBox : -1;
        for (int offset = 1; offset <= usable; offset++) {
            int candidate = (start + offset) % usable;
            var check = DeckAdmission.inspect(boxes.getItem(candidate), required);
            if (check.appearance() != null) return new CaseCheck(candidate, check);
        }
        return null;
    }

    /** Whether Alternate Boxes has another qualifying usable box pre-shuffled for a quick deal. */
    public boolean quickDeal() {
        var next = nextQualifyingBox();
        return activeBox >= 0 && next != null && next.slot() != activeBox;
    }

    /** Advances to the next qualifying usable box cyclically when Alternate Boxes is on at an automatic table. */
    public boolean advanceActiveBox() {
        var next = nextQualifyingBox();
        if (next == null || next.slot() == activeBox) return false;
        activeBox = next.slot();
        applyAppearance(next.check().appearance());
        version++;
        if (!loading) changed.run();
        return true;
    }

    void reconcileLoadedSelection() {
        refreshSelection();
    }

    private void refreshSelection() {
        if (requiresGlassSet) {
            var selected = inspectGlassCases(requiredTiles, matchInProgress);
            if (selected.ready()) {
                activeBox = selected.opaqueSlot();
                glassBox = selected.glassSlot();
                applyAppearance(selected.opaque());
                glassAppearance = selected.glass();
                return;
            }
            activeBox = -1;
            glassBox = -1;
            resetAppearance();
            return;
        }
        glassBox = -1;
        glassAppearance = null;
        int[] required = requirementCounts(requiredTiles);
        int usable = usableSlots();
        if (matchInProgress && activeBox >= 0 && activeBox < usable) {
            var current = DeckAdmission.inspect(boxes.getItem(activeBox), required);
            if (current.appearance() != null) {
                applyAppearance(current.appearance());
                return;
            }
        }
        for (int slot = 0; slot < usable; slot++) {
            var check = DeckAdmission.inspect(boxes.getItem(slot), required);
            if (check.appearance() != null) {
                activeBox = slot;
                applyAppearance(check.appearance());
                return;
            }
        }
        activeBox = -1;
        resetAppearance();
    }

    private void applyAppearance(DeckAdmission.Appearance appearance) {
        material = appearance.material();
        back = appearance.back();
        preset = appearance.face();
        backPreset = appearance.backPreset();
    }

    private void resetAppearance() {
        material = TileMaterial.BONE;
        back = null;
        preset = TileFacePreset.KANSAI;
        backPreset = DEFAULT_BACK_PRESET;
        glassAppearance = null;
    }

    public ItemStack installCloth(ItemStack source) {
        if (!source.is(MahjongContent.CLOTH_ITEM)) throw new IllegalArgumentException("Not a table cloth");
        ItemStack previous = cloth;
        cloth = source.copyWithCount(1);
        clothColor = MahjongSupplies.color(cloth).getId();
        version++;
        return previous;
    }

    public ItemStack removeCloth() {
        ItemStack previous = cloth;
        cloth = ItemStack.EMPTY;
        clothColor = -1;
        if (!previous.isEmpty()) version++;
        return previous;
    }

    public void save(ValueOutput output) {
        // Empty slots are explicit in a private save, but absent from public appearance packets.
        var storedBoxes = output.list("boxes", ItemStack.OPTIONAL_CODEC);
        for (int slot = 0; slot < BOX_SLOTS; slot++) storedBoxes.add(boxes.getItem(slot));
        output.store("electronic_scorer", ItemStack.OPTIONAL_CODEC, scorer.getItem(0));
        output.store("box_magazine", ItemStack.OPTIONAL_CODEC, magazine.getItem(0));
        output.store("tile_bag", ItemStack.OPTIONAL_CODEC, tileBag.getItem(0));
        output.putBoolean("manual_payments", manualPayments);
        output.putBoolean("alternate_boxes", alternateBoxes);
        output.putInt("active_box", activeBox);
        if (glassBox >= 0) output.putInt("glass_box", glassBox);
        output.store("cloth", ItemStack.OPTIONAL_CODEC, cloth);
        var storedSticks = output.list("stick_drawers", ItemStack.OPTIONAL_CODEC);
        for (var drawer : drawers) for (int slot = 0; slot < STICK_SLOTS; slot++)
            storedSticks.add(drawer.getItem(slot));
        var initialSticks = output.list("match_sticks", ItemStack.OPTIONAL_CODEC);
        for (var stack : matchSticks) initialSticks.add(stack);
        boolean hasPot = false;
        for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
            if (!centrePot.getItem(slot).isEmpty()) {
                hasPot = true;
                break;
            }
        }
        if (hasPot) {
            var storedPot = output.list("riichi_pot", ItemStack.OPTIONAL_CODEC);
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                var stack = centrePot.getItem(slot);
                if (!stack.isEmpty()) storedPot.add(stack);
            }
        }
    }

    public void load(ValueInput input) {
        var storedBoxes = input.list("boxes", ItemStack.OPTIONAL_CODEC);
        var storedPot = input.list("riichi_pot", ItemStack.OPTIONAL_CODEC);
        if (storedBoxes.isPresent() || storedPot.isPresent()) {
            loading = true;
            try {
                centrePot.clearContent();
                if (storedPot.isPresent()) {
                    int dest = 0;
                    for (var stack : storedPot.orElseThrow()) {
                        if (stack.isEmpty()) continue;
                        var item = stack.copy();
                        for (int slot = 0; slot < dest && !item.isEmpty(); slot++) {
                            var target = centrePot.getItem(slot);
                            if (ItemStack.isSameItemSameComponents(target, item) && target.getCount() < target.getMaxStackSize()) {
                                int add = Math.min(item.getCount(), target.getMaxStackSize() - target.getCount());
                                target.grow(add);
                                item.shrink(add);
                            }
                        }
                        if (!item.isEmpty() && dest < CENTRE_SLOTS) centrePot.setItem(dest++, item);
                    }
                }
            } finally { loading = false; }
        }
        var storedMatchSticks = input.list("match_sticks", ItemStack.OPTIONAL_CODEC);
        if (storedMatchSticks.isPresent()) {
            var stored = storedMatchSticks.orElseThrow().stream().toList();
            if (!stored.isEmpty() && stored.size() != 4 * STICK_SLOTS) throw new IllegalArgumentException("Invalid match drawers");
            matchSticks = stored;
        }
        // Update packets contain only the appearance fields, never an item stack.
        if (storedBoxes.isPresent()) {
            loading = true;
            try {
                var stored = storedBoxes.orElseThrow().stream().toList();
                for (int slot = 0; slot < BOX_SLOTS; slot++)
                    boxes.setItem(slot, slot < stored.size() ? stored.get(slot) : ItemStack.EMPTY);
            } finally { loading = false; }
        }
        var storedDrawers = input.list("stick_drawers", ItemStack.OPTIONAL_CODEC);
        if (storedDrawers.isPresent()) {
            loading = true;
            try {
                var stored = storedDrawers.orElseThrow().stream().toList();
                for (int side = 0; side < drawers.length; side++) for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    int index = side * STICK_SLOTS + slot;
                    drawers[side].setItem(slot, index < stored.size() ? stored.get(index) : ItemStack.EMPTY);
                }
            } finally { loading = false; }
        }
        // A private save holds the equipment stacks, or nothing before newer slots existed; an update packet holds only flags.
        if (storedBoxes.isPresent()) {
            loading = true;
            try {
                scorer.setItem(0, input.read("electronic_scorer", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
                magazine.setItem(0, input.read("box_magazine", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
                tileBag.setItem(0, input.read("tile_bag", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
                hasScorer = !scorer.getItem(0).isEmpty();
                hasMagazine = !magazine.getItem(0).isEmpty();
                alternateBoxes = input.getBooleanOr("alternate_boxes", false);
                var savedActive = input.getInt("active_box");
                activeBox = savedActive.orElse(-1);
                if (savedActive.isEmpty() || sessionSelected) {
                    refreshSelection();
                } else if (activeBox >= 0 && activeBox < usableSlots()) {
                    var check = DeckAdmission.inspect(boxes.getItem(activeBox), requirementCounts(requiredTiles));
                    if (check.appearance() != null) applyAppearance(check.appearance());
                } else {
                    refreshSelection();
                }
            } finally { loading = false; }
        } else {
            input.read("electronic_scorer", com.mojang.serialization.Codec.BOOL).ifPresent(value -> hasScorer = value);
        }
        if (storedBoxes.isPresent()) manualPayments = input.getBooleanOr("manual_payments", false);
        else input.read("manual_payments", com.mojang.serialization.Codec.BOOL).ifPresent(value -> forceManualPayments = value);
        input.read("cloth", ItemStack.OPTIONAL_CODEC).ifPresent(stack -> {
            cloth = stack;
            clothColor = cloth.isEmpty() ? -1 : MahjongSupplies.color(cloth).getId();
        });
        input.getInt("cloth_color").ifPresent(value -> clothColor = value);
        input.getInt("tile_back").ifPresent(id -> {
            back = id < 0 ? null : DyeColor.byId(id);
        });
        input.getString("tile_preset").ifPresent(value ->
            preset = new TileFacePreset(net.minecraft.resources.Identifier.parse(value)));
        input.getString("tile_back_preset").ifPresent(value -> backPreset = net.minecraft.resources.Identifier.parse(value));
        input.getString("tile_material").ifPresent(value -> {
            for (TileMaterial candidate : TileMaterial.values())
                if (candidate.getSerializedName().equals(value)) material = candidate;
        });
        input.getInt("glass_tile_back").ifPresentOrElse(id -> {
            DyeColor glassBack = id < 0 ? null : DyeColor.byId(id);
            Identifier glassBackPreset = input.getString("glass_tile_back_preset").map(Identifier::parse).orElse(DEFAULT_BACK_PRESET);
            glassAppearance = new DeckAdmission.Appearance(TileMaterial.GLASS, glassBack, preset, glassBackPreset);
        }, () -> {
            if (input.getString("tile_material").isPresent()) glassAppearance = null;
        });
        version++;
    }

    public void writeAppearance(CompoundTag tag) {
        tag.putBoolean("electronic_scorer", hasScorer);
        tag.putBoolean("manual_payments", manualPayments || forceManualPayments);
        tag.putInt("cloth_color", clothColor);
        tag.putString("tile_material", material.getSerializedName());
        tag.putInt("tile_back", back == null ? -1 : back.getId());
        tag.putString("tile_preset", preset.getSerializedName());
        tag.putString("tile_back_preset", backPreset.toString());
        if (glassAppearance != null) {
            tag.putInt("glass_tile_back", glassAppearance.back() == null ? -1 : glassAppearance.back().getId());
            tag.putString("glass_tile_back_preset", glassAppearance.backPreset().toString());
        }
    }
}
