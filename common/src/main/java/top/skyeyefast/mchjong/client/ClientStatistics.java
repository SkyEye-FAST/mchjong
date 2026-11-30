package top.skyeyefast.mchjong.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.network.StatisticsPayload;

public final class ClientStatistics {
    private static ClientPacketListener connection;
    private static UUID transfer;
    private static StatisticsPayload.Kind kind;
    private static int next;
    private static int parts;
    private static long started;
    private static StringBuilder text = new StringBuilder();

    private ClientStatistics() {}

    public static void profile(String nameOrEmpty) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) listener.sendCommand(nameOrEmpty.isEmpty() ? "mchjong profile"
            : "mchjong profile " + StringArgumentType.escapeIfRequired(nameOrEmpty));
    }

    public static void leaderboard(MahjongVariant variant, int players) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) listener.sendCommand("mchjong leaderboard " + variant.name().toLowerCase(Locale.ROOT) + " " + players);
    }

    public static void tick() {
        var current = Minecraft.getInstance().getConnection();
        if (connection != current || transfer != null && Util.getMillis() - started >= 30_000) reset();
        connection = current;
    }

    public static void receive(StatisticsPayload chunk) {
        tick();
        if (connection == null) return;
        var client = Minecraft.getInstance();
        try {
            if (chunk.part() == 0) {
                reset();
                transfer = chunk.transfer();
                kind = chunk.kind();
                parts = chunk.parts();
                started = Util.getMillis();
            }
            if (!chunk.transfer().equals(transfer) || chunk.kind() != kind || chunk.part() != next || chunk.parts() != parts)
                throw new IllegalArgumentException("Statistics chunks arrived out of sequence");
            text.append(chunk.text());
            if (++next < parts) return;
            Screen parent = client.screen;
            if (parent instanceof ProfileScreen profile) parent = profile.parent();
            else if (parent instanceof LeaderboardScreen leaderboard) parent = leaderboard.parent();
            String document = text.toString();
            reset();
            switch (chunk.kind()) {
                case PROFILE -> client.setScreen(new ProfileScreen(parent,
                    Objects.requireNonNull(StatisticsPayload.JSON.fromJson(document, ProfileView.class))));
                case LEADERBOARD -> client.setScreen(new LeaderboardScreen(parent,
                    Objects.requireNonNull(StatisticsPayload.JSON.fromJson(document, LeaderboardView.class))));
            }
        } catch (RuntimeException failure) {
            reset();
            LoggerFactory.getLogger("mchjong").warn("Rejected invalid statistics transfer", failure);
            client.gui.getChat().addClientSystemMessage(Component.translatable("message.mchjong.statistics_unavailable"));
        }
    }

    private static void reset() {
        transfer = null;
        kind = null;
        next = parts = 0;
        text = new StringBuilder();
    }
}
