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
    fun ownsWinningKind(): Boolean =
        (hand + melds.flatMap(Meld::tiles)).any { Tile.kind(it) == Tile.kind(tile) }
    fun unqualified(score: Any? = null) = CalculatorScore(score, false, List(seats) { 0L }, 0L)
    fun paid(score: Any, deltas: List<Long>) = CalculatorScore(score, true, deltas, deltas[winner])
    return when (input.variant()) {
        MahjongVariant.RIICHI -> {
            val rules = input.rules() as RiichiRules
            val riichi = facts["riichi"] != "none" && melds.all(Meld::closed)
            val extra = buildList {
                if (riichi) {
                    add(if (facts["riichi"] == "double_riichi") "WRichi" else "Richi")
                    if (facts.flag("ippatsu")) add("Ippatsu")
                }
                for ((field, yaku) in riichiFlags) if (facts.flag(field)) add(yaku)
                if (facts.flag("first_turn_draw")) add(if (winner == 0) "Tenhou" else "Chihou")
            }
            val indicators = input.doraIndicators() + if (riichi && rules.uraDora()) input.uraIndicators() else emptyList()
            val dora = HandBonuses.count(hand, melds, input.norths(), tile, HandBonuses.indicators(indicators, rules.sanma()))
            val score = RiichiHandAnalyzer.score(hand, melds, tile, self, winner, round, dora, extra, rules)
                ?: return unqualified()
            val liable = RiichiSettlement.pao(rules, score,
                melds.filter { it.kind() >= Tile.WHITE }.getOrNull(2)?.takeUnless(Meld::closed)?.fromSeat() ?: -1,
                melds.filter { it.kind() in Tile.EAST..Tile.NORTH }.getOrNull(3)?.takeUnless(Meld::closed)?.fromSeat() ?: -1,
                if (rules.suukantsuPao()) melds.filter(Meld::quad).getOrNull(3)
                    ?.takeIf { it.type() == Meld.Type.OPEN_QUAD }?.fromSeat() ?: -1 else -1)
            val honba = facts.number("honba")
            val payments = RiichiSettlement.winPayments(rules, 0, winner, supplier, score, honba, liable)
            val deltas = transferDeltas(seats, payments).toMutableList()
            deltas[winner] += RiichiSettlement.depositPoints(facts.number("deposits"))
            val gain = RiichiSettlement.winPayments(rules, 0, winner, supplier, score, 0, liable).sumOf(PointTransfer::points)
            CalculatorScore(score, true, deltas, gain)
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
            val deltas = SichuanSettlement.points(SichuanSettlement.winPayments(rules, winner, if (self) winner else supplier,
                active, score, 0)).map(Int::toLong).toMutableList()
            val income = facts.number("kong_income")
            if (income > 0) {
                val share = SichuanSettlement.kongShare(income, facts.number("claimants")).toLong()
                deltas[winner] += share
                deltas[supplier] -= share
            }
            paid(score, deltas)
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
            if (context.method().robbingKong() && ownsWinningKind()) return unqualified()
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
            if (context.method() == ZungJungWinContext.Method.ROBBING_KONG && ownsWinningKind()) return unqualified()
            val score = ZungJungHandAnalyzer.score(hand + tile, melds, tile, context) ?: return unqualified()
            val win = ZungJungSettlement.Win(winner, supplier, facts.wind("responsible_seat"), tile, context, score)
            paid(score, ZungJungSettlement(win).deltas().map(Int::toLong))
        }
        else -> error("Unknown calculator variant")
    }
}

internal val riichiFlags = mapOf("rinshan" to "Rinshan", "haitei" to "Haitei", "houtei" to "Houtei",
    "chankan" to "Chankan", "renhou" to "Renhou", "riichi_discard" to "RiichiDiscard",
    "after_kong_discard" to "AfterKongDiscard")

internal inline fun <reified E : Enum<E>> Map<String, String>.option(key: String): E =
    enumValueOf(getValue(key).uppercase(Locale.ROOT))

private fun transferDeltas(seats: Int, payments: List<PointTransfer>): List<Long> {
    val deltas = LongArray(seats)
    for (payment in payments) {
        deltas[payment.payer()] -= payment.points()
        deltas[payment.receiver()] += payment.points()
    }
    return deltas.toList()
}
