package top.skyeyefast.mchjong.client;

import com.mojang.brigadier.arguments.StringArgumentType;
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
import top.skyeyefast.mchjong.network.ChunkedPayload;
import top.skyeyefast.mchjong.network.ChunkedTransfer;
import top.skyeyefast.mchjong.stats.StatisticsServer;

public final class ClientStatistics {
    private static final ChunkedTransfer TRANSFER = new ChunkedTransfer();
    private static ClientPacketListener connection;

    private ClientStatistics() {}

    public static void profile(String nameOrEmpty) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) listener.sendCommand(nameOrEmpty.isEmpty() ? "mchjong profile"
            : "mchjong profile " + StringArgumentType.escapeIfRequired(nameOrEmpty));
    }

    public static void leaderboard(MahjongVariant variant, int players) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) listener.sendCommand("mchjong leaderboard " + variant.key() + " " + players);
    }

    public static void tick() {
        var current = Minecraft.getInstance().getConnection();
        if (connection != current) {
            TRANSFER.reset();
            connection = current;
        }
        TRANSFER.expire(Util.getMillis());
    }

    public static void receive(ChunkedPayload chunk) {
        tick();
        if (connection == null) return;
        var client = Minecraft.getInstance();
        try {
            var completed = TRANSFER.accept(chunk, Util.getMillis());
            if (completed == null) return;
            Screen parent = client.screen;
            if (parent instanceof ProfileScreen profile) parent = profile.parent();
            else if (parent instanceof LeaderboardScreen leaderboard) parent = leaderboard.parent();
            switch (completed.kind()) {
                case STATISTICS_PROFILE -> client.setScreen(new ProfileScreen(parent,
                    Objects.requireNonNull(StatisticsServer.JSON.fromJson(completed.text(), ProfileView.class))));
                case STATISTICS_LEADERBOARD -> client.setScreen(new LeaderboardScreen(parent,
                    Objects.requireNonNull(StatisticsServer.JSON.fromJson(completed.text(), LeaderboardView.class))));
                default -> throw new IllegalArgumentException("Unexpected statistics chunk kind: " + completed.kind());
            }
        } catch (RuntimeException failure) {
            TRANSFER.reset();
            LoggerFactory.getLogger("mchjong").warn("Rejected invalid statistics transfer", failure);
            client.gui.getChat().addClientSystemMessage(Component.translatable("message.mchjong.statistics_unavailable"));
        }
    }
}
