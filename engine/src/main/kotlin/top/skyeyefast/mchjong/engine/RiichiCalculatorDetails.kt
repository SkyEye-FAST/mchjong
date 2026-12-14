package top.skyeyefast.mchjong.engine

import mahjongutils.hora.ChitoiHoraHandPattern
import mahjongutils.hora.HoraHandPattern
import mahjongutils.hora.RegularHoraHandPattern

/** Riichi details for the calculator, derived from the interpretation the calculator scored. */
object RiichiCalculatorDetails {
    /** Returns the fu of a qualifying non-yakuman Riichi win item by item, or null for any other input. */
    @JvmStatic
    fun fu(input: CalculatorInput): FuBreakdown? {
        val win = qualifiedRiichiWin(input) ?: return null
        if (win.score.yakuman() > 0) return null
        return when (val pattern = win.pattern) {
            is ChitoiHoraHandPattern -> FuBreakdown(listOf(FuItem(FuKind.SEVEN_PAIRS, 25)), 25, win.score.fu())
            is RegularHoraHandPattern -> {
                val items = regularFuItems(pattern, win.rules)
                FuBreakdown(items, items.sumOf(FuItem::fu), win.score.fu())
            }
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

// An added kong upgrades an earlier pon in place. Only the unchanged imported calls retain that history.
internal const val SUPERSEDED_OPEN_KAN = "superseded_open_kan"
internal fun List<Meld>.fourthOpenKan(): Meld? =
    getOrNull(3)?.takeIf { it.type() == Meld.Type.OPEN_QUAD && all(Meld::quad) }
internal fun List<Meld>.kanLayout(owner: Int, seats: Int): String = joinToString(";") {
    "${it.type()}:${it.kind()}:${it.calledTile()}:${Math.floorMod(it.fromSeat() - owner, seats)}"
}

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
        if (rules.suukantsuPao()) melds.fourthOpenKan()?.takeUnless {
            input.situation()[SUPERSEDED_OPEN_KAN] == melds.kanLayout(winner, rules.players())
        }?.fromSeat() ?: -1 else -1)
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
