package top.skyeyefast.mchjong.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.platform.ResourceIds;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Bounded S2C chunks for participant-requested replays and statistics views. */
public record ChunkedPayload(UUID transfer, Kind kind, int part, int parts, String text) implements MahjongPayload {
    public enum Kind {
        REPLAY_INDEX, REPLAY_MATCH, STATISTICS_PROFILE, STATISTICS_LEADERBOARD;

        public boolean statistics() {
            return this == STATISTICS_PROFILE || this == STATISTICS_LEADERBOARD;
        }
    }

    public static final int CHUNK_SIZE = 16_384;
    public static final int MAX_PARTS = 512;
    public static final ResourceLocation TYPE = ResourceIds.of(MahjongContent.MOD_ID, "chunked_data");

    public static ChunkedPayload decode(FriendlyByteBuf buffer) {
        return new ChunkedPayload(buffer.readUUID(), buffer.readEnum(Kind.class), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readUtf(CHUNK_SIZE));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeUUID(transfer());
        buffer.writeEnum(kind());
        buffer.writeVarInt(part());
        buffer.writeVarInt(parts());
        buffer.writeUtf(text(), CHUNK_SIZE);
    }

    public ChunkedPayload {
        Objects.requireNonNull(transfer);
        Objects.requireNonNull(kind);
        if (parts < 1 || parts > MAX_PARTS || part < 0 || part >= parts || text.length() > CHUNK_SIZE)
            throw new IllegalArgumentException("Invalid chunked payload");
    }

    @Override public ResourceLocation id() { return TYPE; }

    public static List<ChunkedPayload> split(Kind kind, String text) {
        var chunks = new ArrayList<String>();
        for (int start = 0; start < text.length();) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            // Do not split a supplementary character across independent UTF-8 encodings.
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            chunks.add(text.substring(start, end));
            if (chunks.size() > MAX_PARTS) throw new IllegalArgumentException("Payload is too large to transfer");
            start = end;
        }
        if (chunks.isEmpty()) chunks.add("");
        UUID id = UUID.randomUUID();
        var result = new ArrayList<ChunkedPayload>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) result.add(new ChunkedPayload(id, kind, i, chunks.size(), chunks.get(i)));
        return result;
    }
}
