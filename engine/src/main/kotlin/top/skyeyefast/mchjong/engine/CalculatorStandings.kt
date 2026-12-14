package top.skyeyefast.mchjong.engine

import top.skyeyefast.mchjong.engine.HongKongWinContext.Method.DISCARD
import top.skyeyefast.mchjong.engine.HongKongWinContext.Method.SELF_DRAW

/** The smallest wins that lift the calculator's seat above each player ahead, priced by the variant's settlement. */
object CalculatorStandings {
    // Ordinary Zung Jung awards are multiples of five. The scorer caps their sum at 320.
    private val zungJungValues = listOf(1) + (5..320 step 5) + listOf(400, ZungJungHandScore.MAX_LISTED_POINTS)

    /**
     * Returns one entry per other seat with at least the viewer's points, highest first. [points] are in wind order,
     * East first; the viewer, honba, deposits and continuation come from [situation] as the calculator constrains it.
     */
    @JvmStatic
    fun overtakes(variant: MahjongVariant, rules: Any, points: List<Long>,
                  situation: Map<String, String>): List<Overtake> {
        val seats = (rules as? RiichiRules)?.players() ?: 4
        require(points.size == seats)
        val setup = HandCalculators.get(variant).orElseThrow().setup(rules)
        val facts = setup.constrain(situation).values
        val winner = facts.wind("seat_wind")
        val opponents = points.indices.filter { it != winner }
        val targets = opponents.filter { points[it] >= points[winner] }.sortedByDescending { points[it] }
        if (targets.isEmpty()) return emptyList()

        // A Sichuan player who has already won neither discards nor pays.
        val active = if (variant != MahjongVariant.SICHUAN) opponents else {
            val drawn = setup.constrain(situation + ("method" to "self_draw")).values
            opponents.filter { drawn.flag("active_${winds[it]}") }
        }
        val discard = ladder(variant, rules, facts, active, false)
        val draw = ladder(variant, rules, facts, active, true)
        return targets.map { target ->
            // A gap beyond Long.MAX_VALUE cannot be closed by any supported payment.
            val gap = if (points[winner] < 0 && points[target] > Long.MAX_VALUE + points[winner]) Long.MAX_VALUE
                else points[target] - points[winner]
            Overtake(target, gap, discard.requirement(winner, target, gap, active.filter { it == target }),
                discard.requirement(winner, target, gap, active.filter { it != target }),
                draw.requirement(winner, target, gap, listOf(-1)))
        }
    }

    /** The points every seat starts a match with under [rules], or 0 when the rules record none. */
    @JvmStatic
    fun startingPoints(variant: MahjongVariant, rules: Any): Long =
        if (variant == MahjongVariant.RIICHI) (rules as RiichiRules).startingPoints().toLong() else 0L

    private class Quote(val units: Int, val deltas: List<Long>, val score: HandScore? = null,
                        val bare: (() -> List<Long>)? = null)

    /** Only the variant knows its ordered values and how to settle each one. Ties never overtake. */
    private class Ladder(val values: IntRange, val quote: (value: Int, supplier: Int) -> Quote) {
        fun requirement(winner: Int, target: Int, gap: Long, suppliers: List<Int>): Requirement? {
            if (suppliers.isEmpty() || values.isEmpty()) return null
            fun swing(price: Quote) = price.deltas[winner] - price.deltas[target]
            var low = values.first
            var high = values.last + 1
            while (low < high) {
                val value = (low + high) shr 1
                if (suppliers.all { swing(quote(value, it)) > gap }) high = value
                else low = value + 1
            }
            if (low > values.last) return null
            val price = suppliers.map { quote(low, it) }.minBy(::swing)
            val paid = (price.bare?.invoke() ?: price.deltas).mapIndexed { seat, delta -> if (seat == winner) 0L else -delta }
            val limit = price.score?.let { ScoreAnnouncements.limit(it, winner == 0) }
            return Requirement(price.units, if (limit == null) price.score?.fu() ?: 0 else 0,
                limit, price.deltas[winner], paid)
        }
    }

