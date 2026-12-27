package top.skyeyefast.mchjong.compat.recipes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.recipe.SupplyCraftingRecipe;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Finite, executable examples, derived from recipes present in the current datapack.
 * Alternatives are admitted only when the actual recipe produces the same complete output. */
public final class SupplyRecipeExamples {
    private SupplyRecipeExamples() {}

    public static List<SupplyRecipeExample> create(Level level) {
        var examples = new ArrayList<SupplyRecipeExample>();
        var recipes = java.util.Arrays.stream(SupplyCraftingRecipe.Operation.values())
            .map(operation -> new RecipeHolder<>(ResourceKey.create(Registries.RECIPE,
                MahjongContent.id(operation.name().toLowerCase(java.util.Locale.ROOT))), new SupplyCraftingRecipe(operation)))
            .toList();
        for (var holder : recipes) {
            if (holder.value() instanceof SupplyCraftingRecipe recipe) {
                switch (recipe.operation()) {
                    case RED_FIVE, UNDO_RED_FIVE -> {
                        boolean red = recipe.operation() == SupplyCraftingRecipe.Operation.RED_FIVE;
                        for (var material : TileMaterial.values()) for (int face : new int[]{4, 13, 22})
                            add(examples, level, holder, material.getSerializedName() + "/" + face,
                                List.of(MahjongSupplies.tile(new TileData(face, material, !red), DyeColor.BLUE, 1),
                                    new ItemStack(red ? MahjongContent.RED_DORA_DYE : MahjongContent.UNDO_DYE)));
                    }
                    case MARK_STICK -> {
                        for (var item : List.of(MahjongContent.POINT_STICK, MahjongContent.SCORING_CARD))
                            (item == MahjongContent.SCORING_CARD ? MahjongSupplies.cardMarkings() : SupplyCraftingRecipe.markings()).entrySet().stream()
                        .sorted(java.util.Map.Entry.comparingByValue()).forEach(mark -> {
                            var input = new ArrayList<ItemStack>();
                            for (int i = 0; i < 8; i++) input.add(new ItemStack(item));
                            input.add(new ItemStack(mark.getKey()));
                            add(examples, level, holder, (item == MahjongContent.SCORING_CARD ? "cards/" : "") + mark.getValue() + "/8", input);
                        });
                    }
                    case UPGRADE_TABLE -> {
                        for (var wood : FurnitureWood.values()) {
                            var input = SupplyCraftingRecipe.upgradePattern().stream().map(ItemStack::new).toList();
                            input.get(4).set(MahjongComponents.WOOD, wood);
                            add(examples, level, holder, wood.getSerializedName(), input);
                        }
                    }
                    case DYE -> {
                        for (var color : DyeColor.values()) {
                            var targets = new ArrayList<ItemStack>();
                            targets.add(new ItemStack(MahjongContent.CLOTH_ITEM));
                            for (var wood : FurnitureWood.values()) {
                                var stool = new ItemStack(MahjongContent.STOOL_ITEM);
                                stool.set(MahjongComponents.WOOD, wood);
                                targets.add(stool);
                            }
                            for (var material : TileMaterial.values()) {
                                for (int face : new int[]{-1, 4, TileData.FIRST_FLOWER + TileData.FLOWER_COUNT - 1})
                                    targets.add(MahjongSupplies.tile(new TileData(face, material, face == 4), face == -1 ? null : DyeColor.BLUE, 1));
                                targets.add(MahjongSupplies.completeBox(material, DyeColor.BLUE));
                                targets.add(blanks(material, DyeColor.BLUE, true));
                            }
                            for (int i = 0; i < targets.size(); i++)
                                add(examples, level, holder, color.getName() + "/" + i,
                                    List.of(targets.get(i), MahjongSupplies.dyeItem(color)));
                        }
                    }
                }
            }
        }
        return List.copyOf(examples);
    }

    public static ItemStack blanks(TileMaterial material, DyeColor color, boolean spares) {
        var items = net.minecraft.core.NonNullList.withSize(MahjongSupplies.BOX_SLOTS, ItemStack.EMPTY);
        var data = new TileData(-1, material, false);
        items.set(0, MahjongSupplies.tile(data, color, 64));
        items.set(1, MahjongSupplies.tile(data, color, 64));
        items.set(2, MahjongSupplies.tile(data, color, spares ? 16 : 8));
        if (spares) {
            var stick = new ItemStack(MahjongContent.POINT_STICK, 4);
            stick.set(MahjongComponents.POINTS, 1000);
            items.set(MahjongSupplies.TILE_SLOTS, stick);
        }
        var box = new ItemStack(MahjongContent.BOX_ITEM);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
        return box;
    }

    private static void add(List<SupplyRecipeExample> examples, Level level, RecipeHolder<?> source,
                            String variant, List<ItemStack> ingredients) {
        var input = new ArrayList<>(ingredients);
        input.addAll(Collections.nCopies(9 - input.size(), ItemStack.EMPTY));
        var sourceId = source.id().identifier();
        var id = MahjongContent.id("supplies/" + sourceId.getNamespace() + "/" + sourceId.getPath() + "/" + variant);
        var candidate = new SupplyRecipeExample(id, source, List.copyOf(input), ItemStack.EMPTY, List.of(input.getFirst()));
        var output = candidate.assemble(level);
        // A datapack may restrict a vanilla ingredient. Only publish actual matches.
        if (output.isEmpty()) return;
        var alternatives = new ArrayList<ItemStack>();
        alternatives.add(input.getFirst());
        if (source.value() instanceof SupplyCraftingRecipe recipe && recipe.operation() == SupplyCraftingRecipe.Operation.DYE) {
            for (var color : DyeColor.values()) {
                var variantInput = new ArrayList<>(input);
                var variantStack = MahjongSupplies.dye(input.getFirst(), color);
                if (ItemStack.isSameItemSameComponents(input.getFirst(), variantStack)) continue;
                variantInput.set(0, variantStack);
                var variantExample = new SupplyRecipeExample(id, source, variantInput, output, List.of(variantStack));
                var result = variantExample.assemble(level);
                if (ItemStack.matches(output, result)) alternatives.add(variantStack);
            }
        }
        examples.add(new SupplyRecipeExample(id, source, candidate.input(), output, List.copyOf(alternatives)));
    }
}
