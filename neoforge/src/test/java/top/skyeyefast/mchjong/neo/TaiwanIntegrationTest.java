package top.skyeyefast.mchjong.neo;

import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.item.*;
import top.skyeyefast.mchjong.network.*;
import top.skyeyefast.mchjong.world.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class TaiwanIntegrationTest {
    @Test void separateCasesRequireCompleteUniformNativeStockForEachPreset() {
        var complete = MahjongSupplies.stockedBox(RedFives.NONE); var original = complete.copy();
        var contents = MahjongSupplies.contents(complete);
        for (int i = 0; i < MahjongSupplies.TILE_SLOTS; i++) if (!contents.get(i).isEmpty() && MahjongSupplies.tile(contents.get(i)).face() >= 34) contents.set(i, ItemStack.EMPTY);
        var ordinary = complete.copy(); MahjongSupplies.setContents(ordinary, contents);
        var equipment = new TableEquipment(() -> {}, () -> false); equipment.boxes().setItem(0, ordinary);
        var southern = new TaiwanSession(UUID.randomUUID(), 1, TaiwanPreset.SOUTHERN_COMMON.rules());
        var pocket = new TaiwanSession(UUID.randomUUID(), 1, TaiwanPreset.POCKET_COMMON.rules());
        assertEquals(136, equipment.stock(southern).tiles().size());
        assertNull(equipment.stock(pocket));
        var flowers = MahjongSupplies.contents(complete);
        for (int i = 0; i < MahjongSupplies.TILE_SLOTS; i++) if (!flowers.get(i).isEmpty() && MahjongSupplies.tile(flowers.get(i)).face() < 34) flowers.set(i, ItemStack.EMPTY);
        var flowerBox = complete.copy(); MahjongSupplies.setContents(flowerBox, flowers); equipment.boxes().setItem(1, flowerBox);
        assertNull(equipment.stock(pocket), "Cases cannot pool their tiles");
        equipment.boxes().setItem(1, complete);
        assertEquals(144, equipment.stock(pocket).tiles().size());
        assertTrue(ItemStack.matches(original, complete));
        assertNull(ChineseDeck.select(MahjongSupplies.stockedBox(RedFives.THREE), ChineseDeck.Composition.WITHOUT_FLOWERS));
        var mismatched = MahjongSupplies.contents(complete); mismatched.get(0).set(DataComponents.BASE_COLOR, DyeColor.RED);
        var different = complete.copy(); MahjongSupplies.setContents(different, mismatched);
        assertNull(ChineseDeck.select(different, ChineseDeck.Composition.WITH_FLOWERS)); assertNull(ChineseDeck.select(different, ChineseDeck.Composition.WITHOUT_FLOWERS));
        var deck = ChineseDeck.select(complete, ChineseDeck.Composition.WITH_FLOWERS);
        for (var flower : FlowerTile.values()) assertEquals(34 + flower.ordinal(), deck.tile(flower.id()).face());
    }

    @Test void registeredPayloadsAndPrivateNbtRoundTripWithoutPublishingHands(MinecraftServer server) {
        UUID id = UUID.randomUUID(), incarnation = UUID.randomUUID();
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
        try {
            var clock = new TableClockPayload(BlockPos.ZERO, id, incarnation, 9, MahjongVariant.TAIWAN, new TimeControl(120, 30));
            TableClockPayload.CODEC.encode(buffer, clock); assertEquals(clock, TableClockPayload.CODEC.decode(buffer));
            for (var preset : TaiwanPreset.values()) {
                var rules = new TableRulesPayload(BlockPos.ZERO, id, incarnation, 9,
                    new TaiwanTablePayloads.Rules(TaiwanGameState.Rules.of(preset.rules())));
                TableRulesPayload.CODEC.encode(buffer, rules); assertEquals(rules, TableRulesPayload.CODEC.decode(buffer));
                var roster = java.util.stream.IntStream.range(0, 4).mapToObj(s -> new TableParticipant(UUID.randomUUID(), "Player " + s)).toList();
                var deck = ChineseDeck.select(MahjongSupplies.stockedBox(RedFives.NONE), preset.rules().getFlowers() != TaiwanRules.Flowers.NONE ? ChineseDeck.Composition.WITH_FLOWERS : ChineseDeck.Composition.WITHOUT_FLOWERS);
                var session = TaiwanSession.start(id, roster, 4, deck.tiles(), preset.rules());
                var spectator = session.view(null);
                var body = new TaiwanTablePayloads.View(TaiwanCodec.encodeSessionView(spectator), session.roomSettings(), deck.composition() == ChineseDeck.Composition.WITH_FLOWERS);
                var payload = new TableViewPayload(BlockPos.ZERO, session.roomView(null),
                    new DeckAdmission.Appearance(deck.material(), deck.back(), deck.preset(), deck.backPreset()),
                    DyeColor.CYAN, true, false, false, WorldSettings.Policy.DEFAULT, body);
                TableViewPayload.CODEC.encode(buffer, payload); assertEquals(payload, TableViewPayload.CODEC.decode(buffer));
                assertTrue(spectator.game().seats().stream().allMatch(s -> s.concealed().isEmpty()));
                assertFalse(body.view().contains("seed"));
                var source = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState());
                source.equipment().boxes().setItem(0, MahjongSupplies.stockedBox(RedFives.NONE)); source.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
                var nbt = source.saveWithoutMetadata(server.registryAccess());
                nbt.putByteArray("session", TableSessionCodec.save(session).getBytes(StandardCharsets.UTF_8));
                var table = new MahjongTableBlockEntity(BlockPos.ZERO, MahjongContent.AUTO_TABLE.defaultBlockState()); table.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), nbt));
                var restored = (TaiwanSession) TableSessionCodec.restore(new String(table.saveWithoutMetadata(server.registryAccess()).getByteArray("session").orElseThrow(), StandardCharsets.UTF_8));
                assertEquals(MahjongVariant.TAIWAN, restored.variant()); assertNotEquals(session.incarnation(), restored.incarnation());
                assertEquals(session.scores(), restored.scores()); assertEquals(session.view(null).game().seats(), restored.view(null).game().seats());
                var appearance = table.getUpdateTag(server.registryAccess()); assertFalse(appearance.contains("session"));
                assertEquals(deck.tiles().size(), table.equipment().stock(restored).tiles().size());
            }
        } finally { buffer.release(); }
    }
}
