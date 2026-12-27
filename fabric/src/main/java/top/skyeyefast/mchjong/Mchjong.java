package top.skyeyefast.mchjong;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.BotAdviceNetworking;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.FreePlayActionPayload;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableClockPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.network.VariantListPayload;
import top.skyeyefast.mchjong.variant.VariantModules;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;
import top.skyeyefast.mchjong.world.ThrownMahjongTile;

public class Mchjong implements ModInitializer {
    public static final String MOD_ID = "mchjong";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final CreativeModeTab TAB = FabricItemGroup.builder()
        .icon(() -> MahjongSupplies.tile(new TileData(Tile.RED, TileMaterial.BONE, false), 1))
        .title(Component.translatable("itemGroup.mchjong"))
        .displayItems((params, output) -> top.skyeyefast.mchjong.item.MahjongCatalog.entries().forEach(output::accept))
        .build();

    @Override
    public void onInitialize() {
        VariantModules.registerCommon();
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.SERVER_DATA)
            .registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                @Override public net.minecraft.resources.ResourceLocation getFabricId() { return MahjongContent.id("yaku_sets"); }
                @Override public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resources) {
                    new top.skyeyefast.mchjong.config.YakuSets().onResourceManagerReload(resources);
                }
            });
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
        top.skyeyefast.mchjong.advancement.MahjongAdvancements.register();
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
            BlockEntityType.Builder.of(MahjongTableBlockEntity::new, MahjongContent.TABLE, MahjongContent.AUTO_TABLE).build(null));
        MahjongContent.STOOL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MahjongContent.id("mahjong_stool"),
            BlockEntityType.Builder.of(top.skyeyefast.mchjong.world.FurnitureBlockEntity::new, MahjongContent.STOOL).build(null));
        MahjongContent.MONITOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MahjongContent.id("match_monitor"),
            BlockEntityType.Builder.of(top.skyeyefast.mchjong.world.MatchMonitorBlockEntity::new, MahjongContent.MATCH_MONITOR).build(null));
        MahjongContent.SEAT_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("seat"),
            EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).sized(0.3f, 0.1f)
                .clientTrackingRange(10).updateInterval(10).build("mchjong:seat"));
        MahjongContent.THROWN_TILE = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("mahjong_tile"),
            EntityType.Builder.<ThrownMahjongTile>of(ThrownMahjongTile::new, MobCategory.MISC).sized(0.25f, 0.25f)
                .clientTrackingRange(4).updateInterval(10).build("mchjong:mahjong_tile"));
        MahjongContent.SCORING_CHART_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, MahjongContent.id("scoring_chart"),
            EntityType.Builder.<top.skyeyefast.mchjong.world.ScoringChartEntity>of(
                top.skyeyefast.mchjong.world.ScoringChartEntity::new, MobCategory.MISC).sized(0.5f, 0.5f)
                .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build("mchjong:scoring_chart"));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, MahjongContent.TAB_KEY, TAB);
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.VoiceChoicePayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.VoiceChoicePayload.decode(buffer);
            server.execute(() -> payload.handle(player));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.BoxPrintPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.BoxPrintPayload.decode(buffer);
            server.execute(() -> payload.handle(player));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.StickChoicePayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.StickChoicePayload.decode(buffer);
            server.execute(() -> payload.handle(player));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableRoomActionPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.TableRoomActionPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.NextHandPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.NextHandPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableActionPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.TableActionPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(FreePlayActionPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = FreePlayActionPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableVariantPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.TableVariantPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.MatchAutomationPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.MatchAutomationPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(RiichiControlPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = RiichiControlPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.TableSessionControlPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.TableSessionControlPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.RiichiHandOrderPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.RiichiHandOrderPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(TableSeatPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = TableSeatPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(TableRulesPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = TableRulesPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.RiichiVisibilityPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = top.skyeyefast.mchjong.network.RiichiVisibilityPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(TableClockPayload.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = TableClockPayload.decode(buffer);
            server.execute(() -> TableNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(BotAdviceRequest.TYPE, (server, player, handler, buffer, sender) -> {
            var payload = BotAdviceRequest.decode(buffer);
            server.execute(() -> BotAdviceNetworking.receive(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(top.skyeyefast.mchjong.network.PresetRequestPayload.TYPE,
            (server, player, handler, buffer, sender) -> {
                var payload = top.skyeyefast.mchjong.network.PresetRequestPayload.decode(buffer);
                server.execute(() -> top.skyeyefast.mchjong.config.ServerPresets.request(player, payload));
            });
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("create"))
            top.skyeyefast.mchjong.compat.create.CreatePlatform.register();
        LOGGER.info("Initializing {} for Fabric", MOD_ID);
    }
}
