package top.skyeyefast.mchjong.fabric.compat;

import com.simibubi.create.compat.emi.CreateEmiPlugin;
import com.simibubi.create.compat.emi.recipes.DeployingEmiRecipe;
import com.simibubi.create.compat.emi.recipes.basin.MixingEmiRecipe;
import com.simibubi.create.compat.emi.recipes.basin.PackingEmiRecipe;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.compat.create.CreateWorkshopDisplays;

/** Create Fabric supplies native EMI categories for the ordinary machine recipes. */
public final class CreateRecipesEmiFabric implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        if (!FabricLoader.getInstance().isModLoaded("create") || Minecraft.getInstance().level == null) return;
        CreateIntegration.register(registry);
    }

    private static final class CreateIntegration {
        static void register(EmiRegistry registry) {
            CreateWorkshopDisplays.mixingRecipes().forEach(recipe -> registry.addRecipe(new MixingEmiRecipe(CreateEmiPlugin.MIXING, recipe)));
            CreateWorkshopDisplays.packingRecipes().forEach(recipe -> registry.addRecipe(new PackingEmiRecipe(recipe)));
            CreateWorkshopDisplays.deployingRecipes().forEach(recipe -> registry.addRecipe(new DeployingEmiRecipe(recipe)));
        }
    }
}
