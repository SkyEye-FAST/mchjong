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
        val facts = HandCalculators.get(variant).orElseThrow().setup(rules).constrain(situation).values
        val winner = facts.wind("seat_wind")
        val opponents = points.indices.filter { it != winner }
        // A Sichuan player who has already won neither discards nor pays; the calculator records them for self-draws.
        val active = if (variant != MahjongVariant.SICHUAN) opponents else {
            val drawn = HandCalculators.get(variant).orElseThrow().setup(rules)
                .constrain(situation + ("method" to "self_draw")).values
            opponents.filter { drawn.flag("active_${winds[it]}") }
        }
        val targets = opponents.filter { points[it] >= points[winner] }.sortedByDescending { points[it] }
        if (targets.isEmpty()) return emptyList()

        val riichi = rules as? RiichiRules
        val ron = riichi?.let { riichiLadder(it, winner, false) }
        val tsumo = riichi?.let { riichiLadder(it, winner, true) }
        val units = if (riichi == null) valueLadder(variant, rules) else IntRange.EMPTY
        fun unitsAt(index: Int, supplier: Int): Int = when {
            variant == ZungJungDefinition.ZUNG_JUNG -> zungJungValues[index]
            // Winning on a discard after a kong is itself worth one fan.
            variant == MahjongVariant.SICHUAN && supplier >= 0 && facts.flag("shoot_after_kong") -> maxOf(1, index)
            else -> units.first + index
        }

        // A bare payment leaves out honba and deposits, which only Riichi mahjong has.
        fun payment(index: Int, supplier: Int, ladder: List<HandScore>?, bare: Boolean = false): List<Long> {
            val value = unitsAt(index, supplier)
            return when (variant) {
                MahjongVariant.RIICHI -> {
                    val transfers = RiichiSettlement.winPayments(checkNotNull(riichi), 0, winner, supplier,
                        checkNotNull(ladder)[index], if (bare) 0 else facts.number("honba"), emptyMap())
                    riichiCalculatorDeltas(seats, winner, transfers, if (bare) 0 else facts.number("deposits"))
                }
                MahjongVariant.MCR -> McrSettlement.winDeltas(winner, supplier, value).map(Int::toLong)
                MahjongVariant.SICHUAN -> {
                    val sichuan = rules as SichuanRules
                    sichuanCalculatorDeltas(sichuan, winner, supplier, active.sumOf { 1 shl it }, sichuan.value(value), facts)
                }
                MahjongVariant.TAIWAN -> TaiwanSettlement.paymentDeltas(TaiwanSettlement.winPayments(
                    rules as TaiwanRules, 0, facts.number("continuation"), winner, supplier.takeIf { it >= 0 }, value))
                HongKongDefinition.HONG_KONG -> {
                    val responsible = if (supplier < 0 && facts["method"] == "self_draw") facts.wind("responsible_seat") else supplier
                    HongKongSettlement.winDeltas(winner, responsible, if (supplier < 0) SELF_DRAW else DISCARD, value).map(Int::toLong)
                }
                ZungJungDefinition.ZUNG_JUNG -> {
                    val configured = facts.wind("responsible_seat")
                    val responsible = when {
                        supplier < 0 -> -1
                        facts["method"] == "self_draw" -> supplier
                        configured < 0 -> -1
                        configured == facts.wind("discarder") -> supplier
                        else -> configured
                    }
                    ZungJungSettlement.winDeltas(winner, responsible, value).map(Int::toLong)
                }
                else -> error("Unknown calculator variant")
            }
        }

        fun requirement(target: Int, gap: Long, suppliers: List<Int>, ladder: List<HandScore>?): Requirement? {
            if (suppliers.isEmpty()) return null
            fun swing(deltas: List<Long>) = deltas[winner] - deltas[target]

            var low = 0
            val size = ladder?.size ?: (units.last - units.first + 1)
            var high = size
            while (low < high) {
                val index = (low + high) / 2
                if (suppliers.all { swing(payment(index, it, ladder)) > gap }) high = index
                else low = index + 1
            }
            if (low == size) return null
            val supplier = suppliers.minBy { swing(payment(low, it, ladder)) }
            val paid = payment(low, supplier, ladder, true).mapIndexed { seat, delta -> if (seat == winner) 0L else -delta }
            val score = ladder?.get(low)
            val limit = score?.let { ScoreAnnouncements.limit(it, winner == 0) }
            return Requirement(score?.han() ?: unitsAt(low, supplier), if (limit == null) score?.fu() ?: 0 else 0,
                limit, payment(low, supplier, ladder)[winner], paid)
        }

        return targets.map { target ->
            // A gap beyond Long.MAX_VALUE cannot be closed by any supported payment.
            val gap = if (points[winner] < 0 && points[target] > Long.MAX_VALUE + points[winner]) Long.MAX_VALUE
                else points[target] - points[winner]
            Overtake(target, gap, requirement(target, gap, listOf(target).filter { it in active }, ron),
                requirement(target, gap, active.filter { it != target }, ron),
                requirement(target, gap, listOf(-1), tsumo))
        }
    }

    /** The points every seat starts a match with under [rules], or 0 when the rules record none. */
    @JvmStatic
    fun startingPoints(variant: MahjongVariant, rules: Any): Long =
        if (variant == MahjongVariant.RIICHI) (rules as RiichiRules).startingPoints().toLong() else 0L

    private fun valueLadder(variant: MahjongVariant, rules: Any): IntRange = when (variant) {
        // MCR scores have no cap; 332 fan, eight flowers included, bounds the largest combination.
        MahjongVariant.MCR -> 8..332
        MahjongVariant.SICHUAN -> 0..(rules as SichuanRules).fanCap()
        MahjongVariant.TAIWAN -> 0..taiwanBound(rules as TaiwanRules)
        HongKongDefinition.HONG_KONG -> HongKongHandScore.MIN_FAAN..HongKongHandScore.MAX_FAAN
        ZungJungDefinition.ZUNG_JUNG -> zungJungValues.indices
        else -> error("Unknown calculator variant")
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
