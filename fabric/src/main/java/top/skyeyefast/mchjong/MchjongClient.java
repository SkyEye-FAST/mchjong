package top.skyeyefast.mchjong;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.client.MahjongTableRenderer;
import top.skyeyefast.mchjong.client.SeatRenderer;
import top.skyeyefast.mchjong.client.ClientVariantModule;
import top.skyeyefast.mchjong.client.ClientBotAdvice;
import top.skyeyefast.mchjong.network.BotAdviceReply;
import top.skyeyefast.mchjong.network.CalculatorOpenPayload;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.network.VariantListPayload;
import top.skyeyefast.mchjong.variant.VariantModules;
import top.skyeyefast.mchjong.world.MahjongContent;

public final class MchjongClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        VariantModules.register(ClientVariantModule.class, ClientVariantModule::register);
        Registry.register(BuiltInClientRegistries.SPECIAL_MODEL_RENDERER_TYPE,
            top.skyeyefast.mchjong.client.MahjongItemRenderer.TYPE,
            top.skyeyefast.mchjong.client.MahjongItemRenderer.MAP_CODEC);
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
            .registerReloadListener(MahjongContent.id("tile_face_presets"),
                (net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                    resources -> {
                        top.skyeyefast.mchjong.client.TileFacePresets.reload(resources);
                        top.skyeyefast.mchjong.client.RuleHelp.reload(resources);
                    });
        net.minecraft.client.KeyMapping.Category.register(top.skyeyefast.mchjong.client.TableKeyMappings.CATEGORY.id());
        for (var mapping : top.skyeyefast.mchjong.client.TableKeyMappings.all())
            net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(mapping);
        MenuScreens.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
            MahjongContent.BOX_MENU, top.skyeyefast.mchjong.client.MahjongBoxScreen::new);
        MenuScreens.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
            MahjongContent.TABLE_MENU, top.skyeyefast.mchjong.client.MahjongTableScreen::new);
        MenuScreens.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
            MahjongContent.STICK_MENU, top.skyeyefast.mchjong.client.PointStickScreen::new);
        MenuScreens.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
            MahjongContent.MONITOR_MENU, top.skyeyefast.mchjong.client.MatchMonitorScreen::new);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            top.skyeyefast.mchjong.client.RiichiAudio.tick();
            top.skyeyefast.mchjong.client.SeatedCamera.tick();
            top.skyeyefast.mchjong.client.ClientReplays.tick();
            top.skyeyefast.mchjong.client.ClientStatistics.tick();
            top.skyeyefast.mchjong.client.TileFacePresets.tick();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client ->
            top.skyeyefast.mchjong.client.RiichiAudio.close());
        BlockEntityRenderers.register((WritableRegistry<net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
            MahjongContent.TABLE_ENTITY, MahjongTableRenderer::new);
        BlockEntityRenderers.register((WritableRegistry<net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
            MahjongContent.STOOL_ENTITY, top.skyeyefast.mchjong.client.FurnitureRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, MahjongContent.SEAT_ENTITY, SeatRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, MahjongContent.THROWN_TILE, ThrownItemRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, MahjongContent.SCORING_CHART_ENTITY,
            top.skyeyefast.mchjong.client.ScoringChartRenderer::new);
        top.skyeyefast.mchjong.world.ScoringChartEntity.setClientOpener(top.skyeyefast.mchjong.client.ScoringChartScreen::open);
        ClientBotAdvice.initialize(() -> ClientPlayNetworking.canSend(BotAdviceRequest.TYPE));
        ClientPlayNetworking.registerGlobalReceiver(BotAdviceReply.TYPE,
            (payload, context) -> context.client().execute(() -> ClientBotAdvice.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.YakuSetsPayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.ClientYakuSets.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(CalculatorOpenPayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.CalculatorScreen.open(payload.context())));
        ClientPlayNetworking.registerGlobalReceiver(TableViewPayload.TYPE,
            (payload, context) -> context.client().execute(() -> TablePayloadVariants.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(VariantListPayload.TYPE,
            (payload, context) -> ClientVariantDefinitions.receive(payload, context.player().connection.getConnection()));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.VoiceAppearancePayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.VoicePresets.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.ChunkedPayload.TYPE,
            (payload, context) -> context.client().execute(() -> {
                if (payload.kind().statistics()) top.skyeyefast.mchjong.client.ClientStatistics.receive(payload);
                else top.skyeyefast.mchjong.client.ClientReplays.receive(payload);
            }));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetManifestPayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetBundlePayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.StickAppearancePayload.TYPE,
            (payload, context) -> context.client().execute(() -> top.skyeyefast.mchjong.client.RiichiStickPresets.receive(payload)));
    }
}
