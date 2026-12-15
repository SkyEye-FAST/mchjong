package top.skyeyefast.mchjong.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.Behavior;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Maintains companion seats and restores owner vehicle-follow settings after an approach. */
public final class MaidTables extends Behavior<EntityMaid> {
    private long nextCheck;

    MaidTables() { super(Map.of()); }

    static boolean hasBinding(EntityMaid maid) {
        var binding = MaidData.get(maid);
        return binding != null && binding.table().isPresent();
    }

    static void suppressVehicleFollow(EntityMaid maid, long untilGameTime) {
        var previous = MaidData.get(maid);
        if (previous != null && previous.table().isPresent()) return;
        boolean followVehicles = previous == null ? maid.isRideable() : previous.followVehicles();
        MaidData.set(maid, new MaidBinding(0L, maid.level().dimension().identifier(), Optional.empty(), followVehicles, untilGameTime));
        maid.setRideable(false);
    }

    static void restoreVehicleFollow(EntityMaid maid) {
        var previous = MaidData.get(maid);
        if (previous == null || previous.table().isPresent()) return;
        maid.setRideable(previous.followVehicles());
        MaidData.clear(maid);
    }

    static void bind(EntityMaid maid, MahjongTableBlockEntity table) {
        var previous = MaidData.get(maid);
        boolean followVehicles = previous == null ? maid.isRideable() : previous.followVehicles();
        MaidData.set(maid, new MaidBinding(table.getBlockPos().asLong(), maid.level().dimension().identifier(),
            Optional.of(table.companionTableId(maid.getUUID())), followVehicles, 0L));
        maid.setRideable(false);
    }

    static boolean sit(EntityMaid maid, MahjongTableBlockEntity table, int seat) {
        boolean follow = maid.isRideable();
        maid.setRideable(true);
        try { return table.sitCompanion(maid, seat); }
        finally { maid.setRideable(follow); }
    }
    @Override protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        return level.getGameTime() >= nextCheck && MaidData.get(maid) != null;
    }
    @Override protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        nextCheck = gameTime + 20;
        var binding = MaidData.get(maid);
        if (binding == null) return;
        var tableId = binding.table().orElse(null);
        if (tableId == null) {
            if (!MaidMahjongTask.canApproach(maid) || gameTime >= binding.approachUntil()) restoreVehicleFollow(maid);
            return;
        }
        ServerLevel tableLevel = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, binding.dimension()));
        var pos = BlockPos.of(binding.pos());
        MahjongTableBlockEntity table = tableLevel != null && tableLevel.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
            && tableLevel.getBlockEntity(pos) instanceof MahjongTableBlockEntity found ? found : null;
        boolean playing = maid.isAlive() && !maid.isMaidInSittingPose() && MaidMahjongTask.ID.equals(maid.getTask().getUid())
            && tableLevel == level;
        if (playing && table == null && !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return;
        if (playing && table != null && tableId.equals(table.companionTableId(maid.getUUID()))) {
            if (maid.getVehicle() instanceof SeatEntity seat && seat.tablePos().equals(pos)) return;
            var seats = table.companionSeats(maid);
            if (!maid.isPassenger() && !seats.isEmpty() && sit(maid, table, seats.getFirst())) return;
        }
        if (table != null) table.leaveCompanion(tableId, maid.getUUID());
        if (maid.getVehicle() instanceof SeatEntity seat && seat.tablePos().equals(pos)) maid.stopRiding();
        maid.setRideable(binding.followVehicles());
        MaidData.clear(maid);
    }
}
