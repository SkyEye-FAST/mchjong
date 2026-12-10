package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Recipe browsers use examples produced by the same adapters as the machines. */
public final class CreateWorkshopDisplays {
    public record Step(List<ItemStack> items, ItemStack machine) {
        public boolean hasInput() { return !items.isEmpty(); }
    }

    public record Display(ResourceLocation id, String operation, List<List<ItemStack>> inputs, List<ItemStack> outputs,
                          ItemStack machine, List<ItemStack> base, List<Step> steps, int loops, List<ItemStack> catalysts) {
        public Component title() {
            return operation.equals("assemble") && !outputs.isEmpty()
                ? Component.translatable("browser.mchjong.create.assemble", outputs.getFirst().getHoverName())
                : Component.translatable("browser.mchjong.create." + operation);
        }
        public boolean isSequenced() { return !steps.isEmpty(); }
        public boolean requiresBasin() {
            return !isSequenced() && (machine.is(AllBlocks.MECHANICAL_PRESS.asItem()) || machine.is(AllBlocks.MECHANICAL_MIXER.asItem()));
        }
        int sequenceColumns() { return outputs.size() > 1 ? 5 : 6; }
        int sequenceRows() { return Math.max(1, (1 + steps.size() + sequenceColumns() - 1) / sequenceColumns()); }
        int displayHeight() {
            if (!isSequenced() || sequenceRows() == 1) return 80;
            return Math.max(80, 22 + sequenceRows() * 19 + (loops > 1 ? 14 : 0) + 6);
        }
        int stepX(int index) {
            if (sequenceRows() == 1) return index == 0 ? 6 : 28 + (index - 1) * 18;
            int col = index % sequenceColumns();
            return 6 + col * 18 + (col > 0 ? 4 : 0);
        }
        int stepY(int index) {
            return sequenceRows() == 1 ? (loops > 1 ? 24 : 34) : 22 + (index / sequenceColumns()) * 19;
        }
        int arrowX() { return !isSequenced() ? 105 : outputs.size() > 1 ? 114 : 130; }
        int outputBaseX() { return !isSequenced() ? 125 : outputs.size() > 1 ? 132 : 148; }
        int outputBaseY() { return !isSequenced() ? 32 : sequenceRows() == 1 ? stepY(0) : 24; }
        int arrowY() { return isSequenced() ? outputBaseY() + 5 : 49; }
        int loopsY() { return sequenceRows() == 1 ? 54 : 22 + sequenceRows() * 19 + 4; }
    }
    private CreateWorkshopDisplays() {}

