package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.deployer.ItemApplicationRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ItemLike;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Item recipes used by MChjong, for browsers without Create's own category renderer. */
public final class CreateBrowserRecipes {
    static final int WIDTH = 178;
    static final int HEIGHT = 76;

    public enum Category {
        SAWING("sawing", AllBlocks.MECHANICAL_SAW, false),
        MIXING("mixing", AllBlocks.MECHANICAL_MIXER, true),
        PACKING("packing", AllBlocks.MECHANICAL_PRESS, true),
        PRESSING("pressing", AllBlocks.MECHANICAL_PRESS, false),
        DEPLOYING("deploying", AllBlocks.DEPLOYER, false),
        SEQUENCE("sequenced_assembly", AllItems.PRECISION_MECHANISM, false);

        private final String name;
        private final Supplier<? extends ItemLike> icon;
        private final boolean basin;

        Category(String name, Supplier<? extends ItemLike> icon, boolean basin) {
            this.name = name;
            this.icon = icon;
            this.basin = basin;
        }

        ResourceLocation id() { return MahjongContent.id("create/" + name); }
        Component title() { return Component.translatable("create.recipe." + name); }
        ItemStack icon() { return new ItemStack(icon.get()); }
        List<ItemStack> machines() {
            if (this == SEQUENCE) return List.of(DEPLOYING.icon(), PRESSING.icon());
            return basin ? List.of(icon(), new ItemStack(AllBlocks.BASIN.get())) : List.of(icon());
        }
    }

    public record Input(List<ItemStack> stacks, boolean consumed, Component hint) {
        boolean machine() { return !consumed && hint == null; }
        Input withCount(int count) {
            return new Input(stacks.stream().map(stack -> stack.copyWithCount(count)).toList(), consumed, hint);
        }
    }
    public record Result(ItemStack stack, float chance) {
        Component hint() {
            return Component.translatable("create.recipe.processing.chance", Math.round(chance * 100));
        }
    }
    public record Display(Category category, List<Input> inputs, List<Result> outputs, int loops) {
        static int inputX(int i) { return 4 + i % 6 * 18; }
        static int inputY(int i) { return 6 + i / 6 * 18; }
        static int outputX(int i) { return 133 + i % 2 * 18; }
        static int outputY(int i) { return 6 + i / 2 * 18; }
        Component repeat() { return Component.translatable("create.recipe.assembly.repeat", loops); }
    }

    private CreateBrowserRecipes() {}

    public static Stream<RecipeHolder<?>> dynamic() {
        return Stream.of(CreateWorkshopDisplays.mixingRecipes(), CreateWorkshopDisplays.packingRecipes(),
            CreateWorkshopDisplays.deployingRecipes()).flatMap(List::stream).map(holder -> holder);
    }

    public static Stream<RecipeHolder<?>> regular(RecipeManager manager) {
        return manager.getRecipes().stream().filter(holder -> holder.id().getNamespace().equals(MahjongContent.MOD_ID)
            && holder.id().getPath().startsWith("create/"));
    }

    public static Display display(RecipeHolder<?> holder) {
        if (holder.value() instanceof SequencedAssemblyRecipe sequence) return sequence(sequence);
        if (!(holder.value() instanceof ProcessingRecipe<?, ?> recipe) || !itemsOnly(recipe)) return null;
        Category category = category(recipe);
        if (category == null) return null;

        var inputs = new ArrayList<Input>();
        for (int i = 0; i < recipe.getIngredients().size(); i++) {
            boolean consumed = !(i == 1 && recipe instanceof ItemApplicationRecipe application && application.shouldKeepHeldItem());
            var stacks = alternatives(recipe.getIngredients().get(i));
            if (stacks.isEmpty()) return null;
            addInput(inputs, new Input(stacks, consumed,
                consumed ? null : Component.translatable("create.recipe.deploying.not_consumed")));
        }
        return display(category, inputs, recipe.getRollableResults().stream()
            .map(output -> new Result(output.getStack().copy(), output.getChance())).toList(), 1);
    }

    private static Display sequence(SequencedAssemblyRecipe recipe) {
        var inputs = new ArrayList<Input>();
        var base = alternatives(recipe.getIngredient());
        if (base.isEmpty()) return null;
        inputs.add(new Input(base, true, null));
        for (var step : recipe.getSequence()) {
            var operation = step.getRecipe();
            var category = category(operation);
            if (category == null || !itemsOnly(operation)) return null;
            var machine = category.icon();
            var extras = operation.getIngredients().stream().skip(1).toList();
            if (extras.isEmpty()) {
                inputs.add(new Input(List.of(machine), false, null));
            } else {
                for (var extra : extras) {
                    var stacks = alternatives(extra);
                    if (stacks.isEmpty()) return null;
                    boolean consumed = !(operation instanceof ItemApplicationRecipe application && application.shouldKeepHeldItem());
                    var hint = machine.getHoverName().copy();
                    if (!consumed) hint.append(" (").append(Component.translatable("create.recipe.deploying.not_consumed")).append(")");
                    inputs.add(new Input(stacks, consumed, hint));
                }
            }
        }
        double total = recipe.resultPool.stream().mapToDouble(result -> result.getChance()).sum();
        if (total <= 0) return null;
        return display(Category.SEQUENCE, inputs, recipe.resultPool.stream()
            .map(output -> new Result(output.getStack().copy(), (float) (output.getChance() / total))).toList(), recipe.getLoops());
    }

    private static Display display(Category category, List<Input> inputs, List<Result> outputs, int loops) {
        if (inputs.size() > 18 || outputs.isEmpty() || outputs.size() > 6) return null;
        return new Display(category, List.copyOf(inputs), outputs, loops);
    }

    private static boolean itemsOnly(ProcessingRecipe<?, ?> recipe) {
        return recipe.getFluidIngredients().isEmpty() && recipe.getFluidResults().isEmpty();
    }

    private static Category category(ProcessingRecipe<?, ?> recipe) {
        if (!(recipe.getTypeInfo() instanceof AllRecipeTypes type)) return null;
        return switch (type) {
            case CUTTING -> Category.SAWING;
            case MIXING -> Category.MIXING;
            case COMPACTING -> Category.PACKING;
            case PRESSING -> Category.PRESSING;
            case DEPLOYING -> Category.DEPLOYING;
            default -> null;
        };
    }

    private static List<ItemStack> alternatives(Ingredient ingredient) {
        return Arrays.stream(ingredient.getItems()).map(stack -> stack.copyWithCount(1)).toList();
    }

    private static void addInput(List<Input> inputs, Input input) {
        for (int i = 0; i < inputs.size(); i++) {
            var previous = inputs.get(i);
            var first = previous.stacks();
            var second = input.stacks();
            if (!previous.consumed() || !input.consumed() || first.size() != second.size()
                || first.stream().anyMatch(stack -> stack.getCount() == stack.getMaxStackSize())) continue;
            boolean same = true;
            for (int j = 0; same && j < first.size(); j++)
                same = ItemStack.isSameItemSameComponents(first.get(j), second.get(j));
            if (same) {
                inputs.set(i, previous.withCount(first.getFirst().getCount() + 1));
                return;
            }
        }
        inputs.add(input);
    }
}