    private fun ladder(variant: MahjongVariant, rules: Any, facts: Map<String, String>,
                       active: List<Int>, selfDraw: Boolean): Ladder {
        val winner = facts.wind("seat_wind")
        return when (variant) {
            MahjongVariant.RIICHI -> {
                val riichi = rules as RiichiRules
                val scores = riichiLadder(riichi, winner, selfDraw)
                Ladder(scores.indices) { index, supplier ->
                    val score = scores[index]
                    fun deltas(honba: Int, deposits: Int): List<Long> {
                        val transfers = RiichiSettlement.winPayments(riichi, 0, winner, supplier, score, honba, emptyMap())
                        return riichiCalculatorDeltas(riichi.players(), winner, transfers, deposits)
                    }
                    Quote(score.han(), deltas(facts.number("honba"), facts.number("deposits")), score) { deltas(0, 0) }
                }
            }
            // Eight flowers included, 332 fan bounds the largest MCR combination.
            MahjongVariant.MCR -> Ladder(8..332) { fan, supplier ->
                Quote(fan, McrSettlement.winDeltas(winner, supplier, fan).map(Int::toLong))
            }
            MahjongVariant.SICHUAN -> {
                val sichuan = rules as SichuanRules
                val payers = active.sumOf { 1 shl it }
                val minimum = if (!selfDraw && facts.flag("shoot_after_kong")) 1 else 0
                Ladder(minimum..maxOf(minimum, sichuan.fanCap())) { fan, supplier ->
                    Quote(fan, sichuanCalculatorDeltas(sichuan, winner, supplier, payers, sichuan.value(fan), facts))
                }
            }
            MahjongVariant.TAIWAN -> {
                val taiwan = rules as TaiwanRules
                val event = facts.flowerEvent().takeIf { selfDraw }
                val award = event?.let { taiwan.value(it.pattern) }
                // -1 means flowers alone. Zero means a winning hand even if the flowers used up the cap.
                val hands = when {
                    award == null -> 0..taiwanBound(taiwan)
                    award == 0 -> IntRange.EMPTY
                    !event.hasReplacementTile -> -1..-1
                    else -> -1..maxOf(0, taiwanBound(taiwan) - award)
                }
                Ladder(hands) { hand, supplier ->
                    val payer = if (event == null) supplier else facts.wind("flower_payer")
                    val transfers = TaiwanSettlement.winPayments(taiwan, 0, facts.number("continuation"), winner,
                        payer.takeIf { it >= 0 }, hand.takeIf { it >= 0 }, award)
                    Quote(transfers.maxOf { it.handTai }, TaiwanSettlement.paymentDeltas(transfers))
                }
            }
            HongKongDefinition.HONG_KONG -> Ladder(HongKongHandScore.MIN_FAAN..HongKongHandScore.MAX_FAAN) { faan, supplier ->
                val responsible = if (selfDraw && facts["method"] == "self_draw") facts.wind("responsible_seat") else supplier
                val method = if (selfDraw) SELF_DRAW else DISCARD
                Quote(faan, HongKongSettlement.winDeltas(winner, responsible, method, faan).map(Int::toLong))
            }
            ZungJungDefinition.ZUNG_JUNG -> Ladder(zungJungValues.indices) { index, supplier ->
                val configured = facts.wind("responsible_seat")
                val responsible = when {
                    selfDraw -> -1
                    facts["method"] == "self_draw" -> supplier
                    configured == facts.wind("discarder") -> supplier
                    else -> configured
                }
                val points = zungJungValues[index]
                Quote(points, ZungJungSettlement.winDeltas(winner, responsible, points).map(Int::toLong))
            }
            else -> error("Unknown calculator variant")
        }
    }

    private fun taiwanBound(rules: TaiwanRules): Int {
        rules.taiLimit?.let { return it }
        // Bound uncapped scores by summing enabled native and custom awards. Only flower sets
        // and seat flowers can count twice, and only one flower victory award can count.
        val native = TaiwanRules.Pattern.entries.sumOf {
            when (it) {
                TaiwanRules.Pattern.FLOWER_SET, TaiwanRules.Pattern.SEAT_FLOWER ->
                    if (rules.flowers == TaiwanRules.Flowers.NONE) 0 else 2 * rules.value(it)
                TaiwanRules.Pattern.EIGHT_FLOWERS, TaiwanRules.Pattern.SEVEN_ROBS_ONE -> 0
                else -> rules.value(it)
            }
        }
        val flowerWin = if (rules.flowers == TaiwanRules.Flowers.NONE) 0 else
            maxOf(rules.value(TaiwanRules.Pattern.EIGHT_FLOWERS), rules.value(TaiwanRules.Pattern.SEVEN_ROBS_ONE))
        return native + flowerWin + rules.yakuSelection.enabledCustom().sumOf { rules.yakuSelection.find(it).reward().closed() }
    }

    private fun riichiLadder(rules: RiichiRules, winner: Int, selfDraw: Boolean): List<HandScore> {
        val dealer = winner == 0
        val limits = mutableSetOf<String>()
        val candidates = buildList {
            for (han in rules.minHan()..13) {
                val fus = buildList {
                    if (selfDraw && han >= 2) add(20)
                    if (han >= if (selfDraw) 3 else 2) add(25)
                    addAll(30..110 step 10)
                }
                for (fu in fus) {
                    val score = RiichiHandAnalyzer.paid(han, fu, 0, selfDraw, dealer, emptyList(), 0, rules)
                    val limit = ScoreAnnouncements.limit(score, dealer)
                    if (limit == null || limits.add(limit)) add(score)
                }
            }
            val custom = rules.yakuSelection().let { selection ->
                selection.enabledCustom().map { selection.find(it).reward() }
                    .filter { it.type() == YakuSet.RewardType.YAKUMAN }
                    .map { maxOf(it.closed(), it.open()) }
            }
            // Four concealed kongs can combine Four Concealed Triplets, Big Four Winds,
            // All Honors and Four Kongs. Double awards add two units to that bound.
            val maxYakuman = if (rules.compoundYakuman()) (if (rules.doubleYakuman()) 6 else 4) + custom.sum()
                else maxOf(if (rules.doubleYakuman()) 2 else 1, custom.maxOrNull() ?: 0)
            for (multiple in 1..maxYakuman) {
                add(RiichiHandAnalyzer.paid(13 * multiple, 0, multiple, selfDraw, dealer, emptyList(), 0, rules))
            }
        }
        return candidates.sortedWith(compareBy({ it.handPoints(winner, 0, rules.players(), selfDraw) },
            HandScore::han, { if (ScoreAnnouncements.limit(it, dealer) == null) it.fu() else 0 }))
    }
}

/** A seat ahead of the viewer; each requirement is null when no hand the variant can score is enough. */
@JvmRecord data class Overtake(val seat: Int, val gap: Long, val direct: Requirement?,
                              val other: Requirement?, val selfDraw: Requirement?)

/**
 * A hand value in the variant's unit (han, fan, tai, faan or points), the Riichi fu or 0, the Riichi limit key or null,
 * the viewer's whole point change with honba and deposits, and what every seat pays for the hand itself in wind order,
 * without honba and deposits (0 for the viewer and for seats that pay nothing).
 */
@JvmRecord data class Requirement(val units: Int, val fu: Int, val limit: String?, val gain: Long, val paid: List<Long>)
