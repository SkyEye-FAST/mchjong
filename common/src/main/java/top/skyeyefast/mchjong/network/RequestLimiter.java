package top.skyeyefast.mchjong.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player 500 ms rate limiter for server-thread request handlers. */
public final class RequestLimiter {
    private static final long INTERVAL_NANOS = 500_000_000L;
    private final Map<UUID, Long> requests = new HashMap<>();

    public boolean allow(UUID player) {
        long now = System.nanoTime();
        requests.values().removeIf(time -> now - time >= INTERVAL_NANOS);
        return requests.putIfAbsent(player, now) == null;
    }
}
