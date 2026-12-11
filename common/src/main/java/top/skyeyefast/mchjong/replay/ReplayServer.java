package top.skyeyefast.mchjong.replay;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.network.ChunkedPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RequestLimiter;
import top.skyeyefast.mchjong.advancement.MahjongAdvancements;
import top.skyeyefast.mchjong.stats.StatisticsServer;
import top.skyeyefast.mchjong.world.WorldSettings;

public final class ReplayServer {
    private record State(ReplayStore store, RequestLimiter requests) {}
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();
    private ReplayServer() {}

    private static synchronized State state(MinecraftServer server) {
        return STATES.computeIfAbsent(server, ignored -> new State(new ReplayStore(
            server.getWorldPath(LevelResource.ROOT).resolve("data/mchjong/replays")), new RequestLimiter()));
    }

    public static void prune(MinecraftServer server) {
        state(server).store().pruneOrphanedDeleted();
    }

    public static ReplayStore store(MinecraftServer server) {
        return state(server).store();
    }

    public static void retainOnRemoval(MinecraftServer server, TableSession game) {
        if (!VariantDefinitions.keepsRecords(game.variant())) return;
        boolean saveReplays = WorldSettings.of(server).policy().replaysEnabled();
        StatisticsServer.retainOnRemoval(server, game, saveReplays ? state(server).store() : null);
    }

