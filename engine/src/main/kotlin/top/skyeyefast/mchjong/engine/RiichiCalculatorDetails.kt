package top.skyeyefast.mchjong.engine

import mahjongutils.hora.ChitoiHoraHandPattern
import mahjongutils.hora.HoraHandPattern
import mahjongutils.hora.RegularHoraHandPattern
import mahjongutils.models.FuroType
import mahjongutils.models.MentsuType
import mahjongutils.models.TatsuType
import mahjongutils.models.isSangen
import mahjongutils.models.isYaochu

/** Riichi details for the calculator, derived from the interpretation the calculator scored. */
object RiichiCalculatorDetails {
    /** Returns the fu of a qualifying non-yakuman Riichi win item by item, or null for any other input. */
    @JvmStatic
    fun fu(input: CalculatorInput): FuBreakdown? {
        val win = qualifiedRiichiWin(input) ?: return null
        if (win.score.yakuman() > 0) return null
        return when (val pattern = win.pattern) {
            is ChitoiHoraHandPattern -> FuBreakdown(listOf(FuItem(FuKind.SEVEN_PAIRS, 25, Tile.ABSENT)), 25, win.score.fu())
            is RegularHoraHandPattern -> regularFu(pattern, win.score, win.rules)
            else -> null
        }
    }

    /**
     * Returns what a qualifying non-yakuman Riichi win would pay with one more han at the same fu, or null when the
     * input is not such a win or one more han would not raise the winner's gain.
     */
    @JvmStatic
    fun nextHan(input: CalculatorInput): NextHan? {
        val win = qualifiedRiichiWin(input) ?: return null
        val score = win.score
        if (score.yakuman() > 0) return null
        val dealer = win.winner == 0
        val next = RiichiHandAnalyzer.paid(score.han() + 1, score.fu(), 0, win.self, dealer, score.yaku(), score.dora(), win.rules)
        val gain = RiichiSettlement.winPayments(win.rules, 0, win.winner, win.supplier, next, 0, win.liable)
            .sumOf(PointTransfer::points)
        if (gain <= win.gain) return null
        return NextHan(next.han(), next.fu(), gain, ScoreAnnouncements.limit(next, dealer))
    }
}

/** Fu items in receipt order; [raw] is their sum before rounding and [fu] the scored fu. */
@JvmRecord
data class FuBreakdown(val items: List<FuItem>, val raw: Int, val fu: Int)

/** One fu source; [tile] is the tile kind of the meld, the pair or the winning tile, or [Tile.ABSENT]. */
@JvmRecord
data class FuItem(val kind: FuKind, val fu: Int, val tile: Int)

enum class FuKind {
    BASE, CLOSED_RON, SELF_DRAW, OPEN_TRIPLET, CLOSED_TRIPLET, OPEN_QUAD, CLOSED_QUAD, PAIR,
    EDGE_WAIT, CLOSED_WAIT, PAIR_WAIT, SEVEN_PAIRS, OPEN_PINFU
}

/** A one-more-han projection: [gain] excludes honba and deposits like [CalculatorScore.winnerGain]. */
@JvmRecord
data class NextHan(val han: Int, val fu: Int, val gain: Long, val limit: String?)

internal data class RiichiCalculatedWin(
    val rules: RiichiRules,
    val winner: Int,
    val supplier: Int,
    val self: Boolean,
    val pattern: HoraHandPattern?,
    val score: HandScore,
    val liable: Map<Int, Int>,
    val payments: List<PointTransfer>,
    val gain: Long,
)

/** Scores a Riichi calculator win from constrained situation facts; shared by the calculator and its details. */
internal fun riichiWin(input: CalculatorInput, tile: Int, facts: Map<String, String>): RiichiCalculatedWin? {
    val winner = facts.wind("seat_wind")
    val supplier = facts.wind("discarder")
    val round = facts.wind("round_wind")
    val self = facts["method"] == "self_draw"
    val hand = input.concealed()
    val melds = input.melds()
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
    val scored = RiichiHandAnalyzer.scorePattern(hand, melds, tile, self, winner, round, dora, extra, rules)
        ?: return null
    val score = scored.score
    val liable = RiichiSettlement.pao(rules, score,
        melds.filter { it.kind() >= Tile.WHITE }.getOrNull(2)?.takeUnless(Meld::closed)?.fromSeat() ?: -1,
        melds.filter { it.kind() in Tile.EAST..Tile.NORTH }.getOrNull(3)?.takeUnless(Meld::closed)?.fromSeat() ?: -1,
        if (rules.suukantsuPao()) melds.filter(Meld::quad).getOrNull(3)
            ?.takeIf { it.type() == Meld.Type.OPEN_QUAD }?.fromSeat() ?: -1 else -1)
    val payments = RiichiSettlement.winPayments(rules, 0, winner, supplier, score, facts.number("honba"), liable)
    val gain = RiichiSettlement.winPayments(rules, 0, winner, supplier, score, 0, liable).sumOf(PointTransfer::points)
    return RiichiCalculatedWin(rules, winner, supplier, self, scored.pattern, score, liable, payments, gain)
}

