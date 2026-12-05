package top.skyeyefast.mchjong.client;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.network.BotAdviceReply;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.PayloadPackets;

/** Client-thread request and reply bridge for consumers of Riichi mahjong advice. */
public final class ClientBotAdvice {
    private static BooleanSupplier canSend = () -> true;
    private static Pending pending;

    private record Pending(UUID requestId, CompletableFuture<BotAdviceReply> future) {}

    private ClientBotAdvice() {}

    public static void initialize(BooleanSupplier capability) {
        canSend = capability;
    }

    /** Sends the request and supersedes any outstanding request. Callers handle expiry and cancellation. */
    public static CompletableFuture<BotAdviceReply> request(BotAdviceRequest request) {
        var connection = Minecraft.getInstance().getConnection();
        if (pending != null) {
            pending.future().cancel(false);
            pending = null;
        }
        if (connection == null || !canSend.getAsBoolean())
            return CompletableFuture.completedFuture(BotAdviceReply.error(request.requestId(), "unavailable"));
        var future = new CompletableFuture<BotAdviceReply>();
        pending = new Pending(request.requestId(), future);
        connection.send(PayloadPackets.serverbound(request));
        return future;
    }

    public static void receive(BotAdviceReply reply) {
        if (pending == null || !pending.requestId().equals(reply.requestId())) return;
        var received = pending;
        pending = null;
        received.future().complete(reply);
    }
}
