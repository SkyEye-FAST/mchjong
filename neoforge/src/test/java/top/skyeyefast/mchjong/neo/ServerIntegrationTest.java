package top.skyeyefast.mchjong.neo;

import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.RiichiTablePayloads;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.McrTablePayloads;
import top.skyeyefast.mchjong.network.SichuanTablePayloads;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import static org.junit.jupiter.api.Assertions.*;

/** Boots NeoForge and its datapacks; deliberately does not manipulate the provider's world. */
@ExtendWith(EphemeralTestServerProvider.class)
class ServerIntegrationTest {
    @Test void registriesAndRecipesLoadOnDedicatedServer(MinecraftServer server) {
        assertSame(MahjongContent.TABLE, BuiltInRegistries.BLOCK.getValue(MahjongContent.id("mahjong_table")));
        assertSame(MahjongContent.STOOL, BuiltInRegistries.BLOCK.getValue(MahjongContent.id("mahjong_stool")));
        assertSame(MahjongContent.TABLE_ITEM, BuiltInRegistries.ITEM.getValue(MahjongContent.id("mahjong_table")));
        assertSame(MahjongContent.TABLE_ENTITY, BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(MahjongContent.id("mahjong_table")));
        assertSame(MahjongContent.SEAT_ENTITY, BuiltInRegistries.ENTITY_TYPE.getValue(MahjongContent.id("seat")));
        top.skyeyefast.mchjong.world.MahjongSounds.EVENTS.forEach((name, sound) ->
            assertSame(sound, BuiltInRegistries.SOUND_EVENT.getValue(MahjongContent.id(name))));
        assertTrue(server.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, MahjongContent.id("mahjong_table"))).isPresent());
        assertTrue(server.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, MahjongContent.id("mahjong_stool_white"))).isPresent());
        var root = server.getCommands().suggestionBox().dumpReport().getAsJsonObject();
        var commands = root.getAsJsonObject("children").getAsJsonObject("mchjong").getAsJsonObject("children");
        for (String name : java.util.List.of("world", "table", "host", "clock", "invite", "accept", "decline", "replays", "replay"))
            assertNotNull(commands.get(name), "Missing command: " + name);
        var table = commands.getAsJsonObject("table").getAsJsonObject("children");
        assertNotNull(table.getAsJsonObject("close").getAsJsonObject("children").get("pos"));
        assertNotNull(table.getAsJsonObject("kick").getAsJsonObject("children").get("player"));
    }

    @Test void lobbyEquipmentRequiresMembershipEvenWithoutASeatedViewer(MinecraftServer server) {
        var game = new RiichiSession(UUID.randomUUID(), RiichiPreset.MAHJONG_SOUL_4, 1893);
        UUID host = new UUID(6, 0), guest = new UUID(6, 1), outsider = new UUID(6, 2);
        assertTrue(game.join(host, "Host", 0));
        assertTrue(game.join(guest, "Guest", 1));
        CompoundTag saved = new CompoundTag();
        saved.putByteArray("session", top.skyeyefast.mchjong.engine.TableSessionCodec.save(game).getBytes(StandardCharsets.UTF_8));
        var table = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        // Restoring the session retains membership without restoring seated presence.
        assertTrue(table.equipmentEditable());
        assertTrue(table.equipmentMember(host));
        assertTrue(table.equipmentMember(guest));
        assertFalse(table.equipmentMember(outsider));
        var empty = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        assertTrue(empty.equipmentMember(outsider));
    }

    static RiichiSession startedGame() {
        RiichiSession game = new RiichiSession(UUID.randomUUID(),
            RiichiPreset.MAHJONG_SOUL_4.config().with(top.skyeyefast.mchjong.engine.RiichiRuleOption.RED_FIVES, 0), 1892);
        for (int seat = 0; seat < 4; seat++) {
            UUID id = new UUID(5, seat);
            game.join(id, "Player " + seat, seat);
        }
        var host = new UUID(5, 0);
        var lobby = game.roomView(host);
        int begin = java.util.stream.IntStream.range(0, lobby.actions().size())
            .filter(i -> lobby.actions().get(i).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.BEGIN_SEATING).findFirst().orElseThrow();
        assertTrue(game.actRoom(host, lobby.tableId(), lobby.incarnation(), lobby.decision(), begin));
        for (int seat = 0; seat < 4; seat++) {
            UUID id = new UUID(5, seat);
            assertTrue(game.join(id, "Player " + seat, game.seatOf(id)));
            var view = game.roomView(id);
            int ready = -1;
            for (int i = 0; i < view.actions().size(); i++)
                if (view.actions().get(i).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.READY) ready = i;
            assertTrue(game.actRoom(id, view.tableId(), view.incarnation(), view.decision(), ready));
        }
        game.validate();
        return game;
    }

    @Test void privateSavedHandsNeverEnterAChunkUpdate(MinecraftServer server) {
        RiichiSession game = startedGame();
        CompoundTag saved = new CompoundTag();
        saved.putByteArray("session", top.skyeyefast.mchjong.engine.TableSessionCodec.save(game).getBytes(StandardCharsets.UTF_8));
        MahjongTableBlockEntity table = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        var box = top.skyeyefast.mchjong.item.MahjongSupplies.completeBox(
            top.skyeyefast.mchjong.item.TileMaterial.GLASS, net.minecraft.world.item.DyeColor.PURPLE);
        box = top.skyeyefast.mchjong.item.MahjongSupplies.engrave(box, top.skyeyefast.mchjong.item.TileFacePreset.KANTO);
        table.equipment().boxes().setItem(0, box.copy());
        var cloth = new net.minecraft.world.item.ItemStack(MahjongContent.CLOTH_ITEM);
        cloth.set(net.minecraft.core.component.DataComponents.BASE_COLOR, net.minecraft.world.item.DyeColor.LIME);
        table.equipment().installCloth(cloth);
        CompoundTag restored = table.saveWithoutMetadata(server.registryAccess());
        assertTrue(restored.contains("session"));
        assertTrue(restored.contains("boxes"));
        assertTrue(restored.contains("cloth"));
        RiichiSession copy = (RiichiSession) top.skyeyefast.mchjong.engine.TableSessionCodec.restore(
            new String(restored.getByteArray("session").orElseThrow(), StandardCharsets.UTF_8));
        assertEquals(game.view(null).seats(), copy.view(null).seats());
        assertEquals(game.view(null).wall(), copy.view(null).wall());
        CompoundTag appearance = table.getUpdateTag(server.registryAccess());
        assertEquals(java.util.Set.of("wood", "color", "electronic_scorer", "manual_payments", "cloth_color", "tile_material", "tile_back", "tile_preset", "tile_back_preset"), appearance.keySet());
        assertEquals("glass", appearance.getString("tile_material").orElseThrow());
        assertEquals("mchjong:kanto", appearance.getString("tile_preset").orElseThrow());
        assertEquals("mchjong:default", appearance.getString("tile_back_preset").orElseThrow());
        table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), appearance));
        CompoundTag afterPublicUpdate = table.saveWithoutMetadata(server.registryAccess());
        assertArrayEquals(restored.getByteArray("session").orElseThrow(), afterPublicUpdate.getByteArray("session").orElseThrow());
        assertTrue(net.minecraft.world.item.ItemStack.matches(box, table.equipment().boxes().getItem(0)));
        // The ephemeral server provides registries but no loaded level; inspect the update tag directly.
        var loaded = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        loaded.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), restored));
        assertTrue(net.minecraft.world.item.ItemStack.matches(box, loaded.equipment().boxes().getItem(0)));
        assertEquals(appearance, loaded.getUpdateTag(server.registryAccess()));
        assertEquals(top.skyeyefast.mchjong.item.TileFacePreset.KANTO, loaded.equipment().preset());
        var empty = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        loaded.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), empty.saveWithoutMetadata(server.registryAccess())));
        assertFalse(loaded.saveWithoutMetadata(server.registryAccess()).contains("session"));
        assertTrue(loaded.equipment().boxes().isEmpty());
    }

    @Test void actualMinecraftCodecsRoundTripOnlyDeclaredPayloads(MinecraftServer server) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
        try {
            var request = new TableActionPayload(new BlockPos(-5, 72, 9), UUID.randomUUID(), UUID.randomUUID(), 17, 3);
            TableActionPayload.CODEC.encode(buffer, request);
            assertEquals(request, TableActionPayload.CODEC.decode(buffer));
            var seatRequest = new top.skyeyefast.mchjong.network.TableSeatPayload(request.pos(), request.tableId());
            top.skyeyefast.mchjong.network.TableSeatPayload.CODEC.encode(buffer, seatRequest);
            assertEquals(seatRequest, top.skyeyefast.mchjong.network.TableSeatPayload.CODEC.decode(buffer));
            var handOrder = new top.skyeyefast.mchjong.network.RiichiHandOrderPayload(
                request.pos(), request.tableId(), request.decision(), 13, 27, true);
            top.skyeyefast.mchjong.network.RiichiHandOrderPayload.CODEC.encode(buffer, handOrder);
            assertEquals(handOrder, top.skyeyefast.mchjong.network.RiichiHandOrderPayload.CODEC.decode(buffer));
            for (var operation : RiichiControlPayload.Operation.values()) for (boolean enabled : new boolean[]{false, true}) {
                var control = new RiichiControlPayload(new BlockPos(-6, 70, 20), UUID.randomUUID(), operation, Long.MAX_VALUE, enabled);
                RiichiControlPayload.CODEC.encode(buffer, control);
                assertEquals(control, RiichiControlPayload.CODEC.decode(buffer));
            }
            for (var option : top.skyeyefast.mchjong.engine.MatchAutomation.Option.values()) for (boolean enabled : new boolean[]{false, true}) {
                var control = new top.skyeyefast.mchjong.network.MatchAutomationPayload(request.pos(), request.tableId(),
                    UUID.randomUUID(), Long.MAX_VALUE, option, enabled);
                top.skyeyefast.mchjong.network.MatchAutomationPayload.CODEC.encode(buffer, control);
                assertEquals(control, top.skyeyefast.mchjong.network.MatchAutomationPayload.CODEC.decode(buffer));
            }
            for (var operation : top.skyeyefast.mchjong.network.TableSessionControlPayload.Operation.values()) {
                var control = new top.skyeyefast.mchjong.network.TableSessionControlPayload(
                    request.pos(), request.tableId(), operation, 23, true);
                top.skyeyefast.mchjong.network.TableSessionControlPayload.CODEC.encode(buffer, control);
                assertEquals(control, top.skyeyefast.mchjong.network.TableSessionControlPayload.CODEC.decode(buffer));
            }
            for (boolean maximum : new boolean[]{false, true}) {
                var rules = RiichiPreset.WRC.config();
                for (var option : top.skyeyefast.mchjong.engine.RiichiRuleOption.values())
                    rules = rules.with(option, maximum ? option.max() : option.min());
                var proposal = new TableRulesPayload(request.pos(), request.tableId(), request.incarnation(),
                    Long.MAX_VALUE, new RiichiTablePayloads.Rules(rules));
                TableRulesPayload.CODEC.encode(buffer, proposal);
                assertEquals(proposal, TableRulesPayload.CODEC.decode(buffer));
            }
            RiichiSession game = startedGame();
            var body = new RiichiTablePayloads.View(TableNetworking.JSON.toJson(game.view(null)), 63,
                game.roomSettings(),
                new top.skyeyefast.mchjong.world.BotServiceState(null, java.util.Arrays.asList(null, null, null, null), false, false));
            var payload = new TableViewPayload(BlockPos.ZERO, game.roomView(null),
                new top.skyeyefast.mchjong.item.DeckAdmission.Appearance(top.skyeyefast.mchjong.item.TileMaterial.BONE,
                    net.minecraft.world.item.DyeColor.BLUE, top.skyeyefast.mchjong.item.TileFacePreset.KANTO,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("mchjong", "default")),
                net.minecraft.world.item.DyeColor.GREEN, false, true, false,
                top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT, body);
            TableViewPayload.CODEC.encode(buffer, payload);
            assertEquals(payload, TableViewPayload.CODEC.decode(buffer));
            RiichiView decoded = TableNetworking.JSON.fromJson(body.view(), RiichiView.class);
            assertTrue(decoded.actions().isEmpty());
            assertTrue(decoded.seats().stream().flatMap(seat -> seat.hand().stream()).allMatch(tile -> tile == -1));
            assertFalse(body.view().contains("\"seed\""));
            var choice = new top.skyeyefast.mchjong.network.TableVariantPayload(request.pos(), request.tableId(), UUID.randomUUID(), 17,
                top.skyeyefast.mchjong.engine.MahjongVariant.MCR);
            top.skyeyefast.mchjong.network.TableVariantPayload.CODEC.encode(buffer, choice);
            assertEquals(choice, top.skyeyefast.mchjong.network.TableVariantPayload.CODEC.decode(buffer));
            var action = new top.skyeyefast.mchjong.network.TableActionPayload(request.pos(), request.tableId(), UUID.randomUUID(), 9, 2);
            top.skyeyefast.mchjong.network.TableActionPayload.CODEC.encode(buffer, action);
            assertEquals(action, top.skyeyefast.mchjong.network.TableActionPayload.CODEC.decode(buffer));
            assertThrows(IllegalArgumentException.class, () -> new top.skyeyefast.mchjong.network.TableActionPayload(
                request.pos(), request.tableId(), UUID.randomUUID(), 9, -1));
            var roomAction = new top.skyeyefast.mchjong.network.TableRoomActionPayload(request.pos(), request.tableId(),
                UUID.randomUUID(), 9, 2);
            top.skyeyefast.mchjong.network.TableRoomActionPayload.CODEC.encode(buffer, roomAction);
            assertEquals(roomAction, top.skyeyefast.mchjong.network.TableRoomActionPayload.CODEC.decode(buffer));
            for (boolean presented : new boolean[] {false, true}) {
                var lifecycle = new top.skyeyefast.mchjong.network.NextHandPayload(request.pos(), request.tableId(),
                    UUID.randomUUID(), 9, presented);
                top.skyeyefast.mchjong.network.NextHandPayload.CODEC.encode(buffer, lifecycle);
                assertEquals(lifecycle, top.skyeyefast.mchjong.network.NextHandPayload.CODEC.decode(buffer));
            }
            var sichuanRoom = new top.skyeyefast.mchjong.engine.SichuanSession(request.tableId(), 7);
            var sichuanView = new TableViewPayload(request.pos(), sichuanRoom.roomView(null),
                new top.skyeyefast.mchjong.item.DeckAdmission.Appearance(top.skyeyefast.mchjong.item.TileMaterial.BONE,
                    net.minecraft.world.item.DyeColor.BLUE, top.skyeyefast.mchjong.item.TileFacePreset.SICHUAN,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("mchjong", "default")),
                net.minecraft.world.item.DyeColor.CYAN, true, true, false, top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT,
                new SichuanTablePayloads.View("", sichuanRoom.roomSettings()));
            TableViewPayload.CODEC.encode(buffer, sichuanView);
            assertEquals(sichuanView, TableViewPayload.CODEC.decode(buffer));
            for (boolean maximum : new boolean[]{false, true}) {
                var rules = top.skyeyefast.mchjong.engine.SichuanPreset.SBR_2025.config();
                for (var option : top.skyeyefast.mchjong.engine.SichuanRuleOption.values())
                    rules = option.with(rules, maximum ? option.max() : option.min());
                var proposal = new TableRulesPayload(request.pos(), request.tableId(),
                    sichuanRoom.incarnation(), Long.MAX_VALUE, new SichuanTablePayloads.Rules(rules));
                TableRulesPayload.CODEC.encode(buffer, proposal);
                assertEquals(proposal, TableRulesPayload.CODEC.decode(buffer));
                var customView = new TableViewPayload(request.pos(), sichuanRoom.roomView(null),
                    null, net.minecraft.world.item.DyeColor.CYAN, false, false, false, top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT,
                    new SichuanTablePayloads.View("", new top.skyeyefast.mchjong.engine.SichuanRoomSettings(rules,
                        new top.skyeyefast.mchjong.engine.TimeControl(0, 1), false)));
                TableViewPayload.CODEC.encode(buffer, customView);
                assertEquals(customView, TableViewPayload.CODEC.decode(buffer));
            }
            assertThrows(IllegalArgumentException.class, () -> new TableRulesPayload(
                request.pos(), request.tableId(), sichuanRoom.incarnation(), 0, new SichuanTablePayloads.Rules(sichuanRoom.rules())));
            for (var option : top.skyeyefast.mchjong.engine.SichuanRuleOption.values()) {
                if (option.toggle()) continue;
                for (int invalid : new int[]{option.min() - 1, option.max() + 1}) {
                    buffer.clear();
                    buffer.writeBlockPos(request.pos()); buffer.writeUUID(request.tableId()); buffer.writeUUID(sichuanRoom.incarnation());
                    buffer.writeVarLong(1);
                    buffer.writeUtf(sichuanRoom.variant().name(), 64);
                    var rules = sichuanRoom.rules();
                    for (var field : top.skyeyefast.mchjong.engine.SichuanRuleOption.values()) {
                        if (field.toggle()) buffer.writeBoolean(field.get(rules) != 0);
                        else buffer.writeVarInt(field == option ? invalid : field.get(rules));
                    }
                    assertThrows(IllegalArgumentException.class, () -> TableRulesPayload.CODEC.decode(buffer));
                }
            }
            buffer.clear();
            var roster = java.util.stream.IntStream.range(0, 4).mapToObj(seat ->
                new top.skyeyefast.mchjong.engine.TableParticipant(UUID.randomUUID(), "Player " + seat)).toList();
            var session = top.skyeyefast.mchjong.engine.McrSession.start(request.tableId(), roster, 7,
                top.skyeyefast.mchjong.engine.Tile.standard144Set());
            var spectator = session.view(UUID.randomUUID());
            var mcrBody = new McrTablePayloads.View(top.skyeyefast.mchjong.engine.McrCodec.encodeSessionView(spectator), session.timeControl());
            var mcrView = new TableViewPayload(request.pos(), session.roomView(UUID.randomUUID()),
                new top.skyeyefast.mchjong.item.DeckAdmission.Appearance(top.skyeyefast.mchjong.item.TileMaterial.BONE,
                    net.minecraft.world.item.DyeColor.BLUE, top.skyeyefast.mchjong.item.TileFacePreset.KANSAI,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("mchjong", "default")),
                net.minecraft.world.item.DyeColor.CYAN, true, false, false, top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT, mcrBody);
            TableViewPayload.CODEC.encode(buffer, mcrView);
            assertEquals(mcrView, TableViewPayload.CODEC.decode(buffer));
            assertTrue(top.skyeyefast.mchjong.engine.McrCodec.decodeSessionView(mcrBody.view()).game().actions().isEmpty());
            assertFalse(mcrBody.view().contains("seed"));
            for (var chunk : top.skyeyefast.mchjong.network.ChunkedPayload.split(
                    top.skyeyefast.mchjong.network.ChunkedPayload.Kind.REPLAY_MATCH, "牌譜🀄".repeat(10_000))) {
                top.skyeyefast.mchjong.network.ChunkedPayload.CODEC.encode(buffer, chunk);
                assertEquals(chunk, top.skyeyefast.mchjong.network.ChunkedPayload.CODEC.decode(buffer));
            }
            var freePlayRoom = new top.skyeyefast.mchjong.engine.FreePlaySession(request.tableId(), 11);
            var freePlayView = new TableViewPayload(request.pos(), freePlayRoom.roomView(null),
                null, net.minecraft.world.item.DyeColor.GREEN, false, false, false,
                top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT,
                top.skyeyefast.mchjong.network.TablePayloadVariants.project(freePlayRoom,
                    new top.skyeyefast.mchjong.network.TablePayloadVariants.Projection(
                        null, top.skyeyefast.mchjong.engine.SpectatorHandVisibility.HIDDEN, 0, null)));
            TableViewPayload.CODEC.encode(buffer, freePlayView);
            var decodedFreePlayView = TableViewPayload.CODEC.decode(buffer);
            assertEquals(freePlayView, decodedFreePlayView);
            assertEquals(top.skyeyefast.mchjong.engine.PaymentMedium.POINT_STICKS, decodedFreePlayView.room().paymentMedium());
            var freePlayRules = new TableRulesPayload(request.pos(), request.tableId(), freePlayRoom.incarnation(), 1,
                new top.skyeyefast.mchjong.network.FreePlayTablePayloads.Rules("taiwan/pocket_common"));
            TableRulesPayload.CODEC.encode(buffer, freePlayRules);
            assertEquals(freePlayRules, TableRulesPayload.CODEC.decode(buffer));
            var freePlayAction = new top.skyeyefast.mchjong.network.FreePlayActionPayload(request.pos(), request.tableId(),
                freePlayRoom.incarnation(), 7L, top.skyeyefast.mchjong.engine.FreePlayAction.Type.MELD, java.util.List.of(1, 2, 3, 4));
            top.skyeyefast.mchjong.network.FreePlayActionPayload.CODEC.encode(buffer, freePlayAction);
            assertEquals(freePlayAction, top.skyeyefast.mchjong.network.FreePlayActionPayload.CODEC.decode(buffer));
            assertThrows(IllegalArgumentException.class, () -> new top.skyeyefast.mchjong.network.FreePlayActionPayload(
                request.pos(), request.tableId(), freePlayRoom.incarnation(), 0L,
                top.skyeyefast.mchjong.engine.FreePlayAction.Type.MELD, java.util.List.of(1, 2, 3, 4, 5)));
            buffer.clear();
            buffer.writeBlockPos(request.pos()); buffer.writeUUID(request.tableId()); buffer.writeUUID(freePlayRoom.incarnation());
            buffer.writeVarLong(0L); buffer.writeVarInt(999); buffer.writeVarInt(0);
            assertThrows(IllegalArgumentException.class, () -> top.skyeyefast.mchjong.network.FreePlayActionPayload.CODEC.decode(buffer));
            buffer.clear();
            buffer.writeBlockPos(request.pos()); buffer.writeUUID(request.tableId()); buffer.writeUUID(freePlayRoom.incarnation());
            buffer.writeVarLong(0L); buffer.writeVarInt(top.skyeyefast.mchjong.engine.FreePlayAction.Type.MELD.ordinal());
            buffer.writeVarInt(5); for (int i = 0; i < 5; i++) buffer.writeVarInt(i);
            assertThrows(IllegalArgumentException.class, () -> top.skyeyefast.mchjong.network.FreePlayActionPayload.CODEC.decode(buffer));
            buffer.clear();
            var variantNames = top.skyeyefast.mchjong.engine.MahjongVariant.values().stream()
                .map(top.skyeyefast.mchjong.engine.MahjongVariant::name).toList();
            assertEquals("FREE_PLAY", variantNames.getLast());
            var variantList = new top.skyeyefast.mchjong.network.VariantListPayload(variantNames);
            top.skyeyefast.mchjong.network.VariantListPayload.CODEC.encode(buffer, variantList);
            assertEquals(variantList, top.skyeyefast.mchjong.network.VariantListPayload.CODEC.decode(buffer));
        } finally { buffer.release(); }
    }

    @Test void mcrSessionSurvivesPrivateTableSaveAndPublicAppearanceUpdate(MinecraftServer server) {
        UUID tableId = UUID.randomUUID();
        var source = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        source.equipment().boxes().setItem(0, top.skyeyefast.mchjong.item.MahjongSupplies.stockedBox(
            top.skyeyefast.mchjong.engine.RedFives.NONE));
        source.equipment().installCloth(new net.minecraft.world.item.ItemStack(MahjongContent.CLOTH_ITEM));
        var roster = java.util.stream.IntStream.range(0, 4).mapToObj(seat ->
            new top.skyeyefast.mchjong.engine.TableParticipant(UUID.randomUUID(), "Player " + seat)).toList();
        var session = top.skyeyefast.mchjong.engine.McrSession.start(tableId, roster, 7,
            source.equipment().stock(new top.skyeyefast.mchjong.engine.McrSession(tableId, 7)).tiles());
        var privateTag = source.saveWithoutMetadata(server.registryAccess());
        privateTag.putByteArray("session", top.skyeyefast.mchjong.engine.TableSessionCodec.save(session).getBytes(StandardCharsets.UTF_8));
        var table = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), privateTag));
        var saved = table.saveWithoutMetadata(server.registryAccess());
        assertEquals(top.skyeyefast.mchjong.engine.MahjongVariant.MCR,
            top.skyeyefast.mchjong.engine.TableSessionCodec.restore(new String(saved.getByteArray("session").orElseThrow(), StandardCharsets.UTF_8)).variant());
        assertFalse(java.util.Arrays.equals(privateTag.getByteArray("session").orElseThrow(), saved.getByteArray("session").orElseThrow()));
        assertEquals(144, table.equipment().stock(session).tiles().size());
        var appearance = table.getUpdateTag(server.registryAccess());
        assertFalse(appearance.contains("session"));
        table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), appearance));
        assertArrayEquals(saved.getByteArray("session").orElseThrow(), table.saveWithoutMetadata(server.registryAccess()).getByteArray("session").orElseThrow());
    }

    @Test void freePlayEquipmentAndCommands(MinecraftServer server) {
        var commands = server.getCommands().suggestionBox().dumpReport().getAsJsonObject()
            .getAsJsonObject("children").getAsJsonObject("mchjong").getAsJsonObject("children");
        assertNull(commands.getAsJsonObject("leaderboard").getAsJsonObject("children").get("free_play"));
        var sanma = top.skyeyefast.mchjong.engine.VariantDefinitions.freePlayProfile("riichi/mahjong_soul_3").orElseThrow();
        var session = new top.skyeyefast.mchjong.engine.FreePlaySession(UUID.randomUUID(), 17L, sanma);
        var auto = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        auto.equipment().installCloth(new net.minecraft.world.item.ItemStack(MahjongContent.CLOTH_ITEM));
        auto.equipment().boxes().setItem(0, top.skyeyefast.mchjong.item.MahjongSupplies.stockedBox(
            top.skyeyefast.mchjong.engine.RedFives.THREE));
        assertFalse(auto.equipment().manualPayments());
        auto.equipment().selectSession(session);
        assertTrue(auto.manualPayments());
        var missingSupplies = auto.equipment().prepareSummary(session, true).problems();
        assertTrue(missingSupplies.contains(top.skyeyefast.mchjong.engine.PreparationProblem.POINT_STICKS)
            || missingSupplies.contains(top.skyeyefast.mchjong.engine.PreparationProblem.BUST_STICKS));
        // Stock 3 seats with 35,000 points + reserve stick each.
        var kit = sanma.medium().startingKit(sanma.startingBalance(), true);
        for (int seat = 0; seat < 3; seat++) {
            int slot = 0;
            for (var entry : kit.entrySet()) {
                var stack = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, entry.getValue());
                stack.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, entry.getKey());
                auto.equipment().drawer(seat).setItem(entry.getKey() < 0 ? top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT : slot++, stack);
            }
        }
        assertTrue(auto.equipment().prepareSummary(session, true).problems().isEmpty());
        assertTrue(auto.equipment().prepareMatch(true));
        assertEquals(35000, auto.equipment().drawerPoints(0));
        // Returning a carried stack must refill the owner's drawer before spilling, and never spill into unused seat 3.
        int thousandSlot = -1;
        for (int s = 0; s < top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT; s++) {
            if (auto.equipment().drawer(0).getItem(s).getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) == 1000) {
                thousandSlot = s;
                break;
            }
        }
        assertTrue(thousandSlot >= 0);
        var picked = auto.equipment().drawer(0).removeItemNoUpdate(thousandSlot);
        auto.equipment().returnSticks(picked, 0, false);
        assertEquals(35000, auto.equipment().drawerPoints(0));
        assertEquals(35000, auto.equipment().drawerPoints(1));
        var bust = auto.equipment().drawer(0).removeItemNoUpdate(top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT);
        auto.equipment().returnSticks(bust, 0, true);
        assertEquals(35000, auto.equipment().drawerPoints(0));
        assertFalse(auto.equipment().drawer(0).getItem(top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT).isEmpty());
        auto.equipment().returnSticks(auto.equipment().drawer(0).getItem(top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT).copy(), 0, false);
        assertEquals(25000, auto.equipment().drawerPoints(0));
        for (int s = 0; s < top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT; s++) {
            if (auto.equipment().drawer(0).getItem(s).getOrDefault(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 0) == -10000) {
                auto.equipment().drawer(0).removeItemNoUpdate(s);
            }
        }
        var unusedMatch = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, 1);
        unusedMatch.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 1000);
        auto.equipment().drawer(3).setItem(0, unusedMatch);
        for (int s = 0; s < top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT; s++) {
            var full = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, 64);
            full.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 100);
            auto.equipment().drawer(2).setItem(s, full);
        }
        var spilled = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, 1);
        spilled.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 1000);
        auto.equipment().returnSticks(spilled, 2, false);
        assertEquals(1000, auto.equipment().drawerPoints(3));
        assertEquals(36000, auto.equipment().drawerPoints(0));
        var fromUnused = auto.equipment().drawer(3).removeItemNoUpdate(0);
        auto.equipment().returnSticks(fromUnused, 3, false);
        assertEquals(1000, auto.equipment().drawerPoints(3));
        // Sticks split over every slot are joined again to take back a held stack.
        var hundred = auto.equipment().drawer(2).getItem(0).copyWithCount(1);
        var contents = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (int side = 0; side < 4; side++) for (int s = 0; s < top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT; s++) {
            contents.add(auto.equipment().drawer(side).getItem(s).copy());
            auto.equipment().drawer(side).setItem(s, hundred.copy());
        }
        var held = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, 3);
        held.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 1000);
        auto.equipment().returnSticks(held, 0, false);
        assertTrue(held.isEmpty());
        assertEquals(3000 + top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT * 100, auto.equipment().drawerPoints(0));
        for (int side = 0; side < 4; side++) for (int s = 0; s < top.skyeyefast.mchjong.world.TableEquipment.BUST_SLOT; s++)
            auto.equipment().drawer(side).setItem(s, contents.removeFirst());
        var deposit = new net.minecraft.world.item.ItemStack(MahjongContent.POINT_STICK, 2);
        deposit.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 1000);
        auto.equipment().centre().setItem(0, deposit);
        assertEquals(2, auto.equipment().centreSticks());
        var saved = auto.saveWithoutMetadata(server.registryAccess());
        assertTrue(saved.contains("riichi_pot"));
        var reloaded = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
        reloaded.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        assertEquals(2, reloaded.equipment().centreSticks());
        auto.equipment().endMatch();
        assertEquals(0, auto.equipment().centreSticks());
        assertEquals(35000, auto.equipment().drawerPoints(0));
        // Taiwanese profile on an ordinary table requires 3 dice (2 dice is enough for MCR but not Taiwan).
        var taiwan = top.skyeyefast.mchjong.engine.VariantDefinitions.freePlayProfile("taiwan/pocket_common").orElseThrow();
        var taiwanSession = new top.skyeyefast.mchjong.engine.FreePlaySession(UUID.randomUUID(), 19L, taiwan);
        var mcr = top.skyeyefast.mchjong.engine.VariantDefinitions.freePlayProfile("mcr/standard").orElseThrow();
        var mcrSession = new top.skyeyefast.mchjong.engine.FreePlaySession(UUID.randomUUID(), 20L, mcr);
        var ordinary = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.TABLE.defaultBlockState());
        ordinary.equipment().installCloth(new net.minecraft.world.item.ItemStack(MahjongContent.CLOTH_ITEM));
        var twoDiceBox = new net.minecraft.world.item.ItemStack(MahjongContent.BOX_ITEM);
        var twoDiceContents = new java.util.ArrayList<>(top.skyeyefast.mchjong.item.MahjongSupplies.contents(
            top.skyeyefast.mchjong.item.MahjongSupplies.stockedBox(top.skyeyefast.mchjong.engine.RedFives.NONE)));
        twoDiceContents.set(top.skyeyefast.mchjong.item.MahjongSupplies.DICE_SLOT, new net.minecraft.world.item.ItemStack(MahjongContent.DICE, 2));
        top.skyeyefast.mchjong.item.MahjongSupplies.setContents(twoDiceBox, twoDiceContents);
        ordinary.equipment().boxes().setItem(0, twoDiceBox);
        assertTrue(ordinary.equipment().prepareSummary(taiwanSession, false).problems()
            .contains(top.skyeyefast.mchjong.engine.PreparationProblem.DICE));
        assertFalse(ordinary.equipment().prepareSummary(mcrSession, false).problems()
            .contains(top.skyeyefast.mchjong.engine.PreparationProblem.DICE));
    }
}
