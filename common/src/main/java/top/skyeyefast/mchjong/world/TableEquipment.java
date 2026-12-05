package top.skyeyefast.mchjong.world;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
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
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.PreparationProblem;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;

/** Removable physical equipment and a strictly public appearance projection. Never holds game state. */
public final class TableEquipment {
    public static final int BOX_SLOTS = 2;
    public static final int STICK_SLOTS = 10;
    public static final int BUST_SLOT = 9;
    private final SimpleContainer boxes;
    private final SimpleContainer[] drawers = new SimpleContainer[4];
    private ItemStack cloth = ItemStack.EMPTY;
    private MahjongSupplies.Deck deck;
    private RiichiRules rules = RiichiSession.initialRules();
    private int activeBox = -1;
    private PaymentMedium paymentMedium = PaymentMedium.POINT_STICKS;
    private int startingBalance = rules.startingPoints();
    private boolean paymentReserve = !rules.bankruptcy();
    private int paymentSeats = rules.players();
    private int diceCount = 2;

    /** Selects equipment requirements and reports changes to the public Riichi appearance. */
    public boolean selectSession(TableSession session) {
        selectSupplies(session);
        return session instanceof RiichiSession riichi && selectRules(riichi.rules());
    }

    private void selectSupplies(TableSession session) {
        paymentMedium = session.paymentMedium();
        startingBalance = session.startingPaymentBalance();
        paymentReserve = session.requiresPaymentReserve();
        paymentSeats = session.capacity();
        diceCount = session.diceCount();
    }

    public boolean cards() { return paymentMedium == PaymentMedium.SCORING_CARDS; }
    public net.minecraft.world.item.Item paymentItem() { return cards() ? MahjongContent.SCORING_CARD : MahjongContent.POINT_STICK; }
    public int reserveValue() { return paymentMedium.reserveValue(); }
    private boolean loading;
    private long version = 1;
    private java.util.List<ItemStack> matchSticks = java.util.List.of();
    private java.util.List<ItemStack> riichiPot = java.util.List.of();
    private int clothColor = -1;
    private TileMaterial material = TileMaterial.BONE;
    private DyeColor back;
    private TileFacePreset preset = TileFacePreset.KANSAI;
    private net.minecraft.resources.Identifier backPreset = net.minecraft.resources.Identifier.fromNamespaceAndPath("mchjong", "default");

    public TableEquipment(Runnable changed) {
        boxes = trackedContainer(BOX_SLOTS, () -> {
            version++;
            refreshDeck();
            if (!loading) changed.run();
        });
        for (int side = 0; side < drawers.length; side++) {
            drawers[side] = trackedContainer(STICK_SLOTS, () -> {
                version++;
                if (!loading) changed.run();
            });
        }
    }

    private static SimpleContainer trackedContainer(int size, Runnable changed) {
        return new SimpleContainer(size) {
            @Override public void setChanged() {
                super.setChanged();
                changed.run();
            }
        };
    }

    public long version() { return version; }

    public net.minecraft.world.Container boxes() { return boxes; }
    public net.minecraft.world.Container drawer(int side) { return drawers[side]; }
    public boolean hasCloth() { return clothColor >= 0; }
    public DyeColor clothColor() { return DyeColor.byId(clothColor); }
    public TileMaterial material() { return material; }
    public DyeColor back() { return back; }
    public TileFacePreset preset() { return preset; }
    public net.minecraft.resources.Identifier backPreset() { return backPreset; }
    public MahjongSupplies.Deck deck() { return deck; }
    public int activeBox() { return activeBox; }

    public record Stock(int boxSlot, List<Integer> tiles, DeckAdmission.Appearance appearance) {}
    public record Preparation(List<PreparationProblem> problems, Stock stock) {}
    private record CaseCheck(int slot, DeckAdmission.Check check) {}

    /** Selects the required uniform set from one case without changing either case. */
    public Stock stock(TableSession session) {
        var tiles = session.requiredTiles();
        var selected = inspectCases(tiles);
        return selected.check().appearance() == null ? null
            : new Stock(selected.slot(), List.copyOf(tiles), selected.check().appearance());
    }
    public boolean matchActive() { return !matchSticks.isEmpty(); }