    /** Failed writes remain in the persisted session queue for retry. */
    public static boolean flush(MinecraftServer server, TableSession game) throws IOException {
        if (!VariantDefinitions.keepsRecords(game.variant())) return false;
        boolean saveReplays = WorldSettings.of(server).policy().replaysEnabled();
        return StatisticsServer.flush(server, game, saveReplays ? state(server).store() : null);
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mchjong")
            .then(Commands.literal("replays").executes(context -> send(context.getSource().getPlayerOrException(), null, false, 0, "", false, "all", "all"))
                .then(Commands.argument("page", IntegerArgumentType.integer(1, 100_001)).executes(context ->
                    send(context.getSource().getPlayerOrException(), null, false, IntegerArgumentType.getInteger(context, "page") - 1, "", false, "all", "all"))
                    .then(Commands.argument("oldest", BoolArgumentType.bool()).executes(context ->
                        send(context.getSource().getPlayerOrException(), null, false, IntegerArgumentType.getInteger(context, "page") - 1,
                            "", BoolArgumentType.getBool(context, "oldest"), "all", "all"))
                        .then(Commands.argument("search", StringArgumentType.string()).executes(context ->
                            send(context.getSource().getPlayerOrException(), null, false, IntegerArgumentType.getInteger(context, "page") - 1,
                                StringArgumentType.getString(context, "search"), BoolArgumentType.getBool(context, "oldest"), "all", "all"))
                            .then(Commands.argument("variant", StringArgumentType.word()).suggests((context, builder) ->
                                    SharedSuggestionProvider.suggest(variantSuggestions(), builder))
                                .executes(context -> send(context.getSource().getPlayerOrException(), null, false,
                                    IntegerArgumentType.getInteger(context, "page") - 1,
                                    StringArgumentType.getString(context, "search"),
                                    BoolArgumentType.getBool(context, "oldest"),
                                    StringArgumentType.getString(context, "variant"), "all"))
                                .then(Commands.argument("completion", StringArgumentType.word()).suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(java.util.List.of("all", "finished", "ongoing"), builder))
                                    .executes(context -> send(context.getSource().getPlayerOrException(), null, false,
                                        IntegerArgumentType.getInteger(context, "page") - 1,
                                        StringArgumentType.getString(context, "search"),
                                        BoolArgumentType.getBool(context, "oldest"),
                                        StringArgumentType.getString(context, "variant"),
                                        StringArgumentType.getString(context, "completion")))))))))
            .then(Commands.literal("replay").then(Commands.argument("match", UuidArgument.uuid()).executes(context ->
                send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), false, 0, "", false, "all", "all"))
                .then(Commands.literal("delete").executes(context ->
                    send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), true, 0, "", false, "all", "all"))
                    .then(Commands.argument("oldest", BoolArgumentType.bool()).executes(context ->
                        send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), true, 0,
                            "", BoolArgumentType.getBool(context, "oldest"), "all", "all"))
                        .then(Commands.argument("search", StringArgumentType.string()).executes(context ->
                            send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), true, 0,
                                StringArgumentType.getString(context, "search"), BoolArgumentType.getBool(context, "oldest"), "all", "all"))
                            .then(Commands.argument("variant", StringArgumentType.word()).suggests((context, builder) ->
                                    SharedSuggestionProvider.suggest(variantSuggestions(), builder))
                                .executes(context -> send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), true, 0,
                                    StringArgumentType.getString(context, "search"), BoolArgumentType.getBool(context, "oldest"),
                                    StringArgumentType.getString(context, "variant"), "all"))
                                .then(Commands.argument("completion", StringArgumentType.word()).suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(java.util.List.of("all", "finished", "ongoing"), builder))
                                    .executes(context -> send(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "match"), true, 0,
                                        StringArgumentType.getString(context, "search"), BoolArgumentType.getBool(context, "oldest"),
                                        StringArgumentType.getString(context, "variant"),
                                        StringArgumentType.getString(context, "completion")))))))))));
    }

    private static java.util.List<String> variantSuggestions() {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of("all"),
            MahjongVariant.values().stream().filter(VariantDefinitions::keepsRecords).map(MahjongVariant::key)).toList();
    }

    /** Replays stay closed while the player is seated in a match in progress, including a paused one. */
    private static boolean seatedInMatch(ServerPlayer player) {
        return player.getVehicle() instanceof top.skyeyefast.mchjong.world.SeatEntity seat
            && player.level().getBlockEntity(seat.tablePos()) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            && table.participantRoom(player) instanceof TableSession session
            && session.lifecycle() == TableSession.Lifecycle.PLAYING && session.seatOf(player.getUUID()) >= 0;
    }

    private static int send(ServerPlayer player, UUID match, boolean remove, int page, String search,
                            boolean oldestFirst, String rawVariant, String rawCompletion) {
        if (!WorldSettings.of(player.level().getServer()).policy().replaysEnabled()) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replays_disabled"));
            return 0;
        }
        if (seatedInMatch(player)) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replays_in_match"));
            return 0;
        }
        State state = state(player.level().getServer());
        if (!state.requests().allow(player.getUUID())) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replay_busy"));
            return 0;
        }
        String variantFilter = rawVariant.equalsIgnoreCase("all") ? "" : rawVariant.toLowerCase(Locale.ROOT);
        ReplayMatch.CompletionFilter completion;
        try {
            completion = ReplayMatch.CompletionFilter.valueOf(rawCompletion.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
            return 0;
        }
        if (search.length() > 80 || variantFilter.length() > 64
            || !variantFilter.isEmpty() && MahjongVariant.values().stream()
                .filter(VariantDefinitions::keepsRecords)
                .noneMatch(v -> v.key().equals(variantFilter))) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
            return 0;
        }
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();
        if (!StatisticsServer.execute(server, () -> executeSend(server, state.store(), playerId, match, remove,
            page, search, oldestFirst, variantFilter, completion))) {
            player.sendSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
            return 0;
        }
        return 1;
    }

    private static void executeSend(MinecraftServer server, ReplayStore store, UUID playerId, UUID match,
                                    boolean remove, int page, String search, boolean oldestFirst,
                                    String variantFilter, ReplayMatch.CompletionFilter completion) {
        try {
            if (remove) store.delete(playerId, match);
            Object value = match == null || remove ? store.list(playerId, page, search, oldestFirst, variantFilter, completion)
                : store.load(playerId, match);
            var kind = match == null || remove ? ChunkedPayload.Kind.REPLAY_INDEX : ChunkedPayload.Kind.REPLAY_MATCH;
            var chunks = ChunkedPayload.split(kind, ReplayCodec.encode(value));
            server.execute(() -> {
                ServerPlayer target = server.getPlayerList().getPlayer(playerId);
                if (target == null || target.connection == null || !target.connection.isAcceptingMessages()) return;
                if (!WorldSettings.of(server).policy().replaysEnabled() || seatedInMatch(target)) return;
                for (var chunk : chunks) target.connection.send(PayloadPackets.clientbound(chunk));
                if (kind == ChunkedPayload.Kind.REPLAY_MATCH) MahjongAdvancements.supply(target, "basics/review_replay");
            });
        } catch (IOException | RuntimeException failure) {
            LoggerFactory.getLogger("mchjong").warn("Cannot {} replay {} for {}", remove ? "delete" : "read", match, playerId, failure);
            server.execute(() -> {
                ServerPlayer target = server.getPlayerList().getPlayer(playerId);
                if (target != null && target.connection != null && target.connection.isAcceptingMessages())
                    target.sendSystemMessage(Component.translatable("message.mchjong.replay_unavailable"));
            });
        }
    }
}
