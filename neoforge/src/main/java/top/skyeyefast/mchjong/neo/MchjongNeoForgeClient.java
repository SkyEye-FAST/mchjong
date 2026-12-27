package top.skyeyefast.mchjong.neo;

import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import top.skyeyefast.mchjong.client.FurnitureRenderer;
import top.skyeyefast.mchjong.client.MahjongBoxScreen;
import top.skyeyefast.mchjong.client.MahjongItemRenderer;
import top.skyeyefast.mchjong.client.MahjongTableRenderer;
import top.skyeyefast.mchjong.client.MahjongTableScreen;
import top.skyeyefast.mchjong.client.MatchMonitorScreen;
import top.skyeyefast.mchjong.client.PointStickScreen;
import top.skyeyefast.mchjong.client.SeatRenderer;
import top.skyeyefast.mchjong.item.MahjongBoxMenu;
import top.skyeyefast.mchjong.item.MahjongTableMenu;
import top.skyeyefast.mchjong.item.MatchMonitorMenu;
import top.skyeyefast.mchjong.item.PointStickMenu;
import top.skyeyefast.mchjong.world.FurnitureBlockEntity;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;
import top.skyeyefast.mchjong.world.ThrownMahjongTile;

@EventBusSubscriber(modid = MahjongContent.MOD_ID, value = Dist.CLIENT)
public final class MchjongNeoForgeClient {
    private MchjongNeoForgeClient() {}
    public static void registerConfigScreen(net.neoforged.fml.ModContainer container) {
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            (ignored, parent) -> new top.skyeyefast.mchjong.client.PersonalSettingsScreen(parent));
    }
    @SubscribeEvent public static void registerClientContent(RegisterEvent event) {
        event.register(ClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, MahjongItemRenderer.TYPE,
            () -> MahjongItemRenderer.MAP_CODEC);
        event.register(ClientRegistries.MENU_SCREEN, registry -> {
            MenuScreens.ScreenConstructor<MahjongBoxMenu, MahjongBoxScreen> box = MahjongBoxScreen::new;
            MenuScreens.ScreenConstructor<MahjongTableMenu, MahjongTableScreen> table = MahjongTableScreen::new;
            MenuScreens.ScreenConstructor<PointStickMenu, PointStickScreen> sticks = PointStickScreen::new;
            MenuScreens.ScreenConstructor<MatchMonitorMenu, MatchMonitorScreen> monitor = MatchMonitorScreen::new;
            registry.register(MahjongContent.id("mahjong_box"), box);
            registry.register(MahjongContent.id("mahjong_table"), table);
            registry.register(MahjongContent.id("point_sticks"), sticks);
            registry.register(MahjongContent.id("match_monitor"), monitor);
        });
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, registry -> {
            BlockEntityRendererProvider<MahjongTableBlockEntity, MahjongTableRenderer.State> table = MahjongTableRenderer::new;
            BlockEntityRendererProvider<FurnitureBlockEntity, FurnitureRenderer.State> stool = FurnitureRenderer::new;
            registry.register(MahjongContent.id("mahjong_table"), table);
            registry.register(MahjongContent.id("mahjong_stool"), stool);
        });
        event.register(ClientRegistries.ENTITY_RENDERER, MahjongContent.id("seat"), () -> (EntityRendererProvider<SeatEntity>) SeatRenderer::new);
        event.register(ClientRegistries.ENTITY_RENDERER, MahjongContent.id("mahjong_tile"),
            () -> (EntityRendererProvider<ThrownMahjongTile>) ThrownItemRenderer::new);
        event.register(ClientRegistries.ENTITY_RENDERER, MahjongContent.id("scoring_chart"),
            () -> (EntityRendererProvider<top.skyeyefast.mchjong.world.ScoringChartEntity>) top.skyeyefast.mchjong.client.ScoringChartRenderer::new);
    }
    @SubscribeEvent public static void resources(net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) {
        event.addListener(MahjongContent.id("tile_face_presets"), (net.minecraft.server.packs.resources.ResourceManagerReloadListener)
            top.skyeyefast.mchjong.client.TileFacePresets::reload);
        event.addListener(MahjongContent.id("rule_help"), (net.minecraft.server.packs.resources.ResourceManagerReloadListener)
            top.skyeyefast.mchjong.client.RuleHelp::reload);
    }
    @SubscribeEvent public static void keys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        event.registerCategory(top.skyeyefast.mchjong.client.TableKeyMappings.CATEGORY);
        for (var mapping : top.skyeyefast.mchjong.client.TableKeyMappings.all()) event.register(mapping);
    }
    @SubscribeEvent public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> top.skyeyefast.mchjong.world.ScoringChartEntity.setClientOpener(top.skyeyefast.mchjong.client.ScoringChartScreen::open));
    }
    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        top.skyeyefast.mchjong.client.RiichiAudio.tick();
        top.skyeyefast.mchjong.client.SeatedCamera.tick();
        top.skyeyefast.mchjong.client.ClientReplays.tick();
        top.skyeyefast.mchjong.client.ClientStatistics.tick();
        top.skyeyefast.mchjong.client.TileFacePresets.tick();
    }
    @SubscribeEvent public static void close(net.neoforged.neoforge.event.GameShuttingDownEvent event) {
        top.skyeyefast.mchjong.client.RiichiAudio.close();
    }
}
