package top.skyeyefast.mchjong.advancement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.advancements.triggers.CriterionTrigger;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import top.skyeyefast.mchjong.engine.AdvancementFacts;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Adapts certified engine facts and server-side supply actions to Minecraft criteria. */
public final class MahjongAdvancements {
    private static final FactTrigger SUPPLY_ACTION = new FactTrigger();
    private static final FactTrigger HAND_SETTLED = new FactTrigger();
    private static final FactTrigger MATCH_COMPLETED = new FactTrigger();

    private MahjongAdvancements() {}

    public static void register(BiConsumer<String, CriterionTrigger<?>> registrar) {
        registrar.accept("supply_action", SUPPLY_ACTION);
        registrar.accept("hand_settled", HAND_SETTLED);
        registrar.accept("match_completed", MATCH_COMPLETED);
    }

    public static void supply(ServerPlayer player, String fact) {
        SUPPLY_ACTION.fire(player, fact::equals);
    }

    public static void observe(MinecraftServer server, TableSession session) {
        // Vanilla advancement rewards can run datapack commands. Finish the table action before running them.
        AdvancementFacts.observe(session, event -> server.schedule(new TickTask(server.getTickCount(), () -> award(server, event))));
    }

    private static void award(MinecraftServer server, AdvancementFacts.Event event) {
        var facts = new ArrayList<>(event.facts());
        if (event.won() || event.stage() == AdvancementFacts.Stage.MATCH) updateCareer(server, event, facts);
        var player = server.getPlayerList().getPlayer(event.player());
        if (player == null || facts.isEmpty()) return;
        var trigger = switch (event.stage()) {
            case START -> SUPPLY_ACTION;
            case HAND -> HAND_SETTLED;
            case MATCH -> MATCH_COMPLETED;
        };
        trigger.fire(player, facts::contains);
    }

    private static void updateCareer(MinecraftServer server, AdvancementFacts.Event event, List<String> facts) {
        var careers = server.overworld().getDataStorage().computeIfAbsent(Careers.TYPE);
        var stats = careers.players.computeIfAbsent(event.player(), ignored -> new CompoundTag());
        if (event.won()) {
            if (increment(stats, "wins") >= 100) facts.add("basics/wins_100");
        } else {
            int matches = increment(stats, "matches");
            int firsts = event.first() ? increment(stats, "firsts") : stats.getIntOr("firsts", 0);
            int streak = event.first() ? increment(stats, "streak") : 0;
            stats.putInt("streak", streak);
            if (matches >= 10) facts.add("basics/matches_10");
            if (matches >= 50) facts.add("basics/matches_50");
            if (firsts >= 25) facts.add("basics/first_places_25");
            if (streak >= 3) facts.add("tales/win_streak_3");
        }
        careers.setDirty();
    }

    private static int increment(CompoundTag stats, String key) {
        int count = stats.getIntOr(key, 0);
        if (count < Integer.MAX_VALUE) stats.putInt(key, ++count);
        return count;
    }

    private static final class FactTrigger extends SimpleCriterionTrigger<Fact> {
        @Override public Codec<Fact> codec() { return Fact.CODEC; }

        void fire(ServerPlayer player, java.util.function.Predicate<String> names) {
            trigger(player, fact -> names.test(fact.event()));
        }
    }

    private record Fact(Optional<Holder<LootItemCondition>> player, String event) implements SimpleCriterionTrigger.SimpleInstance {
        private static final Codec<Fact> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Fact::player),
            Codec.STRING.fieldOf("event").forGetter(Fact::event)
        ).apply(instance, Fact::new));
    }

    /** Advancement statistics exclude debug and exposed-hand games, even if their replays and profiles are retained. */
    private static final class Careers extends SavedData {
        private static final Codec<Careers> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, CompoundTag.CODEC).xmap(map -> {
            var data = new Careers();
            data.players.putAll(map);
            return data;
        }, data -> data.players).fieldOf("players").codec();
        private static final SavedDataType<Careers> TYPE =
            new SavedDataType<>(MahjongContent.id("advancement_careers"), Careers::new, CODEC, null);
        private final Map<UUID, CompoundTag> players = new HashMap<>();
    }
}
