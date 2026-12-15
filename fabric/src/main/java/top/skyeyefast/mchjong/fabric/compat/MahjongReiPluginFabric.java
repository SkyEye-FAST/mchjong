package top.skyeyefast.mchjong.fabric.compat;

import com.simibubi.create.compat.rei.display.BasinDisplay;
import com.simibubi.create.compat.rei.display.CreateDisplay;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.compat.create.CreateWorkshopDisplays;
import top.skyeyefast.mchjong.compat.rei.MahjongReiPlugin;

/** Adds the MChjong examples to Create Fabric's native REI machine categories. */
public final class MahjongReiPluginFabric extends MahjongReiPlugin {
    @Override public void registerDisplays(DisplayRegistry registry) {
        super.registerDisplays(registry);
        if (!FabricLoader.getInstance().isModLoaded("create") || Minecraft.getInstance().level == null) return;
        CreateIntegration.register(registry);
    }

    private static final class CreateIntegration {
        static void register(DisplayRegistry registry) {
            CreateWorkshopDisplays.mixingRecipes().forEach(recipe -> registry.add(BasinDisplay.mixing(recipe), recipe));
            CreateWorkshopDisplays.packingRecipes().forEach(recipe -> registry.add(BasinDisplay.packing(recipe), recipe));
            CreateWorkshopDisplays.deployingRecipes().forEach(recipe ->
                registry.add(new CreateDisplay<>(recipe, CategoryIdentifier.of("create", "deploying")), recipe));
        }
    }
}
