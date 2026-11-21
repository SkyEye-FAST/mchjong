package top.skyeyefast.mchjong.network;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.world.MahjongContent;

public record StatisticsPayload(UUID transfer, Kind kind, int part, int parts, String text) implements CustomPacketPayload {
    public enum Kind { PROFILE, LEADERBOARD }
    private static final int CHUNK_SIZE = 16_384;
    private static final int MAX_PARTS = 512;

    // JSON null carries the undefined draw-readiness rate.
    private static final TypeAdapter<Double> JSON_DOUBLE = new TypeAdapter<>() {
        @Override public void write(JsonWriter out, Double value) throws IOException {
            if (value.isNaN()) out.nullValue();
            else out.value(value);
        }
        @Override public Double read(JsonReader in) throws IOException {
            if (in.peek() != JsonToken.NULL) return in.nextDouble();
            in.nextNull();
            return Double.NaN;
        }
    };
    public static final Gson JSON = TableNetworking.JSON.newBuilder().serializeNulls()
        .registerTypeAdapter(double.class, JSON_DOUBLE)
        .registerTypeAdapter(Double.class, JSON_DOUBLE).create();

    public static final Type<StatisticsPayload> TYPE = new Type<>(net.minecraft.resources.ResourceLocation
        .fromNamespaceAndPath(MahjongContent.MOD_ID, "statistics"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StatisticsPayload> CODEC = new StreamCodec<>() {
        @Override public StatisticsPayload decode(RegistryFriendlyByteBuf buffer) {
            return new StatisticsPayload(buffer.readUUID(), buffer.readEnum(Kind.class), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readUtf(CHUNK_SIZE));
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, StatisticsPayload value) {
            buffer.writeUUID(value.transfer()); buffer.writeEnum(value.kind()); buffer.writeVarInt(value.part());
            buffer.writeVarInt(value.parts()); buffer.writeUtf(value.text(), CHUNK_SIZE);
        }
    };

    public StatisticsPayload {
        Objects.requireNonNull(transfer); Objects.requireNonNull(kind);
        if (parts < 1 || parts > MAX_PARTS || part < 0 || part >= parts || text.length() > CHUNK_SIZE)
            throw new IllegalArgumentException("Invalid statistics chunk");
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static List<StatisticsPayload> split(Kind kind, String text) {
        var chunks = new ArrayList<String>();
        for (int start = 0; start < text.length();) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            chunks.add(text.substring(start, end));
            if (chunks.size() > MAX_PARTS) throw new IllegalArgumentException("Statistics are too large to transfer");
            start = end;
        }
        if (chunks.isEmpty()) chunks.add("");
        UUID id = UUID.randomUUID();
        var result = new ArrayList<StatisticsPayload>();
        for (int i = 0; i < chunks.size(); i++) result.add(new StatisticsPayload(id, kind, i, chunks.size(), chunks.get(i)));
        return result;
    }
}
