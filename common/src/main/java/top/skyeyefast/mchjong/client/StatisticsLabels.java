package top.skyeyefast.mchjong.client;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;

/** Labels and value formats for statistics, using each variant's own words for wins and discarders. */
final class StatisticsLabels {
    record Group(MahjongVariant variant, int players) {}

    private StatisticsLabels() {}

    static List<Group> groups() {
        return ClientVariantDefinitions.available().stream()
            .filter(definition -> VariantDefinitions.keepsRecords(definition.variant()))
            .flatMap(definition -> VariantDefinitions.seatCounts(definition.variant())
                .stream().sorted(Comparator.reverseOrder()).map(players -> new Group(definition.variant(), players))).toList();
    }

    private static String key(MahjongVariant variant) { return ClientVariantDefinitions.get(variant).key(); }

    /** The variant name, with the player count for Riichi mahjong, which has three-player and four-player tables. */
    static Component variantName(MahjongVariant variant, int players) {
        return ClientVariantDefinitions.get(variant).statisticsName(players);
    }

    static Component term(String name, MahjongVariant variant) {
        return Component.translatable("profile.mchjong." + name + "." + key(variant));
    }

    static Component selfDraw(MahjongVariant variant) {
        return ClientVariantDefinitions.get(variant).selfDraw();
    }

    static Component discardWin(MahjongVariant variant) {
        return ClientVariantDefinitions.get(variant).discardWin();
    }

    /** A scoring pattern recorded in a summary: Riichi yaku names, MCR and Sichuan ids, Taiwanese award ids. */
    static Component pattern(MahjongVariant variant, String id, YakuSet.Text custom) {
        if (custom != null) return ClientYakuSets.text(custom);
        return ClientVariantDefinitions.get(variant).pattern(id);
    }

    static Component pattern(MahjongVariant variant, PlayerStatistics.PatternCount pattern) {
        return pattern(variant, pattern.id(), pattern.customName());
    }

    static String percent(double fraction) {
        return Double.isNaN(fraction) ? "—" : String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }

    static String decimal(double value, int places) {
        return Double.isNaN(value) || Double.isInfinite(value) ? "—" : String.format(Locale.ROOT, "%." + places + "f", value);
    }

    static Component category(LeaderboardView.Category category, MahjongVariant variant) {
        return switch (category) {
            case MATCHES -> Component.translatable("profile.mchjong.matches_label");
            case AVERAGE_PLACEMENT -> Component.translatable("profile.mchjong.average_placement");
            case FIRST_PLACE_RATE -> Component.translatable("profile.mchjong.first_place_rate");
            case WIN_RATE -> term("win_rate", variant);
            case BEST_WIN -> term("best_win", variant);
        };
    }

    static String value(LeaderboardView.Category category, double value) {
        return switch (category) {
            case MATCHES, BEST_WIN -> Long.toString(Math.round(value));
            case AVERAGE_PLACEMENT -> decimal(value, 2);
            case FIRST_PLACE_RATE, WIN_RATE -> percent(value);
        };
    }

    /** The qualification shown under a leaderboard whose ranking needs a minimum sample. */
    static Component requirement(LeaderboardView.Category category, MahjongVariant variant) {
        return switch (category) {
            case AVERAGE_PLACEMENT, FIRST_PLACE_RATE -> Component.translatable("leaderboard.mchjong.requirement.matches", 10);
            case WIN_RATE -> Component.translatable("leaderboard.mchjong.requirement.hands." + key(variant), 100);
            default -> Component.empty();
        };
    }
}
