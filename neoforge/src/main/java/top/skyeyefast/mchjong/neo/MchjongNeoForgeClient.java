package top.skyeyefast.mchjong.neo;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import top.skyeyefast.mchjong.client.MahjongTableRenderer;
import top.skyeyefast.mchjong.client.SeatRenderer;
import top.skyeyefast.mchjong.world.MahjongContent;

@EventBusSubscriber(modid = MahjongContent.MOD_ID, value = Dist.CLIENT)
public final class MchjongNeoForgeClient {
    private static final boolean PATCHOULI = net.neoforged.fml.ModList.get().isLoaded("patchouli");
    private MchjongNeoForgeClient() {}
    public static void registerConfigScreen(net.neoforged.fml.ModContainer container) {
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            (ignored, parent) -> new top.skyeyefast.mchjong.client.PersonalSettingsScreen(parent));
    }
    @SubscribeEvent public static void models(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event) {
        for (var id : top.skyeyefast.mchjong.client.RiichiStickModel.MODELS)
            event.register(net.minecraft.client.resources.model.ModelResourceLocation.standalone(id));
    }
    @SubscribeEvent public static void resources(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
            top.skyeyefast.mchjong.client.TileFacePresets::reload);
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
            top.skyeyefast.mchjong.client.RuleHelp::reload);
    }
    @SubscribeEvent public static void keys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        for (var mapping : top.skyeyefast.mchjong.client.TableKeyMappings.all()) event.register(mapping);
    }
    @SubscribeEvent public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        if (net.neoforged.fml.ModList.get().isLoaded("touhou_little_maid"))
            event.enqueueWork(top.skyeyefast.mchjong.compat.maid.client.MaidSeatMounts::register);
        event.enqueueWork(() -> top.skyeyefast.mchjong.client.RiichiStickModel.initialize(id -> net.minecraft.client.Minecraft.getInstance()
            .getModelManager().getModel(net.minecraft.client.resources.model.ModelResourceLocation.standalone(id))));
        event.enqueueWork(() -> top.skyeyefast.mchjong.world.ScoringChartEntity.setClientOpener(top.skyeyefast.mchjong.client.ScoringChartScreen::open));
        if (net.neoforged.fml.ModList.get().isLoaded("create"))
            event.enqueueWork(top.skyeyefast.mchjong.compat.create.CreatePonder::register);
        else if (net.neoforged.fml.ModList.get().isLoaded("ponder"))
            event.enqueueWork(() -> top.skyeyefast.mchjong.compat.ponder.MchjongPonder.register());
    }
    @SubscribeEvent public static void screens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(MahjongContent.BOX_MENU, top.skyeyefast.mchjong.client.MahjongBoxScreen::new);
        event.register(MahjongContent.TABLE_MENU, top.skyeyefast.mchjong.client.MahjongTableScreen::new);
        event.register(MahjongContent.STICK_MENU, top.skyeyefast.mchjong.client.PointStickScreen::new);
        event.register(MahjongContent.MONITOR_MENU, top.skyeyefast.mchjong.client.MatchMonitorScreen::new);
    }
    @SubscribeEvent public static void items(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
        top.skyeyefast.mchjong.client.HeldSupplyArm.initialize((model, context, pose, leftHand) ->
            model.applyTransform(context, pose, leftHand));
        var renderer = new top.skyeyefast.mchjong.client.MahjongItemRenderer();
        event.registerItem(new net.neoforged.neoforge.client.extensions.common.IClientItemExtensions() {
            @Override public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() { return renderer; }
        }, top.skyeyefast.mchjong.client.MahjongItemRenderer.items());
    }
    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        top.skyeyefast.mchjong.compat.patchouli.ManualClient.tick(PATCHOULI);
        top.skyeyefast.mchjong.client.RiichiAudio.tick();
        top.skyeyefast.mchjong.client.SeatedCamera.tick();
        top.skyeyefast.mchjong.client.ClientReplays.tick();
        top.skyeyefast.mchjong.client.ClientStatistics.tick();
        top.skyeyefast.mchjong.client.TileFacePresets.tick();
    }
    @SubscribeEvent public static void close(net.neoforged.neoforge.event.GameShuttingDownEvent event) {
        top.skyeyefast.mchjong.client.RiichiAudio.close();
    }
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(MahjongContent.TABLE_ENTITY, MahjongTableRenderer::new);
        event.registerBlockEntityRenderer(MahjongContent.STOOL_ENTITY, top.skyeyefast.mchjong.client.FurnitureRenderer::new);
        event.registerEntityRenderer(MahjongContent.SEAT_ENTITY, SeatRenderer::new);
        event.registerEntityRenderer(MahjongContent.THROWN_TILE, ThrownItemRenderer::new);
        event.registerEntityRenderer(MahjongContent.SCORING_CHART_ENTITY, top.skyeyefast.mchjong.client.ScoringChartRenderer::new);
    }
}