    public void beginMatch() {
        version++;
        matchSticks = java.util.stream.IntStream.range(0, 4 * STICK_SLOTS)
            .mapToObj(index -> drawers[index / STICK_SLOTS].getItem(index % STICK_SLOTS).copy()).toList();
    }

    public void endMatch() {
        if (!matchActive()) return;
        version++;
        for (int index = 0; index < matchSticks.size(); index++)
            drawers[index / STICK_SLOTS].setItem(index % STICK_SLOTS, matchSticks.get(index).copy());
        matchSticks = java.util.List.of();
        riichiPot = java.util.List.of();
    }

    /** Redistributes the match's physical supplies only when every balance can be represented. */
    boolean settleAutomatically(java.util.List<Integer> changes, int deposits) {
        if (!matchActive()) return false;
        var pool = new java.util.ArrayList<ItemStack>();
        var debts = new java.util.ArrayList<ItemStack>();
        riichiPot.forEach(stack -> pool.add(stack.copy()));
        var balances = new int[changes.size()];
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
                if (slot != BUST_SLOT) balances[seat] += denomination(matchSticks.get(seat * STICK_SLOTS + slot))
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
        pool.removeIf(ItemStack::isEmpty);
        pool.sort(java.util.Comparator.comparingInt(this::denomination).reversed());
        var seats = java.util.stream.IntStream.range(0, balances.length).boxed()
            .sorted(java.util.Comparator.comparingInt(seat -> balances[seat])).toList();
        for (int seat : seats) {
            var row = rows.get(seat);
            int remaining = balances[seat];
            if (remaining < 0 || !takePayment(pool, row, remaining)) return false;
            while (row.size() < BUST_SLOT) row.add(ItemStack.EMPTY);
            row.add(row.stream().anyMatch(stack -> denomination(stack) == reserveValue()) || debts.isEmpty()
                ? ItemStack.EMPTY : debts.removeLast());
        }
        if (!debts.isEmpty() || pool.stream().anyMatch(stack -> !stack.isEmpty())) return false;
        loading = true;
        try {
            for (int seat = 0; seat < rows.size(); seat++) for (int slot = 0; slot < STICK_SLOTS; slot++)
                drawers[seat].setItem(slot, rows.get(seat).get(slot));
            riichiPot = java.util.List.copyOf(pot);
            version++;
        } finally { loading = false; }
        return true;
    }

    private boolean takePayment(java.util.List<ItemStack> pool, java.util.List<ItemStack> row, int remaining) {
        if (remaining == 0) return true;
        int unit = paymentMedium.unit();
        if (remaining % unit != 0) return false;
        int total = pool.stream().mapToInt(stack -> denomination(stack) * stack.getCount()).sum();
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

    public void returnSticks(ItemStack carried, int side) {
        if (!carried.isEmpty() && (!carried.is(paymentItem()) || !MahjongSupplies.storable(carried)
            || denomination(carried) == 0)) throw new IllegalArgumentException("Not an active table payment supply");
        for (int pass = 0; pass < 2; pass++) for (int offset = 0; offset < 4; offset++) {
            var drawer = drawers[(side + offset) % 4];
            for (int slot = 0; slot < STICK_SLOTS && !carried.isEmpty(); slot++) {
                if (slot == BUST_SLOT && carried.getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) != reserveValue()) continue;
                var target = drawer.getItem(slot);
                if (pass == 0 && ItemStack.isSameItemSameComponents(target, carried)) {
                    int count = Math.min(carried.getCount(), (slot == BUST_SLOT ? 1 : target.getMaxStackSize()) - target.getCount());
                    target.grow(count); carried.shrink(count); drawer.setChanged();
                } else if (pass == 1 && target.isEmpty()) drawer.setItem(slot, carried.split(slot == BUST_SLOT ? 1 : carried.getMaxStackSize()));
            }
        }
        if (!carried.isEmpty()) throw new IllegalStateException("Table payment no longer fits its drawers");
    }

