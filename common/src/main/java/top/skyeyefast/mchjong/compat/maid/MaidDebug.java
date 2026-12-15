package top.skyeyefast.mchjong.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Creates staged companions using the registered maid entity and Mahjong task. */
public final class MaidDebug {
    private MaidDebug() {}

    public static boolean spawn(EntityType<?> type, MahjongTableBlockEntity table, ServerPlayer owner, List<Integer> seats) {
        var task = TaskManager.findTask(MaidMahjongTask.ID).orElse(null);
        if (task == null) return false;
        var level = owner.level();
        var spawned = new ArrayList<EntityMaid>(seats.size());
        boolean complete = false;
        try {
            for (int seat : seats) {
                if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof EntityMaid maid)) return false;
                spawned.add(maid);
                var stool = TableGeometry.stool(table.getBlockPos(), seat);
                maid.snapTo(stool.getX() + 0.5, stool.getY() + TableGeometry.STOOL_HEIGHT,
                    stool.getZ() + 0.5, TableGeometry.yaw(seat), 0);
                maid.tame(owner);
                maid.setPersistenceRequired();
                maid.setTask(task);
                maid.addTag("mchjong_debug_maid");
                // Staged maids keep their usual riding pose while their work and owner-follow AI is suspended.
                maid.setNoAi(true);
                if (!level.addFreshEntity(maid) || !MaidTables.sit(maid, table, seat)) return false;
                maid.setRideable(false);
            }
            complete = true;
            return true;
        } finally {
            if (!complete) for (var maid : spawned) {
                var tableId = table.companionTableId(maid.getUUID());
                if (tableId != null) table.leaveCompanion(tableId, maid.getUUID());
                var mount = maid.getVehicle();
                maid.stopRiding();
                if (mount != null) mount.discard();
                maid.discard();
            }
        }
    }
}
