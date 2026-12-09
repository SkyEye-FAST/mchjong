package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stable recording IDs derived from the scored receipt, never from translated text. */
public final class ScoreAnnouncements {
    public static final int MAX_VOICE_MILLIS = 8000;
    private static final List<String> ORDER = List.of(
        "Richi", "WRichi", "Ippatsu", "Chankan", "Rinshan", "Haitei", "Houtei", "Tsumo",
        "Pinhu", "Ipe", "Ryanpe", "Chitoi", "Haku", "Hatsu", "Chun", "SelfWind", "RoundWind",
        "Tanyao", "Chanta", "Ittsu", "Sanshoku", "Sandoko", "Sankantsu", "Toitoi", "Sananko",
        "Shosangen", "Honroto", "Junchan", "Honitsu", "Chinitsu", "Renhou", "Nagashi",
        "Tenhou", "Chihou", "Daisangen", "Suanko", "Tsuiso", "Lyuiso", "Chinroto", "Kokushi",
        "Shousushi", "Sukantsu", "Churen", "ChurenNineWaiting", "SuankoTanki", "KokushiThirteenWaiting", "Daisushi");
    private static final List<String> WINDS = List.of("east", "south", "west", "north");
    public record Row(String translationKey, int han, String voice, String awardId) {}
    public static final Map<String, String> SUBTITLES;
    static {
        var subtitles = new LinkedHashMap<String, String>();
        YakuCatalog.allTranslationKeys().stream().sorted()
            .filter(key -> !key.equals("yaku.mchjong.seat_wind") && !key.equals("yaku.mchjong.round_wind")).forEach(key ->
            subtitles.put("yaku." + key.substring("yaku.mchjong.".length()), key));
        for (String wind : WINDS) {
            subtitles.put("yaku.seat_wind_" + wind, "yaku.mchjong.seat_wind");
            subtitles.put("yaku.round_wind_" + wind, "yaku.mchjong.round_wind");
        }
        subtitles.put("yaku.dora", "yaku.mchjong.dora");
        for (int count = 2; count <= 12; count++) subtitles.put("yaku.dora_" + count, "yaku.mchjong.dora");
        subtitles.put("yaku.dora_many", "yaku.mchjong.dora");
        for (String limit : List.of("mangan", "haneman", "baiman", "sanbaiman", "kazoe_yakuman", "yakuman",
                "yakuman_2", "yakuman_3", "yakuman_4", "yakuman_5", "yakuman_6"))
            subtitles.put("score." + limit, "score.mchjong." + limit);
        SUBTITLES = Collections.unmodifiableMap(subtitles);
    }

    private ScoreAnnouncements() {}

    public static String yaku(String name) {
        if (name.contains(":")) return null;
        return "yaku." + YakuCatalog.translationKey(name).substring("yaku.mchjong.".length());
    }

    /** One shared receipt order for the visible rows and their recordings. */
    public static List<Row> rows(RiichiView view, RiichiView.Win win) {
        var score = win.score();
        var player = view.seats().get(win.seat());
        int red = 0, north = 0, ura = 0;
        if (score.yakuman() == 0 && score.dora() > 0) {
            var tiles = new ArrayList<>(player.hand());
            if (win.tile() >= 0 && tiles.size() + player.melds().size() * 3 == 13) tiles.add(win.tile());
            player.melds().forEach(meld -> tiles.addAll(meld.tiles()));
            tiles.addAll(player.norths());
            red = (int) tiles.stream().filter(Tile::red).count();
            north = player.norths().size();
            if (view.rules().uraDora() && player.riichi()) {
                for (int i = 0; i < 5; i++) {
                    int index = view.wall().size() - 6 - 2 * i;
                    if (index >= 0 && view.wall().get(index) >= 0) {
                        int kind = Tile.doraAfter(Tile.kind(view.wall().get(index)), view.rules().sanma());
                        ura += (int) tiles.stream().filter(tile -> Tile.kind(tile) == kind).count();
                    }
                }
            }
        }
        int players = view.rules().players();
        return rows(score, score.dora() - red - north - ura, red, north, ura,
            Math.floorMod(win.seat() - view.dealer(), players), view.round() / players);
    }

    /**
     * Receipt rows of a scored hand whose bonus tiles the caller has already counted: its yaku in announcement order
     * (only the yakuman of a yakuman hand), then the plain, red, extracted north and ura dora. The wind indexes, 0 for
     * east, choose the seat and round wind recordings.
     */
    public static List<Row> rows(HandScore score, int dora, int red, int north, int ura, int seatWind, int roundWind) {
        var result = new ArrayList<Row>();
        score.yaku().stream().filter(value -> score.yakuman() == 0 || value.yakuman())
            .sorted(Comparator.comparingInt((HandScore.Yaku value) -> {
                int index = ORDER.indexOf(value.name());
                return index < 0 ? ORDER.size() : index;
            }).thenComparing(HandScore.Yaku::name)).forEach(value -> {
                String voice = switch (value.name()) {
                    case "SelfWind" -> "yaku.seat_wind_" + WINDS.get(seatWind);
                    case "RoundWind" -> "yaku.round_wind_" + WINDS.get(roundWind);
                    default -> yaku(value.name());
                };
                result.add(new Row(YakuCatalog.translationKey(value.name()), value.yakuman() ? 0 : value.han(), voice, value.name()));
            });
        if (score.yakuman() == 0) {
            bonus(result, "dora", dora);
            bonus(result, "red_dora", red);
            bonus(result, "nuki_dora", north);
            bonus(result, "ura_dora", ura);
        }
        return List.copyOf(result);
    }

    private static void bonus(List<Row> rows, String name, int count) {
        if (count > 0) rows.add(new Row("yaku.mchjong." + name, count,
            "yaku.dora" + (count == 1 ? "" : count <= 12 ? "_" + count : "_many"), null));
    }

    /** Use the server's payment, including kiriage and preset caps, not han alone. */
    public static String limit(HandScore score, boolean dealer) {
        if (score.yakuman() > 0) return score.yakuman() == 1 || score.yakuman() > 6
            ? "score.yakuman" : "score.yakuman_" + score.yakuman();
        int base = score.ron() > 0 ? score.ron() / (dealer ? 6 : 4)
            : score.tsumoDealer() / 2;
        if (base >= 8000) return "score.kazoe_yakuman";
        if (base >= 6000) return "score.sanbaiman";
        if (base >= 4000) return "score.baiman";
        if (base >= 3000) return "score.haneman";
        if (base >= 2000) return "score.mangan";
        return null;
    }

    /** A finite server fallback also covers missing/disconnected presentation clients. */
    public static int maximumTicks(List<RiichiView.Win> wins) {
        int rows = 0;
        for (var win : wins) rows += win.score().yaku().size() + Math.min(4, win.score().dora());
        return SettlementTiming.receiptTicks(rows, wins.size(), true);
    }
}
