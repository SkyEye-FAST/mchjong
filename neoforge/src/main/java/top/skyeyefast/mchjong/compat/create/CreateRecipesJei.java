package top.skyeyefast.mchjong.compat.create;

import com.simibubi.create.content.kinetics.deployer.DeployerApplicationRecipe;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.fml.ModList;

/**
 * Registers dynamic component-aware recipes directly into Create's generic JEI categories.
 * Uses the {@code create} plugin UID namespace so EMI's JEMI bridge runs it whenever Create's own
 * {@code CreateJEI} plugin is active, while {@link CreateWorkshopJei} stays under {@code mchjong}
 * and yields to {@link CreateWorkshopEmi}.
 */
@JeiPlugin
public final class CreateRecipesJei implements IModPlugin {
    private static final RecipeType<RecipeHolder<BasinRecipe>> MIXING =
        RecipeType.createRecipeHolderType(ResourceLocation.fromNamespaceAndPath("create", "mixing"));
    private static final RecipeType<RecipeHolder<BasinRecipe>> PACKING =
        RecipeType.createRecipeHolderType(ResourceLocation.fromNamespaceAndPath("create", "packing"));
    private static final RecipeType<RecipeHolder<DeployerApplicationRecipe>> DEPLOYING =
        RecipeType.createRecipeHolderType(ResourceLocation.fromNamespaceAndPath("create", "deploying"));

    @Override public ResourceLocation getPluginUid() { return ResourceLocation.fromNamespaceAndPath("create", "mchjong"); }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        if (!ModList.get().isLoaded("create")) return;
        registration.addRecipes(MIXING, CreateWorkshopDisplays.mixingRecipes());
        registration.addRecipes(PACKING, CreateWorkshopDisplays.packingRecipes());
        registration.addRecipes(DEPLOYING, CreateWorkshopDisplays.deployingRecipes());
    }
}
