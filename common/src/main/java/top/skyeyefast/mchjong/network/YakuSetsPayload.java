package top.skyeyefast.mchjong.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.YakuSetCodec;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Public definitions available for new table configurations. Active rules retain their own snapshots. */
public record YakuSetsPayload(List<YakuSet> sets) implements CustomPacketPayload {
    public static final int MAX_SETS = top.skyeyefast.mchjong.engine.YakuSelection.MAX_SETS,
        MAX_TOTAL_CHARS = top.skyeyefast.mchjong.engine.YakuSelection.MAX_DEFINITION_CHARS;
    public YakuSetsPayload {
        sets = List.copyOf(sets);
        if (sets.size() > MAX_SETS
            || sets.stream().map(YakuSet::id).distinct().count() != sets.size()
            || sets.stream().flatMap(s -> s.awards().stream()).map(YakuSet.Definition::id).distinct().count() != sets.stream().mapToInt(s -> s.awards().size()).sum()
            || sets.stream().mapToInt(s -> YakuSetCodec.encode(s).length()).sum() > MAX_TOTAL_CHARS
            || sets.stream().mapToInt(s -> YakuSetCodec.encode(s).getBytes(java.nio.charset.StandardCharsets.UTF_8).length).sum() > top.skyeyefast.mchjong.engine.YakuSelection.MAX_DEFINITION_BYTES)
            throw new IllegalArgumentException("Invalid custom award catalog");
    }
    public static final Type<YakuSetsPayload> TYPE = new Type<>(MahjongContent.id("yaku_sets"));
    public static final StreamCodec<RegistryFriendlyByteBuf, YakuSetsPayload> CODEC = new StreamCodec<>() {
        @Override public YakuSetsPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = buffer.readVarInt(), total = 0;
            if (count < 0 || count > MAX_SETS) throw new IllegalArgumentException("Too many custom award sets");
            var sets = new ArrayList<YakuSet>();
            for (int i = 0; i < count; i++) {
                String json = buffer.readUtf(YakuSetCodec.MAX_CHARS);
                total += json.length();
                if (total > MAX_TOTAL_CHARS) throw new IllegalArgumentException("Custom award catalog exceeds limit");
                try {
                    sets.add(YakuSetCodec.decode(json));
                } catch (IllegalArgumentException invalid) {
                    if (!MahjongVariant.UnknownName.caused(invalid)) throw invalid;
                }
            }
            return new YakuSetsPayload(sets);
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, YakuSetsPayload value) {
            buffer.writeVarInt(value.sets().size());
            for (var set : value.sets()) buffer.writeUtf(YakuSetCodec.encode(set), YakuSetCodec.MAX_CHARS);
        }
    };
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
