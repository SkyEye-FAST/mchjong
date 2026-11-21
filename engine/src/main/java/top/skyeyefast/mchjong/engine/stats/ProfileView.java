package top.skyeyefast.mchjong.engine.stats;

import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;

public record ProfileView(UUID uuid, String name, long firstPlayed, long lastPlayed, int totalMatches, List<Entry> entries) {
    public record Entry(MahjongVariant variant, int players, PlayerStatistics.Window window, PlayerStatistics statistics) {}
    public ProfileView { entries = List.copyOf(entries); }
}
