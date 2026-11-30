package top.skyeyefast.mchjong.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.entity.ai.IExtraMaidBrain;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.ExtraMaidBrainManager;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.mojang.datafixers.util.Pair;
import java.util.List;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import top.skyeyefast.mchjong.world.TableDebugCommands;

/** Discovered only when an optional maid distribution is installed. */
public class MaidExtension implements ILittleMaid {
    public MaidExtension() { TableDebugCommands.registerCompanionSpawner(MaidDebug::spawn); }

    @Override public void addMaidTask(TaskManager manager) { manager.add(new MaidMahjongTask()); }

    @Override public void addExtraMaidBrain(ExtraMaidBrainManager manager) {
        manager.addExtraMaidBrain(new IExtraMaidBrain() {
            @Override public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> getCoreBehaviors() {
                return List.of(Pair.of(4, new MaidTables()));
            }
        });
    }
}
