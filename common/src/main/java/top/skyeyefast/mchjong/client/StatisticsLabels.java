package top.skyeyefast.mchjong.client;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.YakuCatalog;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;

/** Labels and value formats for statistics, using each variant's own words for wins and discarders. */
final class StatisticsLabels {
    private StatisticsLabels() {}

    static String key(MahjongVariant variant) { return variant.name().toLowerCase(Locale.ROOT); }

    /** The variant name, with the player count for Riichi mahjong, which has three-player and four-player tables. */
    static Component variantName(MahjongVariant variant, int players) {
        return variant == MahjongVariant.RIICHI ? Component.translatable("profile.mchjong.riichi_players", players)
            : Component.translatable("variant.mchjong." + key(variant));
    }

    static Component term(String name, MahjongVariant variant) {
        return Component.translatable("profile.mchjong." + name + "." + key(variant));
    }

    static Component selfDraw(MahjongVariant variant) {
        return Component.translatable(variant == MahjongVariant.RIICHI ? "result.mchjong.tsumo" : "sichuan.mchjong.self_draw");
    }

    static Component discardWin(MahjongVariant variant) {
        return switch (variant) {
            case RIICHI -> Component.translatable("result.mchjong.ron");
            case TAIWAN -> Component.translatable("profile.mchjong.discard_win.taiwan");
            default -> Component.translatable("sichuan.mchjong.discard_win");
        };
    }

    /** A scoring pattern recorded in a summary: Riichi yaku names, MCR and Sichuan ids, Taiwanese award ids. */
    static Component pattern(MahjongVariant variant, String id, YakuSet.Text custom) {
        if (custom != null) return ClientYakuSets.text(custom);
        return switch (variant) {
            case RIICHI -> Component.translatable(YakuCatalog.translationKey(id));
            case MCR -> Component.translatable("mcr.mchjong.fan." + id);
            case SICHUAN -> Component.translatable("sichuan.mchjong.fan." + id);
            case TAIWAN -> id.startsWith("mchjong:taiwan/")
                ? Component.translatable("taiwan.mchjong.pattern." + id.substring("mchjong:taiwan/".length()))
                : Component.literal(id);
        };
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
