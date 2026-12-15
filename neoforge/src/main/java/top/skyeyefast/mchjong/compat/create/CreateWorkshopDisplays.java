package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.List;
import com.simibubi.create.content.kinetics.deployer.DeployerApplicationRecipe;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Recipe browsers use examples produced by the same adapters as the machines. */
public final class CreateWorkshopDisplays {
    public record Display(ResourceLocation id, Component title, List<List<ItemStack>> inputs, List<List<ItemStack>> outputs) {}

    private CreateWorkshopDisplays() {}

    /**
     * Only tile printing needs the custom workshop display because Create's generic basin category
     * condenses 144 identical blank tiles into a single over-stacked slot.
     */
    public static List<Display> workshop() {
        var first = new ArrayList<ItemStack>();
        var second = new ArrayList<ItemStack>();
        var third = new ArrayList<ItemStack>();
        var printed = new ArrayList<ItemStack>();
        var box = new ItemStack(MahjongContent.BOX_ITEM);
        var dye = new ItemStack(MahjongContent.MAHJONG_DYE);
        var plate = new ItemStack(CreateCompat.PRINTING_PLATE.get());
        for (var material : TileMaterial.values()) {
            var blank = MahjongSupplies.tile(new TileData(-1, material, false), 64);
            var batch = CreateProcessing.pressing(List.of(blank, blank.copy(), blank.copyWithCount(16), box, dye, plate));
            if (batch == null) throw new IllegalStateException("Invalid workshop example: print/" + material.getSerializedName());
            first.add(batch.inputs().get(0));
            second.add(batch.inputs().get(1));
            third.add(batch.inputs().get(2));
            printed.add(batch.outputs().getFirst());
        }
        return List.of(new Display(
            MahjongContent.id("/create/display/print_tiles"),
            Component.translatable("browser.mchjong.create.print_tiles"),
            List.of(List.copyOf(first), List.copyOf(second), List.copyOf(third), List.of(box), List.of(dye), List.of(plate)),
            List.of(List.copyOf(printed), List.of(plate))));
    }

    public static List<RecipeHolder<BasinRecipe>> mixingRecipes() {
        var recipes = new ArrayList<RecipeHolder<BasinRecipe>>();
        // Use two distinct box materials so Create's BasinCategory keeps two separate count-1 slots.
        var boneBox = MahjongSupplies.completeBox(TileMaterial.BONE);
        var glassBox = MahjongSupplies.completeBox(TileMaterial.GLASS);
        for (var color : DyeColor.values()) {
            var reagent = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(color.getName() + "_dye")));
            addBasin(recipes, "backs/boxes/" + color.getName(), CreateProcessing.mixing(List.of(boneBox, glassBox, reagent)));
            addBasin(recipes, "backs/tiles/" + color.getName(), CreateProcessing.mixing(List.of(
                MahjongSupplies.tile(new TileData(-1, TileMaterial.BONE, false), 64),
                MahjongSupplies.tile(new TileData(-1, TileMaterial.GLASS, false), 64), reagent)));
        }
        addBasin(recipes, "backs/undo", CreateProcessing.mixing(List.of(
            MahjongSupplies.dye(boneBox, DyeColor.BLUE),
            MahjongSupplies.dye(glassBox, DyeColor.BLUE),
            new ItemStack(MahjongContent.UNDO_DYE))));
        MahjongSupplies.markings().forEach((reagent, points) -> addBasin(recipes, "sticks/" + points,
            CreateProcessing.mixing(List.of(new ItemStack(MahjongContent.POINT_STICK, 16), new ItemStack(reagent)))));
        MahjongSupplies.cardMarkings().forEach((reagent, points) -> addBasin(recipes, "cards/" + points,
            CreateProcessing.mixing(List.of(new ItemStack(MahjongContent.SCORING_CARD, 16), new ItemStack(reagent)))));
        return List.copyOf(recipes);
    }

    public static List<RecipeHolder<BasinRecipe>> packingRecipes() {
        var recipes = new ArrayList<RecipeHolder<BasinRecipe>>();
        var box = MahjongSupplies.completeBox(TileMaterial.BONE);
        var marked = MahjongSupplies.markSticks(List.of(new ItemStack(MahjongContent.POINT_STICK, 16)), new ItemStack(Items.BLUE_DYE), 16);
        addBasin(recipes, "pack", CreateProcessing.pressing(List.of(box, marked, new ItemStack(MahjongContent.DICE, 2))));
        return List.copyOf(recipes);
    }

    public static List<RecipeHolder<DeployerApplicationRecipe>> deployingRecipes() {
        var recipes = new ArrayList<RecipeHolder<DeployerApplicationRecipe>>();
        for (int face : new int[] {4, 13, 22}) for (boolean red : new boolean[] {false, true}) {
            var tile = MahjongSupplies.tile(new TileData(face, TileMaterial.BONE, red), 1);
            var dye = new ItemStack(red ? MahjongContent.UNDO_DYE : MahjongContent.RED_DORA_DYE);
            var recipe = CreateProcessing.deploying(tile, dye);
            if (recipe == null) throw new IllegalStateException("Invalid workshop example: five/" + face + "/" + red);
            recipes.add(new RecipeHolder<>(MahjongContent.id("create/display/five/" + face + "/" + red), recipe));
        }
        return List.copyOf(recipes);
    }

    private static void addBasin(List<RecipeHolder<BasinRecipe>> recipes, String id, CreateProcessing.Batch batch) {
        if (batch == null) throw new IllegalStateException("Invalid workshop example: " + id);
        recipes.add(new RecipeHolder<>(MahjongContent.id("create/display/" + id), batch.recipe()));
    }
}