    public boolean manualSuppliesReady() {
        return preparedSupplies().problems().isEmpty();
    }

    public List<PreparationProblem> preparationProblems(TableSession session, boolean automatic) {
        return prepareSummary(session, automatic).problems();
    }

    public Preparation prepareSummary(TableSession session, boolean automatic) {
        selectSupplies(session);
        var tiles = session.requiredTiles();
        var selected = inspectCases(tiles);
        var stock = selected.check().appearance() == null ? null
            : new Stock(selected.slot(), List.copyOf(tiles), selected.check().appearance());
        var problems = new java.util.ArrayList<PreparationProblem>();
        if (!hasCloth()) problems.add(PreparationProblem.CLOTH);
        problems.addAll(selected.check().problems());
        if (!automatic) problems.addAll(preparedSupplies().problems());
        return new Preparation(List.copyOf(problems), stock);
    }

    private CaseCheck inspectCases(List<Integer> tiles) {
        var required = new int[2 * (TileData.FIRST_FLOWER + TileData.FLOWER_COUNT)];
        for (int tile : tiles) {
            var flower = FlowerTile.of(tile);
            int face = flower == null ? Tile.kind(tile) : TileData.FIRST_FLOWER + flower.ordinal();
            required[2 * face + (Tile.red(tile) ? 1 : 0)]++;
        }
        CaseCheck best = null;
        for (int slot = 0; slot < BOX_SLOTS; slot++) {
            var box = boxes.getItem(slot);
            var check = DeckAdmission.inspect(box, required);
            if (check.appearance() != null) return new CaseCheck(slot, check);
            if (best == null || check.missing() < best.check().missing()
                || check.missing() == best.check().missing() && !box.isEmpty()) best = new CaseCheck(slot, check);
        }
        return best;
    }

    public boolean prepareMatch() {
        var prepared = preparedSupplies();
        if (!prepared.problems().isEmpty()) return false;
        loading = true;
        try {
            for (int slot = 0; slot < BOX_SLOTS; slot++) boxes.setItem(slot, prepared.boxes().get(slot));
            for (int seat = 0; seat < 4; seat++) for (int slot = 0; slot < STICK_SLOTS; slot++)
                drawers[seat].setItem(slot, prepared.drawers().get(seat).get(slot));
        } finally { loading = false; }
        beginMatch();
        return true;
    }

    private record Supplies(java.util.List<ItemStack> boxes, java.util.List<java.util.List<ItemStack>> drawers, java.util.List<PreparationProblem> problems) {
        static Supplies rejected(java.util.List<PreparationProblem> problems) { return new Supplies(java.util.List.of(), java.util.List.of(), java.util.List.copyOf(problems)); }
    }

