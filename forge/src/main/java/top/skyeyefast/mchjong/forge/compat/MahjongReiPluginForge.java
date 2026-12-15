package top.skyeyefast.mchjong.forge.compat;

import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.registry.ReloadStage;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;
import top.skyeyefast.mchjong.compat.create.CreateRecipesRei;
import top.skyeyefast.mchjong.compat.rei.MahjongReiPlugin;

@REIPluginClient
public final class MahjongReiPluginForge extends MahjongReiPlugin {
    @Override public void postStage(PluginManager<REIClientPlugin> manager, ReloadStage stage) {
        if (stage == ReloadStage.END && ModList.get().isLoaded("create") && Minecraft.getInstance().level != null)
            CreateRecipesRei.register(manager.get(DisplayRegistry.class), manager.get(CategoryRegistry.class));
    }
}
