package top.skyeyefast.mchjong;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.variant.VariantModules;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.BotAdviceNetworking;
import top.skyeyefast.mchjong.network.BotAdviceReply;
import top.skyeyefast.mchjong.network.CalculatorOpenPayload;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.network.TableClockPayload;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.network.VariantListPayload;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;
import top.skyeyefast.mchjong.world.ThrownMahjongTile;

public class Mchjong implements ModInitializer {
    public static final String MOD_ID = "mchjong";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final CreativeModeTab TAB = FabricCreativeModeTab.builder()
        .icon(() -> MahjongSupplies.tile(new TileData(Tile.RED, TileMaterial.BONE, false), 1))
        .title(Component.translatable("itemGroup.mchjong"))
        .displayItems((params, output) -> top.skyeyefast.mchjong.item.MahjongCatalog.entries().forEach(output::accept))
        .build();

    @Override
    public void onInitialize() {
        VariantModules.registerCommon();
        top.skyeyefast.mchjong.compat.maid.MaidData.register();
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.get(net.minecraft.server.packs.PackType.SERVER_DATA)
            .registerReloadListener(MahjongContent.id("yaku_sets"), new top.skyeyefast.mchjong.config.YakuSets());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
            server -> {
                top.skyeyefast.mchjong.config.ServerPresets.tick(server);
                top.skyeyefast.mchjong.world.BotServiceClient.tick();
            });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            top.skyeyefast.mchjong.world.WorldSettings.of(server);
            top.skyeyefast.mchjong.stats.StatisticsServer.start(server);
            top.skyeyefast.mchjong.config.ServerPresets.load(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir());
            top.skyeyefast.mchjong.world.BotServiceClient.load(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir());
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(
            server -> {
                top.skyeyefast.mchjong.config.ServerPresets.stop();
                top.skyeyefast.mchjong.world.BotServiceClient.stop();
                top.skyeyefast.mchjong.stats.StatisticsServer.stop(server);
            });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            VariantListPayload.send(handler.player);
            top.skyeyefast.mchjong.config.ServerPresets.send(handler.player);
            top.skyeyefast.mchjong.advancement.MahjongAdvancements.playerLoggedIn(handler.player);
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("patchouli"))
                top.skyeyefast.mchjong.compat.patchouli.ManualGift.give(handler.player);
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
            top.skyeyefast.mchjong.config.ServerPresets.leave(handler.player));
        top.skyeyefast.mchjong.item.MahjongComponents.TYPES.forEach((name, type) ->
            Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, MahjongContent.id(name), type));
        top.skyeyefast.mchjong.advancement.MahjongAdvancements.register((name, trigger) ->
            Registry.register(BuiltInRegistries.TRIGGER_TYPES, MahjongContent.id(name), trigger));
        top.skyeyefast.mchjong.recipe.MahjongRecipes.SERIALIZERS.forEach((name, serializer) ->
            Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, MahjongContent.id(name), serializer));
        top.skyeyefast.mchjong.world.MahjongSounds.EVENTS.forEach((name, event) ->
            Registry.register(BuiltInRegistries.SOUND_EVENT, MahjongContent.id(name), event));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            top.skyeyefast.mchjong.world.TableCommands.register(dispatcher));
        Registry.register(BuiltInRegistries.BLOCK, MahjongContent.id("mahjong_table"), MahjongContent.TABLE);
        Registry.register(BuiltInRegistries.BLOCK, MahjongContent.id("automatic_mahjong_table"), MahjongContent.AUTO_TABLE);
        Registry.register(BuiltInRegistries.BLOCK, MahjongContent.id("table_space"), MahjongContent.SPACE);
        Registry.register(BuiltInRegistries.BLOCK, MahjongContent.id("mahjong_stool"), MahjongContent.STOOL);
        Registry.register(BuiltInRegistries.BLOCK, MahjongContent.id("match_monitor"), MahjongContent.MATCH_MONITOR);
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("mahjong_table"), MahjongContent.TABLE_ITEM);
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("automatic_mahjong_table"), MahjongContent.AUTO_TABLE_ITEM);
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("match_monitor"), MahjongContent.MATCH_MONITOR_ITEM);
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("mahjong_calculator"), MahjongContent.CALCULATOR);
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("scoring_chart"), MahjongContent.SCORING_CHART);
        MahjongContent.SUPPLIES.forEach((name, item) -> Registry.register(BuiltInRegistries.ITEM, MahjongContent.id(name), item));
        Registry.register(BuiltInRegistries.ITEM, MahjongContent.id("mahjong_stool"), MahjongContent.STOOL_ITEM);
        Registry.register(BuiltInRegistries.MENU, MahjongContent.id("mahjong_box"), MahjongContent.BOX_MENU);
        Registry.register(BuiltInRegistries.MENU, MahjongContent.id("mahjong_table"), MahjongContent.TABLE_MENU);
        Registry.register(BuiltInRegistries.MENU, MahjongContent.id("point_sticks"), MahjongContent.STICK_MENU);
        Registry.register(BuiltInRegistries.MENU, MahjongContent.id("match_monitor"), MahjongContent.MONITOR_MENU);
        MahjongContent.TABLE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MahjongContent.id("mahjong_table"),
            FabricBlockEntityTypeBuilder.create(MahjongTableBlockEntity::new, MahjongContent.TABLE, MahjongContent.AUTO_TABLE).build());
        MahjongContent.STOOL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MahjongContent.id("mahjong_stool"),
            FabricBlockEntityTypeBuilder.create(top.skyeyefast.mchjong.world.FurnitureBlockEntity::new, MahjongContent.STOOL).build());
        MahjongContent.MONITOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MahjongContent.id("match_monitor"),
            FabricBlockEntityTypeBuilder.create(top.skyeyefast.mchjong.world.MatchMonitorBlockEntity::new, MahjongContent.MATCH_MONITOR).build());
        MahjongContent.SEAT_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("seat"),
            EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).sized(0.3f, 0.1f)
                .clientTrackingRange(10).updateInterval(10)
                .build(ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, MahjongContent.id("seat"))));
        MahjongContent.THROWN_TILE = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("mahjong_tile"),
            EntityType.Builder.<ThrownMahjongTile>of(ThrownMahjongTile::new, MobCategory.MISC).sized(0.25f, 0.25f)
                .clientTrackingRange(4).updateInterval(10).build(ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, MahjongContent.id("mahjong_tile"))));
        MahjongContent.SCORING_CHART_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("scoring_chart"),
            EntityType.Builder.<top.skyeyefast.mchjong.world.ScoringChartEntity>of(
                top.skyeyefast.mchjong.world.ScoringChartEntity::new, MobCategory.MISC).sized(0.5f, 0.5f)
                .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE)
                .build(ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, MahjongContent.id("scoring_chart"))));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, MahjongContent.TAB_KEY, TAB);
        PayloadTypeRegistry.serverboundPlay().register(BotAdviceRequest.TYPE, BotAdviceRequest.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BotAdviceReply.TYPE, BotAdviceReply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(BotAdviceRequest.TYPE,
            (payload, context) -> context.server().execute(() -> BotAdviceNetworking.receive(context.player(), payload)));
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.TableRoomActionPayload.TYPE,
            top.skyeyefast.mchjong.network.TableRoomActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.TableActionPayload.TYPE,
            top.skyeyefast.mchjong.network.TableActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.FreePlayActionPayload.TYPE,
            top.skyeyefast.mchjong.network.FreePlayActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.NextHandPayload.TYPE,
            top.skyeyefast.mchjong.network.NextHandPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.TableVariantPayload.TYPE,
            top.skyeyefast.mchjong.network.TableVariantPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.VoiceChoicePayload.TYPE, top.skyeyefast.mchjong.network.VoiceChoicePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.VoiceChoicePayload.TYPE,
            (payload, context) -> context.server().execute(() -> payload.handle(context.player())));
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.VoiceAppearancePayload.TYPE, top.skyeyefast.mchjong.network.VoiceAppearancePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.MatchAutomationPayload.TYPE,
            top.skyeyefast.mchjong.network.MatchAutomationPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RiichiControlPayload.TYPE, RiichiControlPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.TableSessionControlPayload.TYPE,
            top.skyeyefast.mchjong.network.TableSessionControlPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.RiichiHandOrderPayload.TYPE,
            top.skyeyefast.mchjong.network.RiichiHandOrderPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TableSeatPayload.TYPE, TableSeatPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.BoxPrintPayload.TYPE, top.skyeyefast.mchjong.network.BoxPrintPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.BoxPrintPayload.TYPE,
            (payload, context) -> context.server().execute(() -> payload.handle(context.player())));
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.StickChoicePayload.TYPE, top.skyeyefast.mchjong.network.StickChoicePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.StickChoicePayload.TYPE,
            (payload, context) -> context.server().execute(() -> payload.handle(context.player())));
        PayloadTypeRegistry.serverboundPlay().register(TableRulesPayload.TYPE, TableRulesPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TableClockPayload.TYPE, TableClockPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.RiichiVisibilityPayload.TYPE, top.skyeyefast.mchjong.network.RiichiVisibilityPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.YakuSetsPayload.TYPE, top.skyeyefast.mchjong.network.YakuSetsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CalculatorOpenPayload.TYPE, CalculatorOpenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TableViewPayload.TYPE, TableViewPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VariantListPayload.TYPE, VariantListPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.ChunkedPayload.TYPE, top.skyeyefast.mchjong.network.ChunkedPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.PresetBundlePayload.TYPE, top.skyeyefast.mchjong.network.PresetBundlePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.PresetManifestPayload.TYPE, top.skyeyefast.mchjong.network.PresetManifestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(top.skyeyefast.mchjong.network.PresetRequestPayload.TYPE, top.skyeyefast.mchjong.network.PresetRequestPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetRequestPayload.TYPE,
            (payload, context) -> context.server().execute(() -> top.skyeyefast.mchjong.config.ServerPresets.request(context.player(), payload)));
        PayloadTypeRegistry.clientboundPlay().register(top.skyeyefast.mchjong.network.StickAppearancePayload.TYPE, top.skyeyefast.mchjong.network.StickAppearancePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableRoomActionPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableActionPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.FreePlayActionPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.NextHandPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableVariantPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.MatchAutomationPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(RiichiControlPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableSessionControlPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.RiichiHandOrderPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(TableSeatPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(TableRulesPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(TableClockPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.RiichiVisibilityPayload.TYPE,
            (payload, context) -> context.server().execute(() -> TableNetworking.receive(context.player(), payload)));
        LOGGER.info("Initializing {} for Fabric", MOD_ID);
    }
}