private fun qualifiedRiichiWin(input: CalculatorInput): RiichiCalculatedWin? {
    if (input.variant() != MahjongVariant.RIICHI) return null
    val calculator = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow()
    val result = calculator.evaluate(input)
    if (result !is CalculatorResult.Complete || !result.score().qualifies()) return null
    val tile = input.winningTile() ?: return null
    val facts = calculator.setup(input.rules()).constrain(input.situation(), input.melds()).values
    return riichiWin(input, tile, facts)
}

/** Mirrors mahjong-utils' regular-hand fu count item by item; the scored fu stays the library's own result. */
private fun regularFu(pattern: RegularHoraHandPattern, score: HandScore, rules: RiichiRules): FuBreakdown {
    val kind = RiichiHandAnalyzer::kind
    val melds = buildList {
        for (furo in pattern.furo) {
            val factor = if (furo.tile.isYaochu) 2 else 1
            when (furo.type) {
                FuroType.Chi -> null
                FuroType.Pon -> FuKind.OPEN_TRIPLET to 2
                FuroType.Kan -> FuKind.OPEN_QUAD to 8
                FuroType.Ankan -> FuKind.CLOSED_QUAD to 16
            }?.let { (type, fu) -> add(FuItem(type, fu * factor, kind(furo.tile))) }
        }
        pattern.menzenMentsu.forEachIndexed { index, mentsu ->
            if (mentsu.type != MentsuType.Kotsu) return@forEachIndexed
            val factor = if (mentsu.tile.isYaochu) 2 else 1
            // The library appends the winning group last; a triplet completed by a discard counts as open.
            val open = !pattern.tsumo && pattern.agariTatsu?.type == TatsuType.Toitsu && index == pattern.menzenMentsu.lastIndex
            add(if (open) FuItem(FuKind.OPEN_TRIPLET, 2 * factor, kind(mentsu.tile))
                else FuItem(FuKind.CLOSED_TRIPLET, 4 * factor, kind(mentsu.tile)))
        }
    }
    val pair = pattern.jyantou
    val windPairs = listOfNotNull(pattern.selfWind, pattern.roundWind).count { it.tile == pair }
    val pairFu = 2 * (if (rules.doubleWindPairFu()) windPairs else windPairs.coerceAtMost(1)) + if (pair.isSangen) 2 else 0
    val wait = when (pattern.agariTatsu?.type) {
        null -> FuKind.PAIR_WAIT
        TatsuType.Penchan -> FuKind.EDGE_WAIT
        TatsuType.Kanchan -> FuKind.CLOSED_WAIT
        else -> null
    }
    val pinfuShape = melds.isEmpty() && pairFu == 0 && wait == null
    val items = buildList {
        add(FuItem(FuKind.BASE, 20, Tile.ABSENT))
        if (pattern.menzen && !pattern.tsumo) add(FuItem(FuKind.CLOSED_RON, 10, Tile.ABSENT))
        // A closed pinfu-shaped self-draw keeps 20 fu; an open one takes the self-draw fu and rounds up to 30.
        if (pattern.tsumo && !(pattern.menzen && pinfuShape)) add(FuItem(FuKind.SELF_DRAW, 2, Tile.ABSENT))
        addAll(melds)
        if (pairFu > 0) add(FuItem(FuKind.PAIR, pairFu, kind(pair)))
        if (wait != null) add(FuItem(wait, 2, kind(pattern.agari)))
        if (!pattern.menzen && sumOf(FuItem::fu) == 20) add(FuItem(FuKind.OPEN_PINFU, 10, Tile.ABSENT))
    }
    return FuBreakdown(items, items.sumOf(FuItem::fu), score.fu())
}