    private Supplies preparedSupplies() {
        var problems = new java.util.ArrayList<PreparationProblem>();
        int dice = 0;
        var boxCopies = new java.util.ArrayList<ItemStack>();
        var contents = new java.util.ArrayList<java.util.List<ItemStack>>();
        for (int slot = 0; slot < BOX_SLOTS; slot++) {
            var box = boxes.getItem(slot).copy();
            boxCopies.add(box);
            var items = MahjongSupplies.validBox(box) ? MahjongSupplies.contents(box).stream().map(ItemStack::copy).toList() : java.util.List.<ItemStack>of();
            contents.add(items);
            if (!items.isEmpty()) dice += items.get(MahjongSupplies.DICE_SLOT).getCount();
        }
        if (dice < diceCount) problems.add(PreparationProblem.DICE);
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
        }
        for (int slot = 0; slot < BOX_SLOTS; slot++) if (!contents.get(slot).isEmpty())
            MahjongSupplies.setContents(boxCopies.get(slot), contents.get(slot));
        return new Supplies(boxCopies, copies, java.util.List.of());
    }

    private int denomination(ItemStack stack) {
        return stack.is(paymentItem()) ? stack.getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) : 0;
    }

    public java.util.List<ItemStack> abandonMatch() {
        version++;
        matchSticks = java.util.List.of();
        var pot = riichiPot;
        riichiPot = java.util.List.of();
        return pot;
    }

    public boolean canSupplyReds(boolean sanma, top.skyeyefast.mchjong.engine.RedFives reds) {
        for (int slot = 0; slot < BOX_SLOTS; slot++)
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

    private boolean selectRules(RiichiRules rules) {
        if (this.rules.equals(rules)) return false;
        this.rules = rules;
        var previous = deck;
        refreshDeck();
        return !java.util.Objects.equals(previous, deck);
    }

    private void refreshDeck() {
        deck = null;
        activeBox = -1;
        for (int slot = 0; slot < BOX_SLOTS && deck == null; slot++) {
            var candidate = MahjongSupplies.deck(boxes.getItem(slot), rules.sanma(), rules.redFives());
            if (candidate != null) { deck = candidate; activeBox = slot; }
        }
        material = deck == null ? TileMaterial.BONE : deck.material();
        back = deck == null ? null : deck.back();
        preset = deck == null ? TileFacePreset.KANSAI : deck.preset();
        backPreset = deck == null ? net.minecraft.resources.Identifier.fromNamespaceAndPath("mchjong", "default") : deck.backPreset();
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
        output.store("cloth", ItemStack.OPTIONAL_CODEC, cloth);
        var storedSticks = output.list("stick_drawers", ItemStack.OPTIONAL_CODEC);
        for (var drawer : drawers) for (int slot = 0; slot < STICK_SLOTS; slot++)
            storedSticks.add(drawer.getItem(slot));
        var initialSticks = output.list("match_sticks", ItemStack.OPTIONAL_CODEC);
        for (var stack : matchSticks) initialSticks.add(stack);
        if (!riichiPot.isEmpty()) {
            var storedPot = output.list("riichi_pot", ItemStack.OPTIONAL_CODEC);
            for (var stack : riichiPot) storedPot.add(stack);
        }
    }

    private static List<ItemStack> readItems(ValueInput.ValueInputList list) {
        return list.stream().map(entry -> entry.getString("id").isEmpty()
            ? ItemStack.EMPTY : entry.read(ItemStack.MAP_CODEC).orElse(ItemStack.EMPTY)).toList();
    }

    public void load(ValueInput input) {
        var storedPot = input.childrenList("riichi_pot");
        riichiPot = storedPot.map(TableEquipment::readItems).orElseGet(java.util.List::of);
        var storedMatchSticks = input.childrenList("match_sticks");
        if (storedMatchSticks.isPresent()) {
            var stored = readItems(storedMatchSticks.orElseThrow());
            if (!stored.isEmpty() && stored.size() != 4 * STICK_SLOTS) throw new IllegalArgumentException("Invalid match drawers");
            matchSticks = java.util.List.copyOf(stored);
        }
        // Update packets contain only the appearance fields, not either item stack.
        var storedBoxes = input.childrenList("boxes");
        if (storedBoxes.isPresent()) {
            loading = true;
            try {
                var stored = readItems(storedBoxes.orElseThrow());
                for (int slot = 0; slot < BOX_SLOTS; slot++)
                    boxes.setItem(slot, slot < stored.size() ? stored.get(slot) : ItemStack.EMPTY);
            } finally { loading = false; }
        }
        var storedDrawers = input.childrenList("stick_drawers");
        if (storedDrawers.isPresent()) {
            loading = true;
            try {
                var stored = readItems(storedDrawers.orElseThrow());
                for (int side = 0; side < drawers.length; side++) for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    int index = side * STICK_SLOTS + slot;
                    drawers[side].setItem(slot, index < stored.size() ? stored.get(index) : ItemStack.EMPTY);
                }
            } finally { loading = false; }
        }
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
        version++;
    }

    public void writeAppearance(CompoundTag tag) {
        tag.putInt("cloth_color", clothColor);
        tag.putString("tile_material", material.getSerializedName());
        tag.putInt("tile_back", back == null ? -1 : back.getId());
        tag.putString("tile_preset", preset.getSerializedName());
        tag.putString("tile_back_preset", backPreset.toString());
    }
}
