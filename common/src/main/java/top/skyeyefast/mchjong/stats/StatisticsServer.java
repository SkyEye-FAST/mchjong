package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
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
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.network.ChunkedPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RequestLimiter;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.replay.ReplayServer;
import top.skyeyefast.mchjong.replay.ReplayStore;

public final class StatisticsServer {
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final Map<MinecraftServer, State> STATES = new ConcurrentHashMap<>();

    // JSON null carries the undefined draw-readiness rate.
    private static final TypeAdapter<Double> JSON_DOUBLE = new TypeAdapter<>() {
        @Override public void write(JsonWriter out, Double value) throws IOException {
            if (value.isNaN()) out.nullValue();
            else out.value(value);
        }

        @Override public Double read(JsonReader in) throws IOException {
            if (in.peek() != JsonToken.NULL) return in.nextDouble();
            in.nextNull();
            return Double.NaN;
        }
    };
    public static final Gson JSON = TableNetworking.JSON.newBuilder().serializeNulls()
        .registerTypeAdapter(double.class, JSON_DOUBLE)
        .registerTypeAdapter(Double.class, JSON_DOUBLE).create();

    private record State(StatisticsStore store, StatisticsIndex index, RequestLimiter requests,
                         StatisticsPersistence persistence, ScheduledExecutorService worker) {}

    private StatisticsServer() {}

    public static void start(MinecraftServer server) {
        var data = server.getWorldPath(LevelResource.ROOT).resolve("data/mchjong");
        var store = new StatisticsStore(data.resolve("statistics"), TableNetworking.JSON);
        var index = new StatisticsIndex(store);
        var worker = Executors.newSingleThreadScheduledExecutor(task -> new Thread(task, "mchjong-statistics"));
        var persistence = new StatisticsPersistence(data, TableNetworking.JSON, store, index, server::execute, worker,
            ReplayServer.store(server));
        persistence.cleanTemporaries(data);
        STATES.put(server, new State(store, index, new RequestLimiter(), persistence, worker));
        worker.execute(() -> ReplayServer.prune(server));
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

    public static boolean execute(MinecraftServer server, Runnable task) {
        State state = STATES.get(server);
        if (state == null || state.worker().isShutdown()) return false;
        try {
            state.worker().execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            return false;
        }
    }

    public static void retainOnRemoval(MinecraftServer server, TableSession game) {
        retainOnRemoval(server, game, null);
    }

    public static void retainOnRemoval(MinecraftServer server, TableSession game, ReplayStore replays) {
        State state = STATES.get(server);
        if (state == null) {
            for (var match : game.pendingReplays())
                StatisticsPersistence.logRemovalFailure(match, new IOException("Mahjong statistics have not started"));
            return;
        }
        state.persistence().retainOnRemoval(game, replays);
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
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var counts = VariantDefinitions.seatCounts(variant);
            int largest = counts.get(counts.size() - 1);
            leaderboard.then(Commands.literal(variant.key())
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
        if (!state.requests().allow(viewer.getUUID())) return message(viewer, "statistics_busy");
        UUID uuid = viewer.getUUID();
        String name = target == null ? viewer.getGameProfile().getName() : target;
        if (target != null) {
            var online = viewer.server.getPlayerList().getPlayerByName(target);
            uuid = online == null ? state.index().find(target) : online.getUUID();
            if (uuid == null && !state.index().ready()) return message(viewer, "statistics_loading");
        }
        if (uuid == null) return message(viewer, "statistics_unknown_player", name);
        ProfileView cached = state.index().cachedProfile(uuid);
        if (cached != null) return send(viewer, ChunkedPayload.Kind.STATISTICS_PROFILE, cached);
        UUID targetId = uuid;
        UUID viewerId = viewer.getUUID();
        MinecraftServer server = viewer.server;
        if (!execute(server, () -> loadProfile(server, state, viewerId, targetId, name)))
            return message(viewer, "statistics_unavailable");
        return 1;
    }

    private static void loadProfile(MinecraftServer server, State state, UUID viewerId, UUID targetId, String name) {
        try {
            var archive = state.store().load(targetId);
            ProfileView view = archive == null ? null : StatisticsIndex.buildProfile(targetId, archive);
            var chunks = view == null ? null
                : ChunkedPayload.split(ChunkedPayload.Kind.STATISTICS_PROFILE, JSON.toJson(view));
            server.execute(() -> {
                if (view != null) state.index().cacheProfile(targetId, view);
                ServerPlayer recipient = server.getPlayerList().getPlayer(viewerId);
                if (recipient == null || recipient.connection == null || !recipient.connection.isAcceptingMessages()) return;
                if (chunks == null) message(recipient, "statistics_unknown_player", name);
                else for (var chunk : chunks) recipient.connection.send(PayloadPackets.clientbound(chunk));
            });
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot read mahjong statistics for {}", targetId, failure);
            server.execute(() -> {
                ServerPlayer recipient = server.getPlayerList().getPlayer(viewerId);
                if (recipient != null && recipient.connection != null && recipient.connection.isAcceptingMessages())
                    message(recipient, "statistics_unavailable");
            });
        }
    }

    private static int leaderboard(ServerPlayer viewer, MahjongVariant variant, int players) {
        if (!VariantDefinitions.keepsRecords(variant)) return message(viewer, "statistics_unavailable");
        State state = STATES.get(viewer.server);
        if (state == null) return message(viewer, "statistics_unavailable");
        if (!state.requests().allow(viewer.getUUID())) return message(viewer, "statistics_busy");
        if (!state.index().ready()) return message(viewer, "statistics_loading");
        try {
            return send(viewer, ChunkedPayload.Kind.STATISTICS_LEADERBOARD,
                state.index().leaderboard(variant, players, viewer.getUUID()));
        } catch (RuntimeException failure) {
            LOGGER.warn("Cannot build the {} leaderboard for {} players", variant, players, failure);
            return message(viewer, "statistics_unavailable");
        }
    }

    private static int message(ServerPlayer viewer, String key, Object... args) {
        viewer.sendSystemMessage(Component.translatable("message.mchjong." + key, args));
        return 0;
    }

    private static int send(ServerPlayer viewer, ChunkedPayload.Kind kind, Object view) {
        for (var chunk : ChunkedPayload.split(kind, JSON.toJson(view)))
            viewer.connection.send(PayloadPackets.clientbound(chunk));
        return 1;
    }
}
