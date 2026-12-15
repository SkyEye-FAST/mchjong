package top.skyeyefast.mchjong.compat.create;

import com.simibubi.create.content.kinetics.deployer.DeployerApplicationRecipe;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.platform.ItemRegistry;
import top.skyeyefast.mchjong.platform.ResourceIds;

/**
 * Registers dynamic component-aware recipes directly into Create's generic JEI categories.
 * Uses the {@code create} plugin UID namespace so EMI's JEMI bridge runs it whenever Create's own
 * {@code CreateJEI} plugin is active, while {@link CreateWorkshopJei} stays under {@code mchjong}
 * and yields to {@link CreateWorkshopEmi}.
 */
@JeiPlugin
public final class CreateRecipesJei implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return ResourceIds.of("create", "mchjong"); }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        if (!ItemRegistry.containsKey(ResourceIds.of("mchjong", "mahjong_printing_plate"))) return;
        registration.addRecipes(RecipeType.create("create", "mixing", BasinRecipe.class), CreateWorkshopDisplays.mixingRecipes());
        registration.addRecipes(RecipeType.create("create", "packing", BasinRecipe.class), CreateWorkshopDisplays.packingRecipes());
        registration.addRecipes(RecipeType.create("create", "deploying", DeployerApplicationRecipe.class), CreateWorkshopDisplays.deployingRecipes());
    }
}
