package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

/** Extracts advancement facts as hands are sealed, not when archived replays are loaded or retried. */
public final class AdvancementFacts {
    public enum Stage { START, HAND, MATCH }

    public record Event(Stage stage, UUID player, List<String> facts, boolean won, boolean first) {
        public Event {
            Objects.requireNonNull(stage);
            Objects.requireNonNull(player);
            facts = List.copyOf(facts);
        }
    }

    record Observer(Consumer<Event> events, Consumer<RuntimeException> failures) {}

    private AdvancementFacts() {}

    /** Delivers facts to {@code events}; a failure to extract or deliver them goes to {@code failures} instead. */
    public static void observe(TableSession session, Consumer<Event> events, Consumer<RuntimeException> failures) {
        session.advancementObserver = new Observer(Objects.requireNonNull(events), Objects.requireNonNull(failures));
        session.releasePendingAdvancements();
    }

    static boolean eligible(TableSession session) {
        return session.advancementObserver != null && !session.debugTainted
            && VariantDefinitions.get(session.variant()).keepsRecords()
            && (!(session instanceof RiichiSession riichi)
                || riichi.rules().preset() != RiichiPreset.WASHIZU
                    && !riichi.openHands() && riichi.playerHandVisibility() == PlayerHandVisibility.SELF);
    }

    static void started(TableSession session) {
        if (!eligible(session)) return;
        for (var player : session.participants()) {
            if (!player.bot())
                session.advancementObserver.events().accept(new Event(Stage.START, player.id(), List.of("basics/table_ready"), false, false));
        }
    }

    static void settled(TableSession session, ReplayMatch match, Object game) {
        if (!eligible(session) || match.participants().stream().allMatch(ReplayMatch.Participant::bot)) return;
        // The hand is already settled. Bots and timeouts settle hands during the table tick, where an exception crashes the server.
        try {
            session.queueAdvancements(events(session, match, game));
        } catch (RuntimeException failure) {
            session.advancementObserver.failures().accept(failure);
        }
    }

    static void deliver(TableSession session, List<Event> events) {
        if (session.advancementObserver == null || events.isEmpty()) return;
        try {
            events.forEach(session.advancementObserver.events());
        } catch (RuntimeException failure) {
            session.advancementObserver.failures().accept(failure);
        }
    }

    private static List<Event> events(TableSession session, ReplayMatch match, Object game) {
        var events = new ArrayList<Event>();
        var facts = new HandFacts(match.participants().size());
        if (game instanceof RiichiGame riichi) riichi(facts, match.payload(RiichiReplay.class), riichi, match.complete());
        else if (game instanceof McrGame mcr) mcr(facts, last(match.payload(McrReplay.class).hands()), mcr);
        else if (game instanceof SichuanGame sichuan) sichuan(facts, match.payload(SichuanReplay.class), sichuan);
        else if (game instanceof TaiwanGame taiwan) taiwan(facts, match.payload(TaiwanReplay.class), taiwan);
        else if (game instanceof HongKongGame hongKong) hongKong(facts, last(match.payload(HongKongReplay.class).hands()), hongKong);
        else if (game instanceof ZungJungGame zungJung) zungJung(facts, last(match.payload(ZungJungReplay.class).hands()), zungJung);
        else throw new IllegalArgumentException("Not a built-in game");
        boolean allHuman = match.participants().stream().noneMatch(ReplayMatch.Participant::bot);
        for (int seat = 0; seat < match.participants().size(); seat++) {
            var player = match.participants().get(seat);
            if (player.bot()) continue;
            facts.add(seat, "tales/root");
            if (session.manual()) facts.add(seat, "basics/manual_hand");
            events.add(new Event(Stage.HAND, player.id(), facts.seats.get(seat), facts.won[seat], false));
            if (!match.complete()) continue;
            var summary = MatchSummary.of(match, player.id());
            var completed = new ArrayList<String>();
            completed.add("basics/all_variants/" + match.variant().key());
            if (session.manual()) completed.add("basics/manual_match");
            if (allHuman) completed.add("tales/all_human");
            if (summary.dealIns() == 0 && summary.hands() >= 4) completed.add("tales/clean_match");
            boolean first = summary.rank() == 1;
            if (first) {
                completed.add("tales/first_place");
                if (summary.dealIns() == 0 && summary.hands() >= 8) completed.add("tales/iron_wall");
                if (initialRank(facts.initial, seat, match.payload()) == summary.players()) completed.add("tales/comeback_win");
                if (facts.cheap[seat] && initialRank(facts.initial, seat, match.payload()) > 1)
                    completed.add("tales/cheap_finisher");
                if (match.variant() == MahjongVariant.RIICHI && summary.players() == 3) completed.add("patterns/sanma_first");
            }
            if (match.variant() == MahjongVariant.RIICHI && summary.players() == 4 && summary.finalPoints() >= 60000)
                completed.add("tales/dominate_60k");
            if ((match.variant() != MahjongVariant.RIICHI || !match.payload(RiichiReplay.class).rules().bankruptcy())
                && session.paymentBalance(seat) < 0) completed.add("tales/got_busted");
            events.add(new Event(Stage.MATCH, player.id(), completed, false, first));
        }
        return events;
    }

