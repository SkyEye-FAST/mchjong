package top.skyeyefast.mchjong.network;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.world.BotServiceClient;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Handles advice on the server game thread and keeps one pending service request per player. */
public final class BotAdviceNetworking {
    private static final Map<UUID, CompletableFuture<HttpResponse<String>>> PENDING = new HashMap<>();
    private static final RequestLimiter REQUESTS = new RequestLimiter();

    private BotAdviceNetworking() {}

    public static void receive(ServerPlayer player, BotAdviceRequest request) {
        UUID actor = player.getUUID();
        if (!REQUESTS.allow(actor)) {
            send(player, BotAdviceReply.error(request.requestId(), "busy"));
            return;
        }
        var previous = PENDING.remove(actor);
        if (previous != null) previous.cancel(true);
        RiichiSession session = seatedSession(player, request);
        if (session == null) return;
        var game = session.game();
        if (!current(session, request)) {
            send(player, BotAdviceReply.error(request.requestId(), "stale"));
            return;
        }
        var position = game.advicePosition(actor);
        if (position == null) {
            send(player, BotAdviceReply.error(request.requestId(), game.adviceWaiting(actor) ? "waiting" : "unavailable"));
            return;
        }
        if (request.botId().isEmpty()) {
            send(player, BotAdviceReply.position(request.requestId(), position));
            return;
        }
        String error = BotServiceClient.adviceError(request.botId(), game.rules());
        if (error != null) {
            send(player, BotAdviceReply.error(request.requestId(), error));
            return;
        }
        var issued = position.forBot(request.botId(), position.sessionId());
        var server = player.serverLevel().getServer();
        var future = BotServiceClient.requestDecision(issued);
        PENDING.put(actor, future);
        future.whenComplete((response, failure) -> server.execute(() -> {
            if (!PENDING.remove(actor, future) || server.getPlayerList().getPlayer(actor) != player) return;
            var latest = seatedSession(player, request);
            if (latest == null) return;
            var livePosition = current(latest, request) && latest.game() == game ? game.advicePosition(actor) : null;
            if (livePosition == null || livePosition.seat() != issued.seat()
                || !livePosition.legalActions().equals(issued.legalActions())) {
                send(player, BotAdviceReply.error(request.requestId(), "stale"));
                return;
            }
            BotAdviceReply reply;
            try {
                reply = failure == null
                    ? BotAdviceReply.action(request.requestId(), BotServiceClient.decisionIndex(issued, response))
                    : BotAdviceReply.error(request.requestId(), BotServiceClient.decisionError(failure));
            } catch (RuntimeException invalid) {
                reply = BotAdviceReply.error(request.requestId(), BotServiceClient.decisionError(invalid));
            }
            send(player, reply);
        }));
    }

    private static RiichiSession seatedSession(ServerPlayer player, BotAdviceRequest request) {
        if (!TableNetworking.canReach(player, request.pos())
            || !(player.serverLevel().getBlockEntity(request.pos()) instanceof MahjongTableBlockEntity table)) return null;
        var session = table.participantSession(player);
        return session != null && session.viewerSeat(player.getUUID()) >= 0 ? session : null;
    }

    private static boolean current(RiichiSession session, BotAdviceRequest request) {
        return session.game() != null && session.tableId().equals(request.tableId())
            && session.incarnation().equals(request.incarnation()) && session.game().decision() == request.decision();
    }

    private static void send(ServerPlayer player, BotAdviceReply reply) {
        player.connection.send(PayloadPackets.clientbound(reply));
    }
}
