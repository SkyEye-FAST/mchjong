package top.skyeyefast.mchjong.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Shared by the NeoForge maid mod and its Fabric Orihime port. */
public final class MaidMahjongTask implements IMaidTask {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mchjong", "mahjong");

    @Override public ResourceLocation getUid() { return ID; }
    @Override public ItemStack getIcon() { return new ItemStack(MahjongContent.AUTO_TABLE_ITEM); }
    @Override public SoundEvent getAmbientSound(EntityMaid maid) { return null; }
    @Override public boolean enableLookAndRandomWalk(EntityMaid maid) { return false; }

    @Override public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        // The maid API appends its own behaviors to this list.
        return new ArrayList<>(List.of(Pair.of(5, new JoinTable())));
    }

    static boolean canApproach(EntityMaid maid) {
        return maid.isAlive() && !maid.isRemoved() && maid.canBrainMoving() && ID.equals(maid.getTask().getUid())
            && maid.getScheduleDetail() == Activity.WORK && maid.getBrain().isActive(Activity.WORK)
            && !MaidTables.hasBinding(maid);
    }

    private static final class JoinTable extends Behavior<EntityMaid> {
        private long nextSearch;
        private long nextStep;
        private BlockPos targetTablePos;
        private int targetSeat = -1;
        private WalkTarget walkTarget;

        JoinTable() { super(Map.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), 120); }

        @Override protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
            return level.getGameTime() >= nextSearch && canApproach(maid);
        }

        @Override protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
            // Vanilla can keep ticking a running behavior after its activity changes.
            return targetTablePos != null && canApproach(maid)
                && maid.getBrain().getMemory(MemoryModuleType.WALK_TARGET).map(walk -> walk == walkTarget).orElse(true);
        }

        @Override protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
            nextSearch = gameTime + 20;
            if (!(maid.getOwner() instanceof ServerPlayer owner) || owner.level() != level) return;
            MahjongTableBlockEntity table = null;
            BlockPos approach = null;
            int seat = -1;
            double closest = 16 * 16;
            for (var candidate : MahjongTableBlockEntity.nearbyTables(level, owner.position())) {
                BlockPos pos = candidate.getBlockPos();
                if (owner.distanceToSqr(pos.getCenter()) > 64) continue;
                for (int candidateSeat : candidate.companionSeats(maid)) {
                    BlockPos stool = TableGeometry.stool(pos, candidateSeat);
                    double distance = maid.distanceToSqr(stool.getCenter());
                    if (distance >= closest || !maid.isWithinRestriction(stool)) continue;
                    BlockPos reachable = candidate.companionApproach(maid, candidateSeat);
                    if (reachable == null) continue;
                    table = candidate;
                    approach = reachable;
                    seat = candidateSeat;
                    closest = distance;
                    break;
                }
            }
            if (table == null || !canApproach(maid) || maid.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) return;
            if (MaidTables.sit(maid, table, seat)) {
                MaidTables.bind(maid, table);
            } else if (!approach.equals(maid.blockPosition())) {
                MaidTables.suppressVehicleFollow(maid, gameTime + 25);
                targetTablePos = table.getBlockPos();
                targetSeat = seat;
                nextStep = gameTime + 5;
                walkTarget = new WalkTarget(approach, 0.6f, 0);
                maid.getBrain().setMemory(MemoryModuleType.WALK_TARGET, walkTarget);
            }
        }

        @Override protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
            boolean walking = ownsWalkTarget(maid);
            if (walking && gameTime < nextStep) return;
            nextStep = gameTime + 5;
            if (!level.getChunkSource().hasChunk(targetTablePos.getX() >> 4, targetTablePos.getZ() >> 4)
                || !(level.getBlockEntity(targetTablePos) instanceof MahjongTableBlockEntity table)
                || !maid.isWithinRestriction(TableGeometry.stool(targetTablePos, targetSeat))
                || !maid.isWithinRestriction(walkTarget.getTarget().currentBlockPosition())
                || !table.companionSeats(maid).contains(targetSeat)) {
                nextSearch = gameTime;
                doStop(level, maid, gameTime);
            } else if (MaidTables.sit(maid, table, targetSeat)) {
                MaidTables.bind(maid, table);
                doStop(level, maid, gameTime);
            } else if (!walking) {
                doStop(level, maid, gameTime);
            } else {
                MaidTables.suppressVehicleFollow(maid, gameTime + 25);
            }
        }

        @Override protected void stop(ServerLevel level, EntityMaid maid, long gameTime) {
            if (ownsWalkTarget(maid)) {
                maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                var path = maid.getNavigation().getPath();
                if (path != null && path.getTarget().equals(walkTarget.getTarget().currentBlockPosition())) {
                    maid.getNavigation().stop();
                }
            }
            targetTablePos = null;
            targetSeat = -1;
            walkTarget = null;
            if (!MaidTables.hasBinding(maid)) MaidTables.restoreVehicleFollow(maid);
        }

        private boolean ownsWalkTarget(EntityMaid maid) {
            return walkTarget != null && maid.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null) == walkTarget;
        }
    }
}
