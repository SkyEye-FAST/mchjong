package top.skyeyefast.mchjong.advancement;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.saveddata.SavedData;
import top.skyeyefast.mchjong.engine.AdvancementFacts;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Adapts certified engine facts and server-side supply actions to Minecraft criteria. */
public final class MahjongAdvancements {
    private static final FactTrigger SUPPLY_ACTION = new FactTrigger(MahjongContent.id("supply_action"));
    private static final FactTrigger HAND_SETTLED = new FactTrigger(MahjongContent.id("hand_settled"));
    private static final FactTrigger MATCH_COMPLETED = new FactTrigger(MahjongContent.id("match_completed"));
    private static boolean registered;

    private MahjongAdvancements() {}

    public static void register() {
        if (registered) return;
        registered = true;
        CriteriaTriggers.register(SUPPLY_ACTION);
        CriteriaTriggers.register(HAND_SETTLED);
        CriteriaTriggers.register(MATCH_COMPLETED);
    }

    public static void supply(ServerPlayer player, String fact) {
        SUPPLY_ACTION.fire(player, fact::equals);
    }

    public static void observe(MinecraftServer server, TableSession session) {
        // Vanilla advancement rewards can run datapack commands. Finish the table action before running them.
        AdvancementFacts.observe(session, event -> server.tell(new TickTask(server.getTickCount(), () -> award(server, event))));
    }

    private static void award(MinecraftServer server, AdvancementFacts.Event event) {
        var facts = new ArrayList<>(event.facts());
        if (event.won() || event.stage() == AdvancementFacts.Stage.MATCH) updateCareer(server, event, facts);
        var player = server.getPlayerList().getPlayer(event.player());
        if (player == null || facts.isEmpty()) return;
        FactTrigger trigger;
        switch (event.stage()) {
            case START -> trigger = SUPPLY_ACTION;
            case HAND -> trigger = HAND_SETTLED;
            case MATCH -> trigger = MATCH_COMPLETED;
            default -> throw new IllegalStateException();
        }
        trigger.fire(player, facts::contains);
    }

    private static void updateCareer(MinecraftServer server, AdvancementFacts.Event event, List<String> facts) {
        var careers = server.overworld().getDataStorage().computeIfAbsent(
            Careers::load, Careers::new, "mchjong_advancement_careers");
        var stats = careers.players.computeIfAbsent(event.player(), ignored -> new CompoundTag());
        if (event.won()) {
            if (increment(stats, "wins") >= 100) facts.add("basics/wins_100");
        } else {
            int matches = increment(stats, "matches");
            int firsts = event.first() ? increment(stats, "firsts") : stats.getInt("firsts");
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
        int count = stats.getInt(key);
        if (count < Integer.MAX_VALUE) stats.putInt(key, ++count);
        return count;
    }

    private static final class FactTrigger extends SimpleCriterionTrigger<Fact> {
        private final ResourceLocation id;

        private FactTrigger(ResourceLocation id) { this.id = id; }

        @Override public ResourceLocation getId() { return id; }

        @Override protected Fact createInstance(JsonObject json, ContextAwarePredicate player, DeserializationContext context) {
            return new Fact(id, player, GsonHelper.getAsString(json, "event"));
        }

        void fire(ServerPlayer player, Predicate<String> names) {
            trigger(player, fact -> names.test(fact.event));
        }
    }

    private static final class Fact extends AbstractCriterionTriggerInstance {
        private final String event;

        private Fact(ResourceLocation id, ContextAwarePredicate player, String event) {
            super(id, player);
            this.event = event;
        }

        @Override public JsonObject serializeToJson(SerializationContext context) {
            JsonObject json = super.serializeToJson(context);
            json.addProperty("event", event);
            return json;
        }
    }

    /** Advancement statistics exclude debug and exposed-hand games, even if their replays and profiles are retained. */
    private static final class Careers extends SavedData {
        private final Map<UUID, CompoundTag> players = new HashMap<>();

        private static Careers load(CompoundTag tag) {
            var data = new Careers();
            for (String id : tag.getAllKeys()) data.players.put(UUID.fromString(id), tag.getCompound(id));
            return data;
        }

        @Override public CompoundTag save(CompoundTag tag) {
            players.forEach((id, stats) -> tag.put(id.toString(), stats));
            return tag;
        }
    }
}