    private static int initialRank(List<Long> points, int seat, ReplayPayload payload) {
        int rank = 1;
        for (int other = 0; other < points.size(); other++) {
            int comparison = Long.compare(points.get(other), points.get(seat));
            if (comparison > 0 || comparison == 0 && payload instanceof RiichiReplay riichi && !riichi.rules().sharedRanks()
                && Math.floorMod(other - riichi.initialDealer(), points.size())
                    < Math.floorMod(seat - riichi.initialDealer(), points.size())) rank++;
        }
        return rank;
    }

    private static void riichi(HandFacts facts, RiichiReplay replay, RiichiGame game, boolean complete) {
        var hands = replay.hands();
        var hand = last(hands);
        var rules = replay.rules();
        int players = facts.won.length;
        facts.initial = longs(hand.initialPoints());
        switch (hand.result()) {
            case "exhaustive" -> {
                for (int seat = 0; seat < players; seat++)
                    if (hand.finalSeats().get(seat).exposed()) facts.add(seat, "tales/draw_ready");
            }
            case "nagashi" -> {
                for (int seat = 0; seat < players; seat++) {
                    var player = hand.finalSeats().get(seat);
                    if (player.exposed()) facts.add(seat, "tales/draw_ready");
                    if (RiichiSettlement.nagashiEligible(rules, player.melds(), player.river()))
                        facts.add(seat, "tales/nagashi_mangan");
                }
            }
            case "nine_terminals" -> facts.add(game.turn, "tales/nine_terminals");
            case "four_winds" -> facts.all("tales/four_winds");
            case "four_riichi" -> facts.all("tales/four_riichi");
            case "four_kans" -> facts.all("tales/four_kongs");
            case "triple_ron" -> facts.all("tales/triple_ron");
            default -> { }
        }
        if (game.dealerRepeats && !complete) {
            int repeat = 1;
            for (int index = hands.size() - 2; index >= 0 && hands.get(index).round() == hand.round(); index--) repeat++;
            retain(facts, hand.dealer(), repeat);
        }

        boolean[] busted = new boolean[players];
        if (complete && rules.bankruptcy()) for (int seat = 0; seat < players; seat++) {
            if (hand.finalSeats().get(seat).points() < 0) {
                busted[seat] = true;
                facts.add(seat, "tales/got_busted");
            }
        }
        if (hand.wins().size() == 3) facts.all("tales/triple_ron");

        for (var win : hand.wins()) {
            int seat = win.seat(), from = win.from();
            var score = win.score();
            var player = game.players[seat];
            boolean selfDraw = from < 0;
            boolean kong = selfDraw && player.afterKan;
            boolean robbed = !selfDraw && game.pending != null && game.pending.type() != RiichiAction.Type.NUKI;
            boolean last = selfDraw ? player.lastDraw : game.pending == null && game.wall.remaining() == 0;
            facts.win(seat, selfDraw, player.melds, kong, robbed, last, "patterns/riichi_win_any");
            if (!selfDraw && !robbed && game.pending == null && hand.wins().size() == 2) facts.add(seat, "tales/double_ron");
            if (player.riichi) facts.add(seat, "patterns/riichi_declare");
            if (player.riichi && player.doubleRiichi) facts.add(seat, "miracles/double_riichi");
            if (score.hasYaku("Ippatsu")) facts.add(seat, "patterns/ippatsu");
            if (win.ura() >= 3) facts.add(seat, "miracles/ura_3");
            if (win.dora() + win.ura() + win.redDora() + win.nukiDora() >= 5) facts.add(seat, "tales/dora_hoarder");

            boolean yakuman = score.yakuman() > 0 || rules.kazoeYakuman() && score.han() >= 13 && score.fu() > 0;
            int mangan = seat == hand.dealer() ? 12000 : 8000;
            if (yakuman || score.han() >= 5 || score.ron() >= mangan || score.tsumoDealer() >= 4000)
                facts.add(seat, "patterns/mangan");
            if (yakuman || score.han() >= 8) facts.add(seat, "patterns/baiman");
            if (!yakuman && score.han() >= 11) facts.add(seat, "miracles/sanbaiman");
            if (score.yakuman() >= 2) facts.add(seat, "miracles/double_yakuman");
            var tier = yakuman ? Tier.TOP : score.han() >= 6 ? Tier.BIG : Tier.NONE;
            facts.tier(seat, selfDraw ? -1 : from, tier, "patterns/haneman", "miracles/yakuman_any");
            if (score.hasYaku("Pinhu") && score.hasYaku("Tanyao")) facts.add(seat, "patterns/pinfu_tanyao");
            yaku(facts, seat, score, "patterns/sanshoku_ittsu", "Sanshoku", "Ittsu");
            yaku(facts, seat, score, "patterns/ryanpeikou", "Ryanpe");
            yaku(facts, seat, score, "patterns/toitoi_triplets", "Toitoi", "Sananko");
            yaku(facts, seat, score, "miracles/sankantsu", "Sankantsu");
            yaku(facts, seat, score, "patterns/chitoi", "Chitoi");
            yaku(facts, seat, score, "patterns/chinitsu", "Chinitsu");
            yaku(facts, seat, score, "patterns/terminals_family", "Junchan", "Honroto");
            yaku(facts, seat, score, "patterns/shousangen", "Shosangen");
            yaku(facts, seat, score, "miracles/kokushi", "Kokushi", "KokushiThirteenWaiting");
            yaku(facts, seat, score, "miracles/suuankou", "Suanko", "SuankoTanki");
            yaku(facts, seat, score, "miracles/daisangen", "Daisangen");
            yaku(facts, seat, score, "miracles/sushiihou", "Shousushi", "Daisushi");
            yaku(facts, seat, score, "miracles/tsuuiisou", "Tsuiso");
            yaku(facts, seat, score, "miracles/ryuuiisou", "Lyuiso");
            yaku(facts, seat, score, "miracles/chinroutou", "Chinroto");
            yaku(facts, seat, score, "miracles/chuuren", "Churen", "ChurenNineWaiting");
            yaku(facts, seat, score, "miracles/suukantsu", "Sukantsu");

            facts.cheap[seat] = score.handPoints(seat, hand.dealer(), players, selfDraw) <= 1500;
            if (!selfDraw) {
                if (game.pending == null && soonAfterRiichi(hand, from)) facts.add(from, "tales/riichi_dealin");
                if (last) facts.add(from, "tales/haitei_dealin");
            }
            for (int payer : RiichiSettlement.INSTANCE.pao(rules, score, player.dragonPao, player.windPao, player.kanPao).keySet())
                facts.add(payer, "tales/liability");
            for (int payer = 0; payer < players; payer++)
                if (busted[payer] && win.deltas().get(payer) < 0) facts.add(seat, "tales/knockout");
        }
        // Nagashi payments are recorded as transfers rather than ordinary wins.
        if (hand.result().equals("nagashi")) for (var transfer : game.transfers)
            if (busted[transfer.payer()]) facts.add(transfer.receiver(), "tales/knockout");
    }

