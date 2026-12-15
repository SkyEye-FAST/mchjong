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
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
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

    private static final class JoinTable extends Behavior<EntityMaid> {
        private long nextSearch;
        private long nextStep;
        private BlockPos targetTablePos;
        private BlockPos targetStool;
        private int targetSeat = -1;

        JoinTable() { super(Map.of(), 120); }

        @Override protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
            return level.getGameTime() >= nextSearch && maid.canBrainMoving() && !MaidTables.hasBinding(maid);
        }

        @Override protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
            return targetTablePos != null && targetStool != null && targetSeat >= 0
                && maid.canBrainMoving() && !MaidTables.hasBinding(maid);
        }

        @Override protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
            nextSearch = gameTime + 20;
            clearTarget();
            if (!(maid.getOwner() instanceof ServerPlayer owner) || owner.level() != level) {
                MaidTables.restoreVehicleFollow(maid);
                return;
            }
            MahjongTableBlockEntity table = null;
            BlockPos stool = null;
            int seat = -1;
            double closest = 16 * 16;
            BlockPos origin = owner.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8, -8, -8), origin.offset(8, 8, 8))) {
                if (owner.distanceToSqr(pos.getCenter()) > 64
                    || !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !(level.getBlockEntity(pos) instanceof MahjongTableBlockEntity candidate)) continue;
                for (int candidateSeat : candidate.companionSeats(maid)) {
                    BlockPos candidateStool = TableGeometry.stool(pos, candidateSeat);
                    double distance = maid.distanceToSqr(candidateStool.getCenter());
                    if (!maid.isWithinRestriction(candidateStool) || distance >= closest) continue;
                    if (!canReach(maid, candidateStool, distance)) continue;
                    table = candidate;
                    stool = candidateStool;
                    seat = candidateSeat;
                    closest = distance;
                    break;
                }
            }
            if (table == null) {
                MaidTables.restoreVehicleFollow(maid);
                return;
            }
            if (MaidTables.sit(maid, table, seat)) {
                finishSit(maid, table);
            } else {
                MaidTables.suppressVehicleFollow(maid, gameTime + 25);
                targetTablePos = table.getBlockPos();
                targetStool = stool;
                targetSeat = seat;
                nextStep = gameTime + 5;
                BehaviorUtils.setWalkAndLookTargetMemories(maid, stool, 0.6f, 1);
            }
        }

        @Override protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
            if (!walkingTo(maid, targetStool)) {
                BehaviorUtils.setWalkAndLookTargetMemories(maid, targetStool, 0.6f, 1);
            }
            if (gameTime < nextStep) return;
            nextStep = gameTime + 5;
            MaidTables.suppressVehicleFollow(maid, gameTime + 25);
            if (!level.getChunkSource().hasChunk(targetTablePos.getX() >> 4, targetTablePos.getZ() >> 4)
                || !(level.getBlockEntity(targetTablePos) instanceof MahjongTableBlockEntity table)
                || !table.companionSeats(maid).contains(targetSeat)
                || !maid.isWithinRestriction(targetStool)) {
                clearTarget();
                nextSearch = gameTime;
                return;
            }
            if (MaidTables.sit(maid, table, targetSeat)) {
                finishSit(maid, table);
                clearTarget();
            }
        }

        @Override protected void stop(ServerLevel level, EntityMaid maid, long gameTime) {
            clearTarget();
            if (!MaidTables.hasBinding(maid)) MaidTables.restoreVehicleFollow(maid);
        }

        private void clearTarget() {
            targetTablePos = null;
            targetStool = null;
            targetSeat = -1;
        }

        private static void finishSit(EntityMaid maid, MahjongTableBlockEntity table) {
            maid.getNavigation().stop();
            maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            MaidTables.bind(maid, table);
        }

        private static boolean canReach(EntityMaid maid, BlockPos stool, double distanceSqr) {
            if (distanceSqr <= MahjongTableBlockEntity.COMPANION_SIT_RANGE_SQR) return true;
            var path = maid.getNavigation().createPath(stool, 1);
            return path != null && path.canReach();
        }

        private static boolean walkingTo(EntityMaid maid, BlockPos target) {
            return maid.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
                .map(walk -> walk.getTarget().currentBlockPosition().equals(target))
                .orElse(false);
        }
    }
}
