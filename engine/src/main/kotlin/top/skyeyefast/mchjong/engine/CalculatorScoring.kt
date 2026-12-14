package top.skyeyefast.mchjong.engine

import java.util.Locale

internal fun scoreCalculatorWin(input: CalculatorInput, tile: Int, facts: Map<String, String>, seats: Int): CalculatorScore {
    val winner = facts.wind("seat_wind")
    val supplier = facts.wind("discarder")
    val round = facts.wind("round_wind")
    val self = facts["method"] == "self_draw"
    val hand = input.concealed()
    val melds = input.melds()
    val flowers = input.flowers().map { checkNotNull(FlowerTile.of(it)) }
    fun unqualified(score: Any? = null) = CalculatorScore(score, false, List(seats) { 0L }, 0L)
    fun paid(score: Any, deltas: List<Long>) = CalculatorScore(score, true, deltas, deltas[winner])
    val robbingKong = facts.flag("chankan") || facts["kong_win"] == "robbed" || when (facts["method"]) {
        "robbing_kong", "rob_added_kong", "rob_concealed_kong" -> true
        else -> false
    }
    if (robbingKong) {
        // The declarer must have all four copies, including the tile being claimed.
        val kind = Tile.kind(tile)
        if (hand.any { Tile.kind(it) == kind } || melds.any { meld -> meld.tiles().any { Tile.kind(it) == kind } }
            || input.norths().any { Tile.kind(it) == kind } || input.doraIndicators().any { Tile.kind(it) == kind }
            || input.uraIndicators().any { Tile.kind(it) == kind }) return unqualified()
    }
    return when (input.variant()) {
        MahjongVariant.RIICHI -> {
            val win = riichiWin(input, tile, facts) ?: return unqualified()
            val deltas = riichiCalculatorDeltas(seats, winner, win.payments, facts.number("deposits"))
            CalculatorScore(win.score, true, deltas, win.gain)
        }
        MahjongVariant.MCR -> {
            val context = McrWinContext(facts.option("method"), Tile.EAST + winner, Tile.EAST + round,
                facts.flag("last_tile"), facts.option("kong_win"), facts.flag("last_copy"), flowers.size)
            val score = McrHandAnalyzer.score(hand, melds, winner, tile, context) ?: return unqualified()
            if (!score.meetsMinimum()) return unqualified(score)
            paid(score, McrSettlement.win(winner, supplier, tile, context, score).deltas().map(Int::toLong))
        }
        MahjongVariant.SICHUAN -> {
            val rules = input.rules() as SichuanRules
            val score = SichuanHandAnalyzer.score(hand + tile, melds, rules, facts.flag("after_kong"),
                facts.flag("shoot_after_kong"), facts["method"] == "robbing_kong", facts.flag("last_tile"))
                ?: return unqualified()
            val active = winds.indices.sumOf { if (facts.flag("active_${winds[it]}")) 1 shl it else 0 }
            paid(score, sichuanCalculatorDeltas(rules, winner, supplier, active, score.value(), facts))
        }
        MahjongVariant.TAIWAN -> {
            val rules = input.rules() as TaiwanRules
            val context = TaiwanWinContext(facts.option("method"), Tile.EAST + winner, Tile.EAST + round,
                winner + 1, flowers.toSet(), facts.option("draw_origin"), facts.flag("last_tile"),
                facts.option("opening"), facts.option("ready"))
            if (facts["flower_event"] != null && facts["flower_event"] != "none") {
                val event = facts.option<TaiwanHandAnalyzer.FlowerEvent>("flower_event")
                val flowerScore = TaiwanHandAnalyzer.flowerWin(hand, melds, winner, tile, context, event, rules) ?: return unqualified()
                val payer = facts.wind("flower_payer").takeIf { it >= 0 }
                val payments = TaiwanSettlement.winPayments(rules, 0, facts.number("continuation"), winner,
                    payer, flowerScore.handScore, flowerScore, payer)
                return paid(flowerScore, TaiwanSettlement.paymentDeltas(payments))
            }
            val score = TaiwanHandAnalyzer.score(hand, melds, winner, tile, context, rules) ?: return unqualified()
            val payments = TaiwanSettlement.winPayments(rules, 0, facts.number("continuation"), winner,
                supplier.takeUnless { self }, score, null, null)
            paid(score, TaiwanSettlement.paymentDeltas(payments))
        }
        HongKongDefinition.HONG_KONG -> {
            val rules = input.rules() as HongKongRules
            val context = HongKongWinContext(facts.option("method"), Tile.EAST + winner, Tile.EAST + round,
                rules.flowers(), facts.flag("last_draw"), facts.number("consecutive_kongs"),
                facts.option("opening"), facts.flag("east_concealed_kong"))
            val score = (if (Tile.isFlower(tile)) HongKongHandAnalyzer.scoreFlowerWin(flowers, context)
                else HongKongHandAnalyzer.score(hand + tile, melds, tile, context, flowers)) ?: return unqualified()
            if (!score.meetsMinimum()) return unqualified(score)
            val win = HongKongSettlement.Win(winner, supplier, facts.wind("responsible_seat"), tile, context, score)
            paid(score, HongKongSettlement(win).deltas().map(Int::toLong))
        }
        ZungJungDefinition.ZUNG_JUNG -> {
            val context = ZungJungWinContext(facts.option("method"), Tile.EAST + winner,
                facts.flag("last_draw"), facts.flag("last_discard"), facts.flag("kong_replacement"),
                facts.option("opening"), facts.flag("east_concealed_kong"))
            val score = ZungJungHandAnalyzer.score(hand + tile, melds, tile, context) ?: return unqualified()
            val win = ZungJungSettlement.Win(winner, supplier, facts.wind("responsible_seat"), tile, context, score)
            paid(score, ZungJungSettlement(win).deltas().map(Int::toLong))
        }
        else -> error("Unknown calculator variant")
    }
}

internal fun sichuanCalculatorDeltas(rules: SichuanRules, winner: Int, supplier: Int, active: Int,
                                    value: Int, facts: Map<String, String>): List<Long> {
    val deltas = SichuanSettlement.points(SichuanSettlement.winPayments(rules, winner,
        if (supplier < 0) winner else supplier, active, value, 0)).mapTo(ArrayList(), Int::toLong)
    val income = facts.number("kong_income")
    if (supplier >= 0 && rules.transferKongOnShoot() && facts.flag("shoot_after_kong") && income > 0) {
        val share = SichuanSettlement.kongShare(income, facts.number("claimants")).toLong()
        deltas[winner] += share
        deltas[supplier] -= share
    }
    return deltas
}

internal val riichiFlags = mapOf("rinshan" to "Rinshan", "haitei" to "Haitei", "houtei" to "Houtei",
    "chankan" to "Chankan", "renhou" to "Renhou", "riichi_discard" to "RiichiDiscard",
    "after_kong_discard" to "AfterKongDiscard")

internal inline fun <reified E : Enum<E>> Map<String, String>.option(key: String): E =
    enumValueOf(getValue(key).uppercase(Locale.ROOT))

internal fun riichiCalculatorDeltas(seats: Int, winner: Int, payments: List<PointTransfer>, deposits: Int): List<Long> {
    val deltas = LongArray(seats)
    for (payment in payments) {
        deltas[payment.payer()] -= payment.points()
        deltas[payment.receiver()] += payment.points()
    }
    deltas[winner] += RiichiSettlement.depositPoints(deposits)
    return deltas.toList()
}