    public static List<Display> dynamic() {
        var displays = new ArrayList<Display>();
        for (var material : TileMaterial.values()) {
            var blank = MahjongSupplies.tile(new TileData(-1, material, false), 64);
            add(displays, "print/" + material.getSerializedName(), CreateProcessing.pressing(List.of(
                blank, blank.copy(), blank.copyWithCount(16), new ItemStack(MahjongContent.BOX_ITEM),
                new ItemStack(MahjongContent.MAHJONG_DYE), new ItemStack(CreateCompat.PRINTING_PLATE.get()))));
        }
        var box = MahjongSupplies.completeBox(TileMaterial.BONE);
        for (var color : DyeColor.values()) {
            var reagent = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(color.getName() + "_dye")));
            add(displays, "backs/boxes/" + color.getName(), CreateProcessing.mixing(List.of(box, box.copy(), reagent)));
            add(displays, "backs/tiles/" + color.getName(), CreateProcessing.mixing(List.of(
                MahjongSupplies.tile(new TileData(-1, TileMaterial.BONE, false), 64),
                MahjongSupplies.tile(new TileData(-1, TileMaterial.GLASS, false), 64), reagent)));
        }
        var colored = MahjongSupplies.dye(box, DyeColor.BLUE);
        add(displays, "backs/undo", CreateProcessing.mixing(List.of(colored, colored.copy(), new ItemStack(MahjongContent.UNDO_DYE))));
        MahjongSupplies.markings().forEach((reagent, points) -> add(displays, "sticks/" + points,
            CreateProcessing.mixing(List.of(new ItemStack(MahjongContent.POINT_STICK, 16), new ItemStack(reagent)))));
        MahjongSupplies.cardMarkings().forEach((reagent, points) -> add(displays, "cards/" + points,
            CreateProcessing.mixing(List.of(new ItemStack(MahjongContent.SCORING_CARD, 16), new ItemStack(reagent)))));
        for (int face : new int[] {4, 13, 22}) for (boolean red : new boolean[] {false, true}) {
            var tile = MahjongSupplies.tile(new TileData(face, TileMaterial.BONE, red), 1);
            var dye = new ItemStack(red ? MahjongContent.UNDO_DYE : MahjongContent.RED_DORA_DYE);
            var recipe = CreateProcessing.deploying(tile, dye);
            displays.add(single(MahjongContent.id("/create/display/five/" + face + "/" + red), "deploying",
                List.of(List.of(tile), List.of(dye)), recipe.getRollableResultsAsItemStacks(), new ItemStack(AllBlocks.DEPLOYER.get())));
        }
        var marked = MahjongSupplies.markSticks(List.of(new ItemStack(MahjongContent.POINT_STICK, 16)), new ItemStack(Items.BLUE_DYE), 16);
        add(displays, "pack", CreateProcessing.pressing(List.of(box, marked, new ItemStack(MahjongContent.DICE, 2))));
        return List.copyOf(displays);
    }

    private static void add(List<Display> displays, String id, CreateProcessing.Batch batch) {
        if (batch == null) throw new IllegalStateException("Invalid workshop example: " + id);
        boolean mixing = batch.operation().equals("dye_backs") || batch.operation().equals("mark_sticks");
        var machine = new ItemStack(mixing ? AllBlocks.MECHANICAL_MIXER.get() : AllBlocks.MECHANICAL_PRESS.get());
        displays.add(single(MahjongContent.id("/create/display/" + id), batch.operation(),
            batch.inputs().stream().map(List::of).toList(), batch.outputs(), machine));
    }

    private static Display single(ResourceLocation id, String operation, List<List<ItemStack>> inputs, List<ItemStack> outputs, ItemStack machine) {
        boolean basin = machine.is(AllBlocks.MECHANICAL_PRESS.asItem()) || machine.is(AllBlocks.MECHANICAL_MIXER.asItem());
        var catalysts = basin ? List.of(machine, new ItemStack(AllBlocks.BASIN.get())) : List.of(machine);
        return new Display(id, operation, inputs, outputs, machine, List.of(), List.of(), 1, catalysts);
    }

    /** JEI already receives these data recipes from Create; EMI also exposes them without another addon. */
    public static List<Display> staticRecipes(Level level) {
        var displays = new ArrayList<Display>();
        for (var holder : level.getRecipeManager().getRecipes()) {
            if (!holder.id().getNamespace().equals("mchjong") || !holder.id().getPath().startsWith("create/")) continue;
            if (holder.value() instanceof SequencedAssemblyRecipe assembly) {
                var base = alternatives(assembly.getIngredient(), 1);
                if (base.isEmpty()) continue;
                var steps = new ArrayList<Step>();
                var inputEntries = new ArrayList<IngredientEntry>();
                inputEntries.add(new IngredientEntry(base, 1));
                boolean valid = true;
                for (var seq : assembly.getSequence()) {
                    var stepRecipe = seq.getRecipe();
                    var typeId = stepRecipe.getTypeInfo().getId();
                    boolean deploying = AllRecipeTypes.DEPLOYING.getId().equals(typeId);
                    boolean pressing = AllRecipeTypes.PRESSING.getId().equals(typeId);
                    if (!deploying && !pressing || !stepRecipe.getFluidIngredients().isEmpty()) {
                        valid = false;
                        break;
                    }
                    var stepMachine = machineFor(typeId.getPath());
                    var extra = stepRecipe.getIngredients().stream().skip(1).toList();
                    if (deploying && extra.isEmpty() || extra.stream().anyMatch(ing -> ing.getItems().length == 0)) {
                        valid = false;
                        break;
                    }
                    if (extra.isEmpty()) steps.add(new Step(List.of(), stepMachine));
                    else for (var ing : extra) {
                        var alts = alternatives(ing, 1);
                        steps.add(new Step(alts, stepMachine));
                        inputEntries.add(new IngredientEntry(alts, assembly.getLoops()));
                    }
                }
                if (!valid || steps.isEmpty()) continue;
                var catalysts = new ArrayList<ItemStack>();
                for (var step : steps) {
                    if (catalysts.stream().noneMatch(c -> ItemStack.isSameItemSameComponents(c, step.machine())))
                        catalysts.add(step.machine());
                }
                displays.add(new Display(holder.id(), "assemble", merge(inputEntries),
                    assembly.resultPool.stream().map(result -> result.getStack().copy()).toList(),
                    steps.getFirst().machine(), base, List.copyOf(steps), assembly.getLoops(), List.copyOf(catalysts)));
                continue;
            }
            if (!(holder.value() instanceof ProcessingRecipe<?, ?> recipe)) continue;
            if (recipe.getIngredients().stream().anyMatch(ingredient -> ingredient.getItems().length == 0)) continue;
            var type = recipe.getTypeInfo().getId().getPath();
            var operation = switch (type) {
                case "cutting", "mixing" -> type;
                default -> "assemble";
            };
            var machine = machineFor(type);
            var entries = recipe.getIngredients().stream().map(ing -> new IngredientEntry(alternatives(ing, 1), 1)).toList();
            displays.add(single(holder.id(), operation, merge(entries), recipe.getRollableResultsAsItemStacks(), machine));
        }
        return List.copyOf(displays);
    }

    private static ItemStack machineFor(String type) {
        return new ItemStack(switch (type) {
            case "cutting" -> AllBlocks.MECHANICAL_SAW.get();
            case "pressing", "compacting" -> AllBlocks.MECHANICAL_PRESS.get();
            case "deploying" -> AllBlocks.DEPLOYER.get();
            default -> AllBlocks.MECHANICAL_MIXER.get();
        });
    }

    private static List<ItemStack> alternatives(Ingredient ingredient, int count) {
        return Arrays.stream(ingredient.getItems()).map(stack -> stack.copyWithCount(count)).toList();
    }

    private static final class IngredientEntry {
        final List<ItemStack> alternatives;
        int count;
        IngredientEntry(List<ItemStack> alternatives, int count) { this.alternatives = alternatives; this.count = count; }
    }

    private static List<List<ItemStack>> merge(List<IngredientEntry> entries) {
        var merged = new ArrayList<IngredientEntry>();
        for (var entry : entries) {
            var match = merged.stream().filter(existing -> sameAlternatives(existing.alternatives, entry.alternatives)).findFirst();
            if (match.isPresent()) match.get().count += entry.count;
            else merged.add(new IngredientEntry(entry.alternatives, entry.count));
        }
        return merged.stream().map(entry -> entry.alternatives.stream().map(s -> s.copyWithCount(entry.count)).toList()).toList();
    }

    private static boolean sameAlternatives(List<ItemStack> first, List<ItemStack> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            if (!ItemStack.isSameItemSameComponents(first.get(i), second.get(i))) return false;
        }
        return true;
    }
}
