package top.skyeyefast.mchjong;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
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
        boolean patchouli = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("patchouli");
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("touhou_little_maid"))
            top.skyeyefast.mchjong.compat.maid.client.MaidSeatMounts.register();
        top.skyeyefast.mchjong.fabric.mixin.SpecialModelRenderersAccessor.mchjong$idMapper().put(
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
        net.minecraft.client.gui.screens.MenuScreens.register(MahjongContent.BOX_MENU, top.skyeyefast.mchjong.client.MahjongBoxScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(MahjongContent.TABLE_MENU, top.skyeyefast.mchjong.client.MahjongTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(MahjongContent.STICK_MENU, top.skyeyefast.mchjong.client.PointStickScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(MahjongContent.MONITOR_MENU, top.skyeyefast.mchjong.client.MatchMonitorScreen::new);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            top.skyeyefast.mchjong.compat.patchouli.ManualClient.tick(patchouli);
            top.skyeyefast.mchjong.client.RiichiAudio.tick();
            top.skyeyefast.mchjong.client.SeatedCamera.tick();
            top.skyeyefast.mchjong.client.ClientReplays.tick();
            top.skyeyefast.mchjong.client.ClientStatistics.tick();
            top.skyeyefast.mchjong.client.TileFacePresets.tick();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client ->
            top.skyeyefast.mchjong.client.RiichiAudio.close());
        BlockEntityRenderers.register(MahjongContent.TABLE_ENTITY, MahjongTableRenderer::new);
        BlockEntityRenderers.register(MahjongContent.STOOL_ENTITY, top.skyeyefast.mchjong.client.FurnitureRenderer::new);
        EntityRenderers.register(MahjongContent.SEAT_ENTITY, SeatRenderer::new);
        EntityRenderers.register(MahjongContent.THROWN_TILE, ThrownItemRenderer::new);
        EntityRenderers.register(MahjongContent.SCORING_CHART_ENTITY, top.skyeyefast.mchjong.client.ScoringChartRenderer::new);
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