    private static boolean soonAfterRiichi(ReplayHand hand, int seat) {
        int discards = 0;
        for (int index = hand.events().size() - 1; index >= 0; index--) {
            var event = hand.events().get(index);
            if (event.seat() != seat || event.kind() != ReplayHand.Kind.DISCARD) continue;
            if (event.riichi()) return true;
            if (++discards == 2) break;
        }
        return false;
    }

    private static void yaku(HandFacts facts, int seat, HandScore score, String achievement, String... ids) {
        for (String id : ids) if (score.hasYaku(id)) {
            facts.add(seat, achievement);
            return;
        }
    }

    private static void mcr(HandFacts facts, McrReplayHand hand, McrGame game) {
        facts.initial = longs(hand.initialPoints());
        var win = hand.win();
        if (win == null) {
            for (int seat = 0; seat < 4; seat++)
                if (waitingSize(game.hand(seat), game.melds(seat), 13)
                    && !McrHandAnalyzer.waits(game.hand(seat), game.melds(seat), seat).isEmpty()) facts.add(seat, "tales/draw_ready");
            return;
        }
        int seat = win.winner();
        var context = win.context();
        facts.win(seat, context.method() == McrWinContext.Method.SELF_DRAW, game.melds(seat),
            context.kongWin() == McrWinContext.KongWin.REPLACEMENT, context.kongWin() == McrWinContext.KongWin.ROBBED,
            context.wallLast(), "patterns/mcr_win");
        int points = win.score().totalFan();
        var tier = points >= 88 ? Tier.TOP : points >= 24 ? Tier.BIG : Tier.NONE;
        facts.tier(seat, win.fromSeat(), tier, "patterns/mcr_24", "miracles/mcr_88");
        if (points >= 48) facts.add(seat, "patterns/mcr_48");
        for (var fan : win.score().fans()) switch (fan.id()) {
            case "KNITTED_STRAIGHT", "LESSER_HONORS_AND_KNITTED_TILES", "GREATER_HONORS_AND_KNITTED_TILES" ->
                facts.add(seat, "patterns/mcr_knitted");
            case "REVERSIBLE_TILES" -> facts.add(seat, "patterns/mcr_reversible");
            default -> { }
        }
        if (win.fromSeat() >= 0 && context.wallLast() && context.kongWin() != McrWinContext.KongWin.ROBBED)
            facts.add(win.fromSeat(), "tales/haitei_dealin");
        facts.cheap[seat] = points == 8;
    }

