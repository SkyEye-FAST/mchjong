package top.skyeyefast.mchjong.advancement;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.AdvancementFacts;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Adapts certified engine facts and server-side supply actions to Minecraft criteria. */
public final class MahjongAdvancements {
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");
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
        AdvancementFacts.observe(session, event -> server.tell(new TickTask(server.getTickCount(), () -> award(server, event))),
            failure -> LOGGER.error("Cannot evaluate mahjong advancements for a settled hand", failure));
    }

    private static void award(MinecraftServer server, AdvancementFacts.Event event) {
        var facts = new ArrayList<>(event.facts());
        if (event.won() || event.stage() == AdvancementFacts.Stage.MATCH) updateCareer(server, event, facts);
        if (facts.isEmpty()) return;
        var player = server.getPlayerList().getPlayer(event.player());
        if (player == null) {
            queueOffline(server, event.player(), event.stage(), facts);
            return;
        }
        trigger(event.stage()).fire(player, facts::contains);
    }

    /** Fires criteria recorded while {@code player} was offline without incrementing career counters again. */
    public static void playerLoggedIn(ServerPlayer player) {
        var careers = player.server.overworld().getDataStorage().get(Careers::load, "mchjong_advancement_careers");
        if (careers == null) return;
        var stats = careers.players.get(player.getUUID());
        if (stats == null || !stats.contains("pending", Tag.TAG_COMPOUND)) return;
        var pending = stats.getCompound("pending").copy();
        stats.remove("pending");
        careers.setDirty();
        for (var stage : AdvancementFacts.Stage.values()) {
            if (!pending.contains(stage.name(), Tag.TAG_LIST)) continue;
            var list = pending.getList(stage.name(), Tag.TAG_STRING);
            if (list.isEmpty()) continue;
            var facts = new HashSet<String>(list.size());
            for (int i = 0; i < list.size(); i++) facts.add(list.getString(i));
            trigger(stage).fire(player, facts::contains);
        }
    }

    private static FactTrigger trigger(AdvancementFacts.Stage stage) {
        return switch (stage) {
            case START -> SUPPLY_ACTION;
            case HAND -> HAND_SETTLED;
            case MATCH -> MATCH_COMPLETED;
        };
    }

    private static void queueOffline(MinecraftServer server, UUID playerId, AdvancementFacts.Stage stage, List<String> facts) {
        var careers = server.overworld().getDataStorage().computeIfAbsent(Careers::load, Careers::new, "mchjong_advancement_careers");
        var stats = careers.players.computeIfAbsent(playerId, ignored -> new CompoundTag());
        var pending = stats.getCompound("pending");
        var list = pending.getList(stage.name(), Tag.TAG_STRING);
        var existing = new HashSet<String>(list.size());
        for (int i = 0; i < list.size(); i++) existing.add(list.getString(i));
        for (String fact : facts) {
            if (existing.add(fact)) list.add(StringTag.valueOf(fact));
        }
        pending.put(stage.name(), list);
        stats.put("pending", pending);
        careers.setDirty();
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
