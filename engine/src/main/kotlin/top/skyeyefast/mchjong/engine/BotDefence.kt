package top.skyeyefast.mchjong.engine

/** Public per-opponent evidence. Risk, pressure and estimated value are ordinal heuristics. */
internal class BotDefence(
    private val view: RiichiView,
    private val level: BotDifficulty,
    private val value: BotValue,
    unseen: IntArray,
    concealed: IntArray,
) {
    enum class Mode { PUSH, CAUTIOUS, FOLD }

    data class Threat(
        val seat: Int,
        val river: Long,
        val pressure: Double,
        val value: Double,
        val closed: Boolean,
        val riichi: Boolean,
        val fixedMelds: Int,
        val baseHan: Double,
        val weight: Double = 1.0,
        val glass: List<Int> = emptyList(),
        val chankanWaits: Long = 0L,
    )

    private val washizu = view.rules().preset() == RiichiPreset.WASHIZU
    private val principalSeat = if (washizu) WashizuSeries.principalOf(view.viewerSeat()) else -1
    private var principalTenpai = 0.0
    private var principalWaits = DoubleArray(34)
    private var principalBaseHan = 0.0
    private val unseenKinds = IntArray(34) { unseen[it] + unseen[it + 34] }
    private val concealedKinds = if (washizu) IntArray(34) { concealed[it] + concealed[it + 34] } else unseenKinds
    private val concealedTotal = maxOf(1, concealed.sum())
    @JvmField
    val threats = mutableListOf<Threat>()
    private val risks = Array(view.rules().players()) { DoubleArray(34) }
    private val threatValues = Array(view.rules().players()) { DoubleArray(7) { -1.0 } }

    init {
        var bonusMass = 0.0
        concealed.forEachIndexed { face, count ->
            if (count > 0) bonusMass += count * value.bonus(BotAnalysis.tile(face))
        }
        val reactionSeat = if (view.phase() == RiichiView.Phase.REACTION && view.focus()?.declaration() == false) {
            view.focus()!!.seat()
        } else {
            -1
        }
        val players = view.rules().players()
        val riichiFlags = BooleanArray(players)
        val neededEstimates = BooleanArray(players)
        for (seat in view.seats().indices) {
            if (seat == view.viewerSeat()) continue
            val opponent = view.seats()[seat]
            val pendingRiichi = seat == reactionSeat && !opponent.riichi() && opponent.river().lastOrNull()?.riichi() == true
            riichiFlags[seat] = opponent.riichi() || pendingRiichi
            if (washizu) {
                neededEstimates[seat] = WashizuSeries.dangerWeight(view.viewerSeat(), seat) > 0.0 || seat == principalSeat
            }
        }
        val washizuEstimates = if (washizu) WashizuWaits.estimate(view, riichiFlags, neededEstimates, concealedKinds) else null
        for (seat in view.seats().indices) {
            if (seat == view.viewerSeat()) continue
            val weight = if (washizu) WashizuSeries.dangerWeight(view.viewerSeat(), seat) else 1.0
            val opponent = view.seats()[seat]
            var river = 0L
            opponent.river().forEach { river = river or (1L shl Tile.kind(it.tile())) }
            val open = opponent.melds().count { !it.closed() }
            val isRiichi = riichiFlags[seat]
            var han = if (isRiichi) 1 else 0
            var bonus = opponent.norths().size
            opponent.norths().forEach { bonus += value.bonus(it) }
            val wind = Tile.EAST + Math.floorMod(seat - view.dealer(), view.rules().players())
            opponent.melds().forEach { meld ->
                meld.tiles().forEach { bonus += value.bonus(it) }
                if (meld.type() != Meld.Type.SEQUENCE) {
                    if (meld.kind() >= Tile.WHITE) han++
                    if (meld.kind() == wind) han++
                    if (meld.kind() == Tile.EAST + view.round() / view.rules().players()) han++
                }
            }
            if (opponent.melds().size == 4 && opponent.melds().none { it.type() == Meld.Type.SEQUENCE }) han += 2
            // Conditional payout scenarios use actual point tables. Concealed
            // bonuses are an exchangeable estimate from public remaining counts,
            // never an inspection of concealed identities or an asserted han.
            val glass = if (washizu) opponent.hand().filter(view.rules()::glassTile) else emptyList()
            bonus += glass.sumOf(value::bonus)
            val hiddenBonus = (opponent.hand().size - glass.size) * bonusMass / concealedTotal
            val baseHan = maxOf(view.rules().minHan().toDouble(), han.toDouble()) + bonus + hiddenBonus
            val estimate = RiichiHandAnalyzer.estimatedPayment(
                baseHan,
                seat == view.dealer(),
                true,
                view.rules(),
            )
            threatValues[seat][0] = estimate
            if (washizu) {
                val glassEstimate = washizuEstimates!![seat]
                if (weight == 0.0) {
                    if (seat == principalSeat && glassEstimate != null) {
                        principalTenpai = glassEstimate.tenpaiProbability
                        principalWaits = glassEstimate.waitProbability
                        principalBaseHan = baseHan
                    }
                    continue
                }
                val pressure = glassEstimate?.tenpaiProbability ?: if (isRiichi) 1.0 else 0.0
                val threat = Threat(seat, river, pressure, estimate, open == 0, isRiichi, opponent.melds().size,
                    baseHan, weight, glass, glassEstimate?.chankanWaits ?: 0L)
                threats += threat
                val useFallback = glassEstimate == null || (isRiichi && !glassEstimate.hasTenpaiSample)
                for (kind in 0 until 34) {
                    risks[seat][kind] = if (useFallback) risk(threat, kind) else glassEstimate.waitProbability[kind]
                }
            } else {
                // Visible yaku/bonus content and elapsed turns strengthen an open-hand signal;
                // neither calls nor discards prove tenpai or concealed yaku.
                val progress = minOf(1.0, opponent.river().size / 16.0)
                var pressure = if (isRiichi) {
                    1.0
                } else if (open == 0) {
                    maxOf(0.0, progress - 0.65) * 0.5
                } else {
                    minOf(0.9, open * 0.14 + progress * 0.28 + (if (han > 0) 0.12 else 0.0) + minOf(4, bonus) * 0.04)
                }
                if (level == BotDifficulty.EASY && !isRiichi && !(open >= 2 && han > 0 && bonus >= 2)) {
                    pressure = 0.0
                }
                val threat = Threat(seat, river, pressure, estimate, open == 0, isRiichi, opponent.melds().size, baseHan)
                threats += threat
                for (kind in 0 until 34) risks[seat][kind] = risk(threat, kind)
            }
        }
    }

    private fun contains(mask: Long, kind: Int): Boolean = mask and (1L shl kind) != 0L

    private fun supplyScale(a: Int, b: Int): Double = when (minOf(unseenKinds[a], unseenKinds[b])) {
        0 -> 0.0
        1 -> 0.40
        2 -> 0.75
        else -> 1.0
    }

    private fun threatValue(threat: Threat, extraBonus: Int): Double {
        val b = extraBonus.coerceIn(0, 6)
        val cached = threatValues[threat.seat][b]
        if (cached >= 0.0) return cached
        val computed = RiichiHandAnalyzer.estimatedPayment(
            threat.baseHan + b,
            threat.seat == view.dealer(),
            true,
            view.rules(),
        )
        threatValues[threat.seat][b] = computed
        return computed
    }

    private fun risk(threat: Threat, kind: Int): Double {
        if (contains(threat.river, kind)) return 0.0 // Genbutsu applies to this opponent only.
        if (threat.riichi && contains(view.riichiSafeTiles().getOrDefault(threat.seat, 0L), kind)) return 0.0
        val pair = when (unseenKinds[kind]) {
            0 -> 0.0
            1 -> 0.10
            2 -> 0.22
            else -> 0.38
        }
        // Four fixed groups leave only a single concealed tile: ron must complete its pair.
        if (threat.fixedMelds == 4) return pair
        if (level == BotDifficulty.EASY) return if (Tile.terminalOrHonor(kind)) 0.8 else 1.0
        // Keep a residual for tanki/shanpon, chiitoitsu and (closed hands) kokushi.
        val special = if (threat.closed && Tile.terminalOrHonor(kind)) 0.06 else 0.02
        if (kind >= 27) {
            if (!threat.closed) {
                val seatWind = Tile.EAST + Math.floorMod(threat.seat - view.dealer(), view.rules().players())
                val roundWind = Tile.EAST + view.round() / view.rules().players()
                val yakuhai = (if (kind >= Tile.WHITE) 1 else 0) +
                    (if (kind == seatWind) 1 else 0) +
                    (if (kind == roundWind) 1 else 0)
                if (yakuhai > 0 && unseenKinds[kind] >= 2) {
                    return pair + special + (if (unseenKinds[kind] == 2) 0.10 else 0.18)
                }
                if (yakuhai == 0) {
                    return pair * 0.75 + 0.01
                }
            }
            return pair + special
        }
        val num = kind % 9
        val safeMask = threat.river or (if (threat.riichi) view.riichiSafeTiles().getOrDefault(threat.seat, 0L) else 0L)
        val sujiFactor = if (threat.riichi) 0.12 else 0.45
        var sequence = 0.0
        if (num >= 2) {
            val scale = supplyScale(kind - 2, kind - 1)
            sequence += if (num == 2) {
                0.10 * scale
            } else {
                0.34 * scale * (if (contains(safeMask, kind - 3)) sujiFactor else 1.0)
            }
        }
        if (num in 1..7) {
            sequence += 0.11 * supplyScale(kind - 1, kind + 1)
        }
        if (num <= 6) {
            val scale = supplyScale(kind + 1, kind + 2)
            sequence += if (num == 6) {
                0.10 * scale
            } else {
                0.34 * scale * (if (contains(safeMask, kind + 3)) sujiFactor else 1.0)
            }
        }
        return pair + sequence + special
    }

    fun riskAgainst(seat: Int, kind: Int): Double = risks[seat][kind]

    fun expectedHandCount(threat: Threat, kind: Int): Double {
        val hidden = view.seats()[threat.seat].hand().size - threat.glass.size
        return threat.glass.count { Tile.kind(it) == kind } + hidden * concealedKinds[kind] / concealedTotal.toDouble()
    }

    fun hasPrincipal(): Boolean = principalSeat >= 0

    private fun principalValue(extraBonus: Int): Double {
        val b = extraBonus.coerceIn(0, 6)
        val cached = threatValues[principalSeat][b]
        if (cached >= 0.0) return cached
        val computed = RiichiHandAnalyzer.estimatedPayment(
            principalBaseHan + b,
            principalSeat == view.dealer(),
            true,
            view.rules(),
        )
        threatValues[principalSeat][b] = computed
        return computed
    }

    /**
     * Sashikomi bonus for a Washizu partner discarding a likely winning tile for its own principal,
     * applied only when the tile does not raise danger against the other team.
     */
    fun sashikomiBonus(tile: Int, minDanger: Double): Double {
        if (principalSeat < 0 || tile < 0 || principalTenpai <= 0.0) return 0.0
        val waitProb = principalWaits[Tile.kind(tile)]
        if (waitProb <= 0.0) return 0.0
        val tileDanger = danger(tile)
        if (tileDanger >= 0.08 || tileDanger > minDanger + 0.01) return 0.0
        return SASHIKOMI_SCALE * principalTenpai * waitProb * principalValue(value.bonus(tile)) / 3000.0
    }

    @JvmOverloads
    fun danger(tile: Int, addedKan: Boolean = false): Double {
        val kind = Tile.kind(tile)
        val bonus = value.bonus(tile)
        return threats.sumOf { threat ->
            val risk = if (addedKan && contains(threat.chankanWaits, kind)) 1.0 else risks[threat.seat][kind]
            threat.weight * risk * threat.pressure * threatValue(threat, bonus) / 3000.0
        }
    }

    fun pressure(): Double = threats.sumOf { it.pressure }

    // A conditional open-hand payout is not an established tenpai threat.
    // Use the same public pressure here as in discard danger; riichi stays at 1.
    fun strongestValue(): Double = threats.asSequence().filter { it.pressure >= 0.4 }.maxOfOrNull { it.value * it.pressure } ?: 0.0

    fun mode(hand: BotAnalysis.Evaluation): Mode {
        if (pressure() < 0.5) return Mode.PUSH
        val draws = view.remaining() / view.rules().players()
        if (level == BotDifficulty.EASY) return if (hand.shanten >= 3) Mode.FOLD else Mode.CAUTIOUS
        val urgency = placementUrgency(hand.points)
        val goodTenpai = hand.shanten == 0 && hand.waits.quality() >= 3 && hand.points * urgency >= strongestValue()
        val goodApproach = hand.shanten == 1 && hand.live >= 14 && hand.potential.viable &&
            hand.points * urgency >= strongestValue() * 1.5 && draws >= 5
        if (goodTenpai || goodApproach && pressure() < 1.5) return Mode.PUSH
        // Several weak signals still affect each discard's risk. Their sum alone
        // must not turn uncertain opponents into an established tenpai threat.
        val established = threats.any { it.pressure >= 0.65 }
        if (!established && (hand.shanten == 0 || draws > hand.shanten + 1)) return Mode.CAUTIOUS
        if (
            hand.shanten >= 2 || hand.live == 0 || hand.shanten > 0 && draws <= hand.shanten + 1 ||
            hand.shanten == 0 && (hand.waits.quality() <= 0.0 || hand.waits.ronTiles == 0 && draws == 0) ||
            level == BotDifficulty.HARD && hand.shanten > 0 &&
            (pressure() >= 1.5 || hand.points * urgency < strongestValue())
        ) return Mode.FOLD
        return Mode.CAUTIOUS
    }

    fun placementUrgency(points: Double): Double {
        val scheduled = view.rules().scheduledRounds()
        if (view.round() < scheduled - 2) return 1.0
        val own = view.seats()[view.viewerSeat()].points()
        var above = Int.MAX_VALUE
        var below = Int.MAX_VALUE
        for (seat in view.seats().indices) {
            if (seat == view.viewerSeat()) continue
            val difference = view.seats()[seat].points() - own
            if (difference >= 0) above = minOf(above, difference) else below = minOf(below, -difference)
        }
        val pot = view.riichiSticks() * 1000
        if (view.round() == scheduled - 2) {
            if (above == Int.MAX_VALUE && below >= 12000) return 0.90
            if (below == Int.MAX_VALUE) return 1.10
            return 1.0
        }
        val dealer = view.viewerSeat() == view.dealer()
        if (above == Int.MAX_VALUE) return if (dealer || below < 4000) 0.85 else 0.75
        if (points + pot >= above) return 1.25
        if (points * 2 + pot >= above || below == Int.MAX_VALUE || dealer) return 1.15
        return 1.0
    }

    fun penalty(tile: Int, mode: Mode): Double = danger(tile) * when (mode) {
        Mode.PUSH -> 7
        Mode.CAUTIOUS -> 30
        Mode.FOLD -> 100
    }

    fun reserve(state: BotAnalysis.State): Double {
        if (level != BotDifficulty.HARD || pressure() < 0.5) return 0.0
        var safeKinds = 0L
        state.hand().forEach { if (danger(it) < 0.08) safeKinds = safeKinds or (1L shl Tile.kind(it)) }
        return minOf(2, java.lang.Long.bitCount(safeKinds)) * 3.0
    }

    companion object {
        private const val SASHIKOMI_SCALE = 120.0
    }
}
