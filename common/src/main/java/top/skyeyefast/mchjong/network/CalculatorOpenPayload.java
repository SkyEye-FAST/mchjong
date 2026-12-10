package top.skyeyefast.mchjong.network;

import java.util.ArrayList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.HandCalculator.FixedRules;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.HongKongRules;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.TaiwanCodec;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanRules;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;
import top.skyeyefast.mchjong.world.MahjongContent;

public record CalculatorOpenPayload(CalculatorContext context) implements MahjongPayload {
    public static final ResourceLocation TYPE = MahjongContent.id("open_calculator");
    private static final int RULES_LIMIT = 262_144;

    public static CalculatorOpenPayload decode(FriendlyByteBuf buffer) {
        CalculatorContext.Table table = null;
        if (TablePayloadCodecs.readBoolean(buffer)) {
            var variant = TablePayloadCodecs.readVariant(buffer);
            var rules = readRules(buffer, variant);
            int seatWind = buffer.readVarInt(), roundWind = buffer.readVarInt();
            int honba = buffer.readVarInt(), deposits = buffer.readVarInt();
            int seats = rules instanceof RiichiRules riichi ? riichi.players() : 4;
            var points = new ArrayList<Long>(seats);
            for (int seat = 0; seat < seats; seat++) points.add(buffer.readVarLong());
            table = new CalculatorContext.Table(variant, rules, seatWind, roundWind, honba, deposits, points);
        }
        return TablePayloadCodecs.requireEnd(buffer, new CalculatorOpenPayload(new CalculatorContext(table)));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        var table = context.table();
        buffer.writeBoolean(table != null);
        if (table == null) return;
        TablePayloadCodecs.writeVariant(buffer, table.variant());
        if (table.rules() instanceof RiichiRules rules) {
            buffer.writeUtf(TableNetworking.JSON.toJson(rules), RULES_LIMIT);
        } else if (table.rules() instanceof TaiwanRules rules) {
            buffer.writeUtf(TaiwanCodec.encodeRules(TaiwanGameState.Rules.of(rules)), TaiwanCodec.MAX_RULES_CHARS);
        } else if (table.rules() instanceof SichuanRules rules) {
            SichuanTablePayloads.writeBaseRules(buffer, rules);
        } else if (table.rules() instanceof HongKongRules rules) {
            buffer.writeBoolean(rules.flowers());
        } else if (!(table.rules() instanceof FixedRules)) {
            throw new IllegalArgumentException("Unsupported calculator rules");
        }
        buffer.writeVarInt(table.seatWind());
        buffer.writeVarInt(table.roundWind());
        buffer.writeVarInt(table.honba());
        buffer.writeVarInt(table.deposits());
        for (long points : table.points()) buffer.writeVarLong(points);
    }

    private static Object readRules(FriendlyByteBuf buffer, MahjongVariant variant) {
        if (variant == MahjongVariant.RIICHI)
            return TableNetworking.JSON.fromJson(buffer.readUtf(RULES_LIMIT), RiichiRules.class);
        if (variant == MahjongVariant.TAIWAN)
            return TaiwanCodec.decodeRules(buffer.readUtf(TaiwanCodec.MAX_RULES_CHARS)).restore();
        if (variant == MahjongVariant.SICHUAN) return SichuanTablePayloads.readBaseRules(buffer);
        if (variant == HongKongDefinition.HONG_KONG) return new HongKongRules(TablePayloadCodecs.readBoolean(buffer));
        if (variant == MahjongVariant.MCR) return FixedRules.MCR;
        if (variant == ZungJungDefinition.ZUNG_JUNG) return FixedRules.ZUNG_JUNG;
        throw new IllegalArgumentException("Unsupported calculator variant");
    }

    @Override public ResourceLocation id() { return TYPE; }
}
