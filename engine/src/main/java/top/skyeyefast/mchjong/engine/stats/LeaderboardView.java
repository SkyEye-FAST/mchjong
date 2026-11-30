package top.skyeyefast.mchjong.engine.stats;

import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;

public record LeaderboardView(MahjongVariant variant, int players, List<Board> boards) {
    public enum Category { MATCHES, AVERAGE_PLACEMENT, FIRST_PLACE_RATE, WIN_RATE, BEST_WIN }
    public record Entry(int position, UUID uuid, String name, double value, int matches) {}
    public record Board(Category category, List<Entry> entries, Entry own) {
        public Board { entries = List.copyOf(entries); }
    }
    public LeaderboardView { boards = List.copyOf(boards); }
}
