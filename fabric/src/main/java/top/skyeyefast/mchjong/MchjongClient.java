package top.skyeyefast.mchjong;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.client.ClientVariantModule;
import top.skyeyefast.mchjong.client.MahjongTableRenderer;
import top.skyeyefast.mchjong.client.SeatRenderer;
import top.skyeyefast.mchjong.client.ClientBotAdvice;
import top.skyeyefast.mchjong.network.BotAdviceReply;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.CalculatorOpenPayload;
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
        net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin.register(context ->
            context.addModels(top.skyeyefast.mchjong.client.RiichiStickModel.MODELS));
        top.skyeyefast.mchjong.client.RiichiStickModel.initialize(id -> net.minecraft.client.Minecraft.getInstance()
            .getModelManager().getModel(id));
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
            .registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                @Override public net.minecraft.resources.ResourceLocation getFabricId() { return MahjongContent.id("tile_face_presets"); }
                @Override public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resources) {
                    top.skyeyefast.mchjong.client.TileFacePresets.reload(resources);
                    top.skyeyefast.mchjong.client.RuleHelp.reload(resources);
                }
            });
        top.skyeyefast.mchjong.client.HeldSupplyArm.initialize((model, context, pose, leftHand) ->
            model.getTransforms().getTransform(context).apply(leftHand, pose));
        for (var mapping : top.skyeyefast.mchjong.client.TableKeyMappings.all())
            net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(mapping);
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("create"))
            top.skyeyefast.mchjong.compat.create.CreatePonder.register();
        else if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("ponder"))
            top.skyeyefast.mchjong.compat.ponder.MchjongPonder.register();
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
        var itemRenderer = new top.skyeyefast.mchjong.client.MahjongItemRenderer();
        for (var item : top.skyeyefast.mchjong.client.MahjongItemRenderer.items())
            net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry.INSTANCE.register(item, itemRenderer::renderByItem);
        EntityRendererRegistry.register(MahjongContent.SEAT_ENTITY, SeatRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.YakuSetsPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.YakuSetsPayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.ClientYakuSets.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(CalculatorOpenPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = CalculatorOpenPayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.CalculatorScreen.open(payload.context()));
        });
        EntityRendererRegistry.register(MahjongContent.THROWN_TILE, ThrownItemRenderer::new);
        EntityRendererRegistry.register(MahjongContent.SCORING_CHART_ENTITY, top.skyeyefast.mchjong.client.ScoringChartRenderer::new);
        top.skyeyefast.mchjong.world.ScoringChartEntity.setClientOpener(top.skyeyefast.mchjong.client.ScoringChartScreen::open);
        ClientBotAdvice.initialize(() -> ClientPlayNetworking.canSend(BotAdviceRequest.TYPE));
        ClientPlayNetworking.registerGlobalReceiver(BotAdviceReply.TYPE, (client, handler, buffer, sender) -> {
            var payload = BotAdviceReply.decode(buffer);
            client.execute(() -> ClientBotAdvice.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(TableViewPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = TableViewPayload.decode(buffer);
            client.execute(() -> TablePayloadVariants.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(VariantListPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = VariantListPayload.decode(buffer);
            client.execute(() -> ClientVariantDefinitions.receive(payload, handler.getConnection()));
        });
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.VoiceAppearancePayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.VoiceAppearancePayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.VoicePresets.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.ChunkedPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.ChunkedPayload.decode(buffer);
            client.execute(() -> {
                if (payload.kind().statistics()) top.skyeyefast.mchjong.client.ClientStatistics.receive(payload);
                else top.skyeyefast.mchjong.client.ClientReplays.receive(payload);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetManifestPayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.PresetManifestPayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetBundlePayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.PresetBundlePayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.StickAppearancePayload.TYPE, (client, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.StickAppearancePayload.decode(buffer);
            client.execute(() -> top.skyeyefast.mchjong.client.RiichiStickPresets.receive(payload));
        });
    }
}