    private static void sichuan(HandFacts facts, SichuanReplay replay, SichuanGame game) {
        var hand = last(replay.hands());
        var result = hand.result();
        var state = game.save();
        facts.initial = longs(hand.initialPoints());
        for (var win : result.wins()) {
            int seat = win.seat();
            var patterns = win.score().patterns();
            var player = state.players().get(seat);
            facts.win(seat, win.selfDraw(), player.melds(), patterns.contains(SichuanSettlement.Fan.WIN_AFTER_KONG),
                win.robbingKong(), patterns.contains(SichuanSettlement.Fan.UNDER_THE_SEA), "patterns/sichuan_win");
            int fan = win.score().fan();
            var tier = fan >= 6 ? Tier.TOP : fan >= 4 ? Tier.BIG : Tier.NONE;
            facts.tier(seat, win.selfDraw() ? -1 : win.supplier(), tier, "patterns/sichuan_4_fan", "miracles/sichuan_6_fan");
            if (patterns.contains(SichuanSettlement.Fan.GOLDEN_SINGLE_WAIT)) facts.add(seat, "patterns/sichuan_jingou");
            if (patterns.contains(SichuanSettlement.Fan.SEVEN_PAIRS) && (patterns.contains(SichuanSettlement.Fan.FULL_FLUSH)
                || patterns.contains(SichuanSettlement.Fan.ROOT))) facts.add(seat, "miracles/sichuan_dragon_seven");
            if (!win.selfDraw() && !win.robbingKong() && patterns.contains(SichuanSettlement.Fan.UNDER_THE_SEA))
                facts.add(win.supplier(), "tales/haitei_dealin");
            facts.cheap[seat] = win.score().fan() == 0;
        }
        boolean tripleRon = false;
        for (var win : result.wins()) {
            if (win.selfDraw() || win.robbingKong()) continue;
            long count = result.wins().stream().filter(other -> !other.selfDraw()
                && !other.robbingKong() && other.supplier() == win.supplier() && other.tile() == win.tile()).count();
            if (count == 2) facts.add(win.seat(), "tales/double_ron");
            else if (count == 3) tripleRon = true;
        }
        if (tripleRon) facts.all("tales/triple_ron");
        if (result.exhaustive()) for (int seat = 0; seat < 4; seat++)
            if (result.drawStatus().get(seat) == SichuanSettlement.DrawStatus.READY) facts.add(seat, "tales/draw_ready");
        for (var entry : result.ledger()) {
            if (entry.kongTransfer()) facts.add(entry.recipient(), "patterns/sichuan_transfer");
            // The active flower pig fine goes to the bank. Only its separate ready-hand payment has a recipient.
            if (entry.type() == SichuanSettlement.Type.READY_PAYMENT
                && result.drawStatus().get(entry.payer()) == SichuanSettlement.DrawStatus.ACTIVE_FLOWER_PIG)
                facts.add(entry.recipient(), "patterns/sichuan_flower_pig");
        }
        for (int seat = 0; seat < 4; seat++) {
            int recipient = seat;
            long kongs = hand.events().stream().filter(event -> event.kind() == SichuanReplayHand.Kind.PAYMENT)
                .filter(event -> {
                    var entry = result.ledger().get(event.ledgerId());
                    return entry.kong() && entry.recipient() == recipient;
                }).map(SichuanReplayHand.Event::actionCursor).distinct().count();
            if (kongs >= 2) facts.add(seat, "patterns/sichuan_wind_rain");
        }
    }

