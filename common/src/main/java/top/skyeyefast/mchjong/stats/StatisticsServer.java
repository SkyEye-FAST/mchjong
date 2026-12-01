package top.skyeyefast.mchjong.stats;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.StatisticsPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.replay.ReplayStore;

public final class StatisticsServer {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final long REQUEST_INTERVAL = 500_000_000L;
    private static final Map<MinecraftServer, State> STATES = new ConcurrentHashMap<>();

    private record State(StatisticsIndex index, Map<UUID, Long> requests, StatisticsPersistence persistence,
                         ScheduledExecutorService worker) {}

    private StatisticsServer() {}

    public static void start(MinecraftServer server) {
        var data = server.getWorldPath(LevelResource.ROOT).resolve("data/mchjong");
        var store = new StatisticsStore(data.resolve("statistics"), TableNetworking.JSON);
        var index = new StatisticsIndex(store);
        var persistence = new StatisticsPersistence(data, TableNetworking.JSON, store, index, server::execute);
        persistence.cleanTemporaries(data);
        var worker = Executors.newSingleThreadScheduledExecutor(task -> new Thread(task, "mchjong-statistics"));
        STATES.put(server, new State(index, new HashMap<>(), persistence, worker));
        worker.scheduleWithFixedDelay(persistence::tick, 0, 1, TimeUnit.SECONDS);
    }

    public static void stop(MinecraftServer server) {
        State state = STATES.remove(server);
        if (state == null) return;
        state.persistence().stop();
        state.worker().shutdownNow();
        try {
            if (!state.worker().awaitTermination(5, TimeUnit.SECONDS))
                LOGGER.warn("Statistics worker did not stop cleanly");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    public static void retainOnRemoval(MinecraftServer server, TableSession game) {
        State state = STATES.get(server);
        if (state == null) {
            for (var match : game.pendingReplays())
                StatisticsPersistence.logRemovalFailure(match, new IOException("Mahjong statistics have not started"));
            return;
        }
        state.persistence().retainOnRemoval(game);
    }

    public static boolean flush(MinecraftServer server, TableSession game, ReplayStore replays) throws IOException {
        State state = STATES.get(server);
        if (state == null) throw new IOException("Mahjong statistics have not started");
        return state.persistence().flush(game, replays);
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var profile = Commands.literal("profile")
            .executes(context -> profile(context.getSource().getPlayerOrException(), null))
            .then(Commands.argument("player", StringArgumentType.string())
                .suggests((context, builder) -> {
                    var server = context.getSource().getServer();
                    State state = STATES.get(server);
                    Stream<String> online = Stream.of(server.getPlayerList().getPlayerNamesArray());
                    var names = state == null ? online : Stream.concat(online, state.index().names());
                    return SharedSuggestionProvider.suggest(names.distinct().map(StringArgumentType::escapeIfRequired), builder);
                })
                .executes(context -> profile(context.getSource().getPlayerOrException(),
                    StringArgumentType.getString(context, "player"))));
        var leaderboard = Commands.literal("leaderboard").executes(context ->
            leaderboard(context.getSource().getPlayerOrException(), MahjongVariant.RIICHI, 4));
        for (var variant : MahjongVariant.values()) {
            var counts = VariantDefinitions.seatCounts(variant);
            int largest = counts.get(counts.size() - 1);
            leaderboard.then(Commands.literal(variant.name().toLowerCase(Locale.ROOT))
                .executes(context -> leaderboard(context.getSource().getPlayerOrException(), variant, largest))
                .then(Commands.argument("players", IntegerArgumentType.integer(counts.get(0), largest))
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(counts.stream().map(Object::toString), builder))
                    .executes(context -> leaderboard(context.getSource().getPlayerOrException(), variant,
                        IntegerArgumentType.getInteger(context, "players")))));
        }
        dispatcher.register(Commands.literal("mchjong").then(profile).then(leaderboard));
    }

    private static int profile(ServerPlayer viewer, String target) {
        State state = STATES.get(viewer.server);
        if (state == null) return message(viewer, "statistics_unavailable");
        if (!allowed(viewer, state)) return message(viewer, "statistics_busy");
        UUID uuid = viewer.getUUID();
        String name = target == null ? viewer.getGameProfile().getName() : target;
        if (target != null) {
            var online = viewer.server.getPlayerList().getPlayerByName(target);
            uuid = online == null ? state.index().find(target) : online.getUUID();
            if (uuid == null && !state.index().ready()) return message(viewer, "statistics_loading");
        }
        try {
            var view = uuid == null ? null : state.index().profile(uuid);
            if (view == null) return message(viewer, "statistics_unknown_player", name);
            return send(viewer, StatisticsPayload.Kind.PROFILE, view);
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot read mahjong statistics for {}", uuid, failure);
            return message(viewer, "statistics_unavailable");
        }
    }

    private static int leaderboard(ServerPlayer viewer, MahjongVariant variant, int players) {
        State state = STATES.get(viewer.server);
        if (state == null) return message(viewer, "statistics_unavailable");
        if (!allowed(viewer, state)) return message(viewer, "statistics_busy");
        if (!state.index().ready()) return message(viewer, "statistics_loading");
        try {
            return send(viewer, StatisticsPayload.Kind.LEADERBOARD, state.index().leaderboard(variant, players, viewer.getUUID()));
        } catch (RuntimeException failure) {
            LOGGER.warn("Cannot build the {} leaderboard for {} players", variant, players, failure);
            return message(viewer, "statistics_unavailable");
        }
    }

    private static boolean allowed(ServerPlayer viewer, State state) {
        long now = System.nanoTime();
        state.requests().values().removeIf(time -> now - time >= REQUEST_INTERVAL);
        return state.requests().putIfAbsent(viewer.getUUID(), now) == null;
    }

    private static int message(ServerPlayer viewer, String key, Object... args) {
        viewer.sendSystemMessage(Component.translatable("message.mchjong." + key, args));
        return 0;
    }

    private static int send(ServerPlayer viewer, StatisticsPayload.Kind kind, Object view) {
        for (var chunk : StatisticsPayload.split(kind, StatisticsPayload.JSON.toJson(view)))
            viewer.connection.send(PayloadPackets.clientbound(chunk));
        return 1;
    }
}
