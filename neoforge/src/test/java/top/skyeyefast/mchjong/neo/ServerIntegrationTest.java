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
import top.skyeyefast.mchjong.network.RiichiActionPayload;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.RiichiViewPayload;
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

    private static RiichiSession startedGame() {
        RiichiSession game = new RiichiSession(UUID.randomUUID(), RiichiPreset.MAHJONG_SOUL_4, 1892);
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
        assertEquals(java.util.Set.of("wood", "color", "cloth_color", "tile_material", "tile_back", "tile_preset", "tile_back_preset"), appearance.keySet());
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
            var request = new RiichiActionPayload(new BlockPos(-5, 72, 9), UUID.randomUUID(), 17, 3);
            RiichiActionPayload.CODEC.encode(buffer, request);
            assertEquals(request, RiichiActionPayload.CODEC.decode(buffer));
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
                var proposal = new top.skyeyefast.mchjong.network.RiichiRulesPayload(request.pos(), request.tableId(), Long.MAX_VALUE, rules);
                top.skyeyefast.mchjong.network.RiichiRulesPayload.CODEC.encode(buffer, proposal);
                assertEquals(proposal, top.skyeyefast.mchjong.network.RiichiRulesPayload.CODEC.decode(buffer));
            }
            RiichiSession game = startedGame();
            var payload = new RiichiViewPayload(BlockPos.ZERO, TableNetworking.JSON.toJson(game.view(null)), false, true, false, 63,
                game.roomView(null), game.roomSettings(),
                new top.skyeyefast.mchjong.world.BotServiceState(null, java.util.Arrays.asList(null, null, null, null), false, false),
                top.skyeyefast.mchjong.world.WorldSettings.Policy.DEFAULT, top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI);
            RiichiViewPayload.CODEC.encode(buffer, payload);
            assertEquals(payload, RiichiViewPayload.CODEC.decode(buffer));
            RiichiView decoded = TableNetworking.JSON.fromJson(payload.view(), RiichiView.class);
            assertTrue(decoded.actions().isEmpty());
            assertTrue(decoded.seats().stream().flatMap(seat -> seat.hand().stream()).allMatch(tile -> tile == -1));
            assertFalse(payload.view().contains("\"seed\""));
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
}