    private static void taiwan(HandFacts facts, TaiwanReplay replay, TaiwanGame game) {
        var hand = last(replay.hands());
        var state = hand.finalState();
        var result = hand.settlement();
        facts.initial = hand.recording().initialScores();
        if (result.nextDealer() == state.opening().dealer()) retain(facts, result.nextDealer(), result.nextContinuation());
        if (result.winner() == null) {
            for (int seat = 0; seat < 4; seat++) {
                var player = state.players().get(seat);
                if (waitingSize(player.hand(), player.melds(), 16)
                    && !TaiwanHandAnalyzer.waits(player.hand(), player.melds(), seat).isEmpty()) facts.add(seat, "tales/draw_ready");
            }
            return;
        }
        int seat = result.winner();
        var player = state.players().get(seat);
        var win = game.view(seat).result().winFacts();
        if (result.flowerScore() != null) {
            facts.won[seat] = true;
            facts.add(seat, "patterns/root", "patterns/taiwan_win", "miracles/taiwan_flower_win");
        } else {
            boolean selfDraw = win.method() == TaiwanWinContext.Method.SELF_DRAW;
            facts.win(seat, selfDraw, player.melds(), win.drawOrigin() == TaiwanWinContext.DrawOrigin.KONG_REPLACEMENT,
                win.method() == TaiwanWinContext.Method.ROBBING_KONG, win.lastTile(), "patterns/taiwan_win");
            if (selfDraw && player.melds().stream().allMatch(Meld::closed)) facts.add(seat, "patterns/taiwan_three_in_one");
        }
        int tai = result.flowerScore() == null ? result.score().tai() : result.flowerScore().tai();
        int from = result.flowerScore() == null && result.supplier() != null ? result.supplier() : -1;
        var tier = tai >= 16 ? Tier.TOP : tai >= 8 ? Tier.BIG : Tier.NONE;
        facts.tier(seat, from, tier, "patterns/taiwan_8_tai", "miracles/taiwan_16_tai");
        if (from >= 0 && win.method() == TaiwanWinContext.Method.DISCARD && win.lastTile())
            facts.add(from, "tales/haitei_dealin");
        facts.cheap[seat] = tai == 0;
    }

    private static void hongKong(HandFacts facts, HongKongReplayHand hand, HongKongGame game) {
        facts.initial = longs(hand.deal().startingPoints());
        var win = hand.result().win();
        if (win == null) {
            for (int seat = 0; seat < 4; seat++)
                if (waitingSize(game.hand(seat), game.melds(seat), 13)
                    && !HongKongHandAnalyzer.waits(game.hand(seat), game.melds(seat)).isEmpty()) facts.add(seat, "tales/draw_ready");
            return;
        }
        int seat = win.winner(), faan = win.score().faan();
        var context = win.context();
        boolean lastDiscard = context.method() == HongKongWinContext.Method.DISCARD && game.remaining() == 0;
        if (lastDiscard) facts.add(win.fromSeat(), "tales/haitei_dealin");
        if (win.score().shape() != null)
            facts.win(seat, win.fromSeat() < 0, game.melds(seat), context.consecutiveKongs() > 0,
                context.method().robbingKong(), context.lastDraw() || lastDiscard, "patterns/hk_win");
        else {
            facts.won[seat] = true;
            facts.add(seat, "patterns/root", "patterns/hk_win");
        }
        var tier = faan >= HongKongHandScore.MAX_FAAN ? Tier.TOP : faan >= 8 ? Tier.BIG : Tier.NONE;
        facts.tier(seat, win.fromSeat(), tier, "patterns/hk_8_faan", "miracles/hk_limit");
        var flowers = game.flowers(seat);
        long seasons = flowers.stream().filter(flower -> flower.compareTo(FlowerTile.PLUM) < 0).count();
        if (seasons == 4 || flowers.size() - seasons == 4) facts.add(seat, "patterns/hk_flowers");
        if (win.score().awards().stream().anyMatch(award -> award.id().equals(HongKongPattern.FOUR_CONCEALED_TRIPLETS.id())))
            facts.add(seat, "miracles/hk_kan_kan");
        if (win.fromSeat() < 0 && win.responsibleSeat() >= 0) facts.add(win.responsibleSeat(), "tales/liability");
        facts.cheap[seat] = faan == HongKongHandScore.MIN_FAAN;
    }

