package top.skyeyefast.mchjong.world;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.BotPosition;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSession;

/** Nonblocking server-thread bridge to the administrator-configured bot service. */
public final class BotServiceClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final Gson JSON = new GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static volatile Settings settings;
    private static List<ExternalBot> bots = List.of();
    private static String discoveryError;
    private static Path configDirectory;
    private static CompletableFuture<Settings> configuration;
    private static CompletableFuture<HttpResponse<String>> discoveryRequest;
    private static CompletableFuture<List<ExternalBot>> discovery;
    private static long retryAt;
    private static int retrySeconds = 10;
    private Settings seatSettings;
    private final UUID sessionId = UUID.randomUUID();
    private final Pending[] pending = new Pending[4];
    private final long[] failedDecision = new long[4];
    private final int[] failedHand = new int[4];
    private final String[] errors = new String[4];
    private final String[] selectedBots = new String[4];

    private record Settings(URI endpoint, Duration timeout, boolean advice) {}
    private record Config(String endpoint, int timeoutMs, boolean advice) {}
    private record Answer(int protocolVersion, String botId, UUID tableId, UUID sessionId,
                          int handNumber, int seat, long decision, int actionIndex) {}
    private record Pending(BotPosition position, CompletableFuture<HttpResponse<String>> future) {}

    public static void load(Path directory) {
        configDirectory = directory;
        reload();
    }

    public static void reload() {
        resetDiscovery();
        if (configDirectory == null) return;
        Path file = configDirectory.resolve("mchjong/bot-service.json");
        configuration = CompletableFuture.supplyAsync(() -> readSettings(file));
    }

    public static void stop() {
        configDirectory = null;
        resetDiscovery();
    }

    private static void resetDiscovery() {
        if (configuration != null) configuration.cancel(false);
        if (discovery != null) discovery.cancel(false);
        if (discoveryRequest != null) discoveryRequest.cancel(true);
        configuration = null;
        discovery = null;
        discoveryRequest = null;
        settings = null;
        bots = List.of();
        discoveryError = null;
        retryAt = 0;
        retrySeconds = 10;
    }

    private static Settings readSettings(Path file) {
        try {
            Config config = JSON.fromJson(Files.readString(file), Config.class);
            if (config == null || config.endpoint() == null || config.endpoint().isBlank()
                || config.timeoutMs() < 100 || config.timeoutMs() > 60_000)
                throw new IllegalArgumentException("endpoint and timeout_ms (100–60000) are required");
            URI endpoint = URI.create(config.endpoint().replaceAll("/+$", ""));
            if (!("http".equals(endpoint.getScheme()) || "https".equals(endpoint.getScheme()))
                || endpoint.getHost() == null || endpoint.getUserInfo() != null || endpoint.getQuery() != null
                || endpoint.getFragment() != null)
                throw new IllegalArgumentException("invalid Bot Service endpoint");
            return new Settings(endpoint, Duration.ofMillis(config.timeoutMs()), config.advice());
        } catch (NoSuchFileException missing) {
            return null;
        } catch (IOException failure) {
            throw new CompletionException(failure);
        }
    }

    public static void tick() {
        if (configuration != null && configuration.isDone()) {
            try {
                settings = configuration.join();
                if (settings != null) discover(settings);
            } catch (RuntimeException failure) {
                discoveryError = "configuration";
                LOGGER.warn("Invalid Bot Service configuration in {}", configDirectory, failure);
            } finally {
                configuration = null;
            }
        }
        if (discovery != null && discovery.isDone()) {
            try {
                bots = discovery.join();
                discoveryError = null;
                retrySeconds = 10;
            } catch (RuntimeException failure) {
                Throwable cause = failure instanceof CompletionException ? failure.getCause() : failure;
                discoveryError = cause instanceof IllegalStateException && cause.getMessage() != null && cause.getMessage().contains("protocol")
                    ? "incompatible_protocol" : "unavailable";
                retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(retrySeconds);
                retrySeconds = Math.min(60, retrySeconds * 2);
                LOGGER.warn("Bot Service discovery failed", cause);
            } finally {
                discovery = null;
                discoveryRequest = null;
            }
        }
        if (settings != null && discovery == null && "unavailable".equals(discoveryError)
            && System.nanoTime() - retryAt >= 0) discover(settings);
    }

    private static void discover(Settings configured) {
        discoveryError = "discovering";
        var request = HttpRequest.newBuilder(URI.create(configured.endpoint() + "/v1/bots"))
            .timeout(configured.timeout()).GET().build();
        discoveryRequest = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        discovery = discoveryRequest.thenApplyAsync(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
            return parseBots(response.body());
        });
    }

    public static List<ExternalBot> parseBots(String body) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        if (!root.has("protocol_version") || root.get("protocol_version").getAsInt() != 1)
            throw new IllegalStateException("incompatible Bot Service protocol version");
        var found = new ArrayList<ExternalBot>();
        var ids = new HashSet<String>();
        for (var element : root.getAsJsonArray("bots")) {
            JsonObject value = element.getAsJsonObject();
            var presets = new ArrayList<RiichiPreset>();
            for (var preset : value.getAsJsonArray("presets")) presets.add(RiichiPreset.valueOf(preset.getAsString()));
            var bot = new ExternalBot(value.get("id").getAsString(), value.get("name").getAsString(),
                value.get("player_count").getAsInt(), presets);
            if (!ids.add(bot.id())) throw new IllegalArgumentException("Duplicate Bot Service ID");
            found.add(bot);
        }
        return List.copyOf(found);
    }

    public static List<ExternalBot> availableBots() { return bots; }
    private static boolean adviceEnabled() { return settings != null && settings.advice(); }
    public static String requestBody(BotPosition position) { return JSON.toJson(position); }

    public static int validatedIndex(BotPosition issued, String body) {
        JsonObject fields = JsonParser.parseString(body).getAsJsonObject();
        for (String required : List.of("protocol_version", "bot_id", "table_id", "session_id",
            "hand_number", "seat", "decision", "action_index"))
            if (!fields.has(required) || fields.get(required).isJsonNull())
                throw new IllegalStateException("Bot Service omitted " + required);
        if (fields.has("action_id") && !fields.get("action_id").isJsonNull())
            throw new IllegalStateException("Bot Service supplied an unknown action ID");
        Answer answer = JSON.fromJson(body, Answer.class);
        if (answer == null || answer.protocolVersion() != 1)
            throw new IllegalStateException("incompatible Bot Service protocol version");
        if (!issued.botId().equals(answer.botId())
            || !issued.tableId().equals(answer.tableId()) || !issued.sessionId().equals(answer.sessionId())
            || issued.handNumber() != answer.handNumber() || issued.seat() != answer.seat()
            || issued.decision() != answer.decision()
            || answer.actionIndex() < 0 || answer.actionIndex() >= issued.legalActions().size())
            throw new IllegalStateException("Bot service returned a mismatched or illegal action");
        return answer.actionIndex();
    }

    /** Returns the service's availability for advice from the requested bot. */
    public static String adviceError(String botId, RiichiRules rules) {
        Settings configured = settings;
        if (configured == null || !configured.advice()) return "disabled";
        if ("incompatible_protocol".equals(discoveryError)) return discoveryError;
        return bots.stream().anyMatch(bot -> bot.id().equals(botId) && bot.supports(rules))
            ? null : "unavailable";
    }

    /** Sends a decision independently of the table's seat-bot request queues. */
    public static CompletableFuture<HttpResponse<String>> requestDecision(BotPosition position) {
        Settings configured = settings;
        HttpRequest request = HttpRequest.newBuilder(URI.create(configured.endpoint() + "/v1/decisions"))
            .timeout(configured.timeout()).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody(position))).build();
        var exchange = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var result = exchange.thenApply(response -> {
            if (settings != configured) throw new IllegalStateException("Bot Service configuration changed");
            return response;
        });
        result.whenComplete((response, failure) -> {
            if (result.isCancelled()) exchange.cancel(true);
        });
        return result;
    }

    public static int decisionIndex(BotPosition position, HttpResponse<String> response) {
        if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
        return validatedIndex(position, response.body());
    }

    public static String decisionError(Throwable failure) {
        Throwable reason = failure instanceof CompletionException ? failure.getCause() : failure;
        String message = reason.getMessage();
        if (reason instanceof HttpTimeoutException || "HTTP 504".equals(message)) return "timeout";
        if (reason instanceof IllegalStateException && message != null
            && (message.contains("protocol") || message.equals("HTTP 400"))) return "incompatible_protocol";
        if ("HTTP 503".equals(message) || reason instanceof IOException) return "unavailable";
        return "invalid_response";
    }

    BotServiceState state(RiichiSession game) {
        var seatErrors = new ArrayList<String>();
        for (int seat = 0; seat < game.rules().players(); seat++) {
            String id = game.externalBotId(seat);
            seatErrors.add(id == null ? null : errors[seat] != null ? errors[seat]
                : bots.stream().noneMatch(bot -> bot.id().equals(id) && bot.supports(game.rules())) ? "unavailable" : null);
        }
        var hand = game.game();
        return new BotServiceState(discoveryError, seatErrors, adviceEnabled(),
            adviceEnabled() && !bots.isEmpty() && hand != null && hand.advicePositionReady());
    }

    void tick(RiichiSession session) {
        if (seatSettings != settings) {
            seatSettings = settings;
            for (int seat = 0; seat < pending.length; seat++) {
                if (pending[seat] != null) pending[seat].future().cancel(true);
                pending[seat] = null;
                errors[seat] = null;
            }
        }
        RiichiGame game = session.game();
        for (int seat = 0; seat < session.rules().players(); seat++) {
            String selected = session.externalBotId(seat);
            if (!java.util.Objects.equals(selectedBots[seat], selected)) {
                selectedBots[seat] = selected;
                errors[seat] = null;
            }
            BotPosition position = game == null ? null : game.botPosition(seat, sessionId);
            Pending current = pending[seat];
            if (current != null && (position == null || current.position().decision() != position.decision()
                || current.position().handNumber() != position.handNumber()
                || !current.position().botId().equals(position.botId()))) {
                current.future().cancel(true);
                pending[seat] = null;
                current = null;
            }
            if (position == null) continue;
            if (failedHand[seat] != position.handNumber() || failedDecision[seat] != position.decision()) errors[seat] = null;
            if (current != null && current.future().isDone()) {
                if (!game.externalActionReady()) continue;
                pending[seat] = null;
                try {
                    if (!game.actBot(seat, position.decision(), decisionIndex(position, current.future().join())))
                        throw new IllegalStateException("Decision expired");
                    errors[seat] = null;
                    continue;
                } catch (RuntimeException failure) {
                    LOGGER.warn("Bot Service decision failed for table {} seat {}", game.tableId(), seat, failure);
                    failedHand[seat] = position.handNumber();
                    failedDecision[seat] = position.decision();
                    errors[seat] = decisionError(failure);
                }
            }
            Settings configured = settings;
            if (pending[seat] != null || errors[seat] != null || configured == null
                || bots.stream().noneMatch(bot -> bot.id().equals(position.botId()) && bot.supports(game.rules()))) continue;
            pending[seat] = new Pending(position, requestDecision(position));
        }
    }
}
