package top.skyeyefast.mchjong.compat.maid;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

/** Private entity attachment for a seated companion or a temporary approach. */
public record MaidBinding(long pos, Identifier dimension, Optional<UUID> table, boolean followVehicles, long approachUntil) {
    public static final Codec<MaidBinding> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.LONG.fieldOf("pos").forGetter(MaidBinding::pos),
        Identifier.CODEC.fieldOf("dimension").forGetter(MaidBinding::dimension),
        UUIDUtil.CODEC.optionalFieldOf("table").forGetter(MaidBinding::table),
        Codec.BOOL.fieldOf("follow_vehicles").forGetter(MaidBinding::followVehicles),
        Codec.LONG.optionalFieldOf("approach_until", 0L).forGetter(MaidBinding::approachUntil)
    ).apply(instance, MaidBinding::new));
}