    private static void zungJung(HandFacts facts, ZungJungReplayHand hand, ZungJungGame game) {
        facts.initial = longs(hand.deal().startingPoints());
        var win = hand.result().win();
        if (win == null) {
            for (int seat = 0; seat < 4; seat++)
                if (waitingSize(game.hand(seat), game.melds(seat), 13)
                    && ZungJungHandAnalyzer.ready(game.hand(seat), game.melds(seat))) facts.add(seat, "tales/draw_ready");
            return;
        }
        int seat = win.winner(), points = win.score().points();
        var context = win.context();
        facts.win(seat, win.fromSeat() < 0, game.melds(seat), context.kongReplacement(),
            context.method() == ZungJungWinContext.Method.ROBBING_KONG, context.finalDraw() || context.finalDiscard(), "patterns/zj_win");
        if (context.finalDiscard()) facts.add(win.fromSeat(), "tales/haitei_dealin");
        if (points >= 40) facts.add(seat, "patterns/zj_40");
        var tier = points >= 160 ? Tier.TOP : points >= 80 ? Tier.BIG : Tier.NONE;
        facts.tier(seat, win.fromSeat(), tier, "patterns/zj_80", "miracles/zj_160");
        if (points == ZungJungHandScore.MAX_LISTED_POINTS) facts.add(seat, "miracles/zj_limit");
        facts.cheap[seat] = points == 1;
    }

    private static void retain(HandFacts facts, int dealer, int repeats) {
        if (repeats >= 3) facts.add(dealer, "tales/renchan_3");
        if (repeats >= 5) facts.add(dealer, "tales/renchan_5");
    }

    private static boolean waitingSize(List<Integer> tiles, List<Meld> melds, int size) {
        return tiles.size() + 3 * melds.size() == size;
    }

    private static <T> T last(List<T> values) { return values.get(values.size() - 1); }

    private static List<Long> longs(List<Integer> points) {
        return points.stream().map(Integer::longValue).toList();
    }

    private enum Tier { NONE, BIG, TOP }

    private static final class HandFacts {
        final List<List<String>> seats = new ArrayList<>();
        final boolean[] won, cheap;
        List<Long> initial;

        HandFacts(int players) {
            for (int seat = 0; seat < players; seat++) seats.add(new ArrayList<>());
            won = new boolean[players];
            cheap = new boolean[players];
        }

        void add(int seat, String... keys) {
            var list = seats.get(seat);
            for (String key : keys) if (!list.contains(key)) list.add(key);
        }

        void tier(int winner, int from, Tier tier, String bigPattern, String topMiracle) {
            if (tier == Tier.NONE) return;
            add(winner, "miracles/root", bigPattern);
            if (from >= 0) add(from, "tales/feed_big_hand");
            if (tier == Tier.TOP) {
                add(winner, topMiracle);
                if (from >= 0) add(from, "tales/feed_top_hand");
            }
        }

        void all(String key) {
            for (int seat = 0; seat < seats.size(); seat++) add(seat, key);
        }

        void win(int seat, boolean selfDraw, List<Meld> melds, boolean kong, boolean robbed, boolean last, String variantWin) {
            won[seat] = true;
            add(seat, "patterns/root", variantWin);
            if (melds.stream().anyMatch(meld -> !meld.closed())) add(seat, "tales/open_win");
            else if (selfDraw) add(seat, "tales/closed_tsumo");
            if (kong) add(seat, "tales/kong_win");
            if (robbed) add(seat, "tales/robbing_kong");
            if (last) add(seat, "tales/last_tile_win");
        }
    }
}
