package top.skyeyefast.mchjong.engine

import mahjongutils.CalcContext
import mahjongutils.hora.HoraHandPattern
import mahjongutils.hora.HoraOptions
import mahjongutils.hora.RegularHoraHandPattern
import mahjongutils.hanhu.HanHuOptions
import mahjongutils.hanhu.getChildPointByHanHu
import mahjongutils.hanhu.getParentPointByHanHu
import mahjongutils.models.Furo
import mahjongutils.models.MentsuType
import mahjongutils.models.Wind
import mahjongutils.models.Tile as LibraryTile
import mahjongutils.models.hand.RegularHandPattern
import mahjongutils.models.hand.Hand
import mahjongutils.shanten.ShantenWithGot
import mahjongutils.shanten.ShantenWithoutGot
import mahjongutils.shanten.CommonShantenArgs
import mahjongutils.shanten.UnionShantenResult
import mahjongutils.yaku.Yakus

/** Riichi analysis and scoring over engine tile IDs; input collections are not modified. */
object RiichiHandAnalyzer {
    private fun options(rules: RiichiRules) = HoraOptions(aotenjou = false, allowKuitan = rules.kuitan(),
        hasRenpuuJyantouHu = rules.doubleWindPairFu(), hasKiriageMangan = rules.kiriageMangan(),
        hasKazoeYakuman = rules.kazoeYakuman(), hasMultipleYakuman = rules.doubleYakuman(), hasComplexYakuman = rules.compoundYakuman())

    private fun tiles(ids: List<Int>) = ids.map { LibraryTile[Tile.notation(Tile.kind(it))] }
    private fun furo(melds: List<Meld>) = melds.map { Furo(MahjongUtilsInterop.meldNotation(it)) }
    internal fun kind(tile: LibraryTile) = Tile.parseKind(tile.toString())

    // Shanten concerns only the concealed remainder. Passing declared quads to
    // mahjong-utils 0.7.7's move-suggestion API incorrectly suggests declaring those
    // quads again. Keep fixed melds out of the move search until upstream excludes
    // already-declared quads, and attach them to scoring patterns instead.
    private fun analyze(hand: List<Int>, melds: List<Meld>, best: Boolean, goodShape: Boolean = false,
                        context: CalcContext? = null): UnionShantenResult {
        val args = CommonShantenArgs(tiles(hand), bestShantenOnly = best)
        val result = context?.memo(args to goodShape) { MahjongUtilsInterop.analyze(args, goodShape) }
            ?: MahjongUtilsInterop.analyze(args, goodShape)
        if (melds.isEmpty()) return result
        val declared = furo(melds)
        val patterns = result.regular.hand.patterns.map { it.copy(k = 4, furo = declared) }
        val regular = result.regular.copy(hand = Hand(result.hand.tiles, declared, patterns))
        return result.copy(hand = regular.hand, regular = regular)
    }

    fun shantenNumber(hand: List<Int>, melds: List<Meld>): Int =
        analyze(hand, melds, true).shantenInfo.shantenNum

    /** Structural winning kinds for the pre-draw [hand], excluding fifth copies owned in [hand] or [melds]; no yaku check. */
    @JvmStatic
    fun waits(hand: List<Int>, melds: List<Meld>): Set<Int> {
        if (hand.size % 3 != 1) return emptySet()
        val result = analyze(hand, melds, true).shantenInfo
        return if (result is ShantenWithoutGot && result.shantenNum == 0) {
            val owned = hand + melds.flatMap { it.tiles() }
            result.advance.map(::kind).filter { wait -> owned.count { Tile.kind(it) == wait } < 4 }.toSortedSet()
        } else emptySet()
    }

    @JvmStatic
    fun tenpaiDiscards(hand: List<Int>, melds: List<Meld>): Set<Int> {
        if (hand.size % 3 != 2) return emptySet()
        return hand.asSequence().map(Tile::kind).distinct().filter { discard ->
            waits(hand - hand.first { Tile.kind(it) == discard }, melds).isNotEmpty()
        }.toSet()
    }

    @JvmStatic
    fun bestDiscardKinds(hand: List<Int>, melds: List<Meld>): Set<Int> {
        val result = analyze(hand, melds, false).shantenInfo
        if (result !is ShantenWithGot || result.discardToAdvance.isEmpty()) return emptySet()
        val minimum = result.discardToAdvance.values.minOf { it.shantenNum }
        return result.discardToAdvance.filterValues { it.shantenNum == minimum }.keys.map(::kind).toSet()
    }

    private fun efficiency(result: ShantenWithoutGot) = TileEfficiency(result.shantenNum,
        result.advance.map(::kind).toSet(), result.goodShapeAdvance.orEmpty().map(::kind).toSet())

    @JvmStatic @JvmOverloads
    fun discardEfficiency(hand: List<Int>, melds: List<Meld>, goodShape: Boolean = true): Map<Int, TileEfficiency> {
        val result = analyze(hand, melds, false, goodShape).shantenInfo as? ShantenWithGot ?: return emptyMap()
        return result.discardToAdvance.mapKeys { kind(it.key) }.mapValues { efficiency(it.value) }
    }

    /** All minimum-shanten discards, including ties across regular and special hands, keyed by tile kind. */
    @JvmStatic
    fun bestDiscardEfficiency(hand: List<Int>, melds: List<Meld>): Map<Int, TileEfficiency> {
        // An effective draw from one shanten has minimum zero, so all tenpai
        // discards survive this search without analyzing retreat branches.
        val result = analyze(hand, melds, true).shantenInfo as? ShantenWithGot ?: return emptyMap()
        return result.discardToAdvance.mapKeys { kind(it.key) }.mapValues { efficiency(it.value) }
    }

    @JvmStatic @JvmOverloads
    fun handEfficiency(hand: List<Int>, melds: List<Meld>, goodShape: Boolean = true): TileEfficiency =
        efficiency(analyze(hand, melds, false, goodShape).shantenInfo as ShantenWithoutGot)

    /** Hypothetical 30/40-fu payout scenarios, not a yaku or completed-hand claim. */
    fun estimatedPayment(han: Double, dealer: Boolean, ronOnly: Boolean, rules: RiichiRules): Double {
        val lower = kotlin.math.floor(han).toInt().coerceAtLeast(1)
        val fraction = (han - lower).coerceIn(0.0, 1.0)
        val pointOptions = HanHuOptions(hasKiriageMangan = rules.kiriageMangan(), hasKazoeYakuman = rules.kazoeYakuman())
        fun payment(h: Int): Double = listOf(30, 40).map { fu ->
            val parent = getParentPointByHanHu(h, fu, pointOptions)
            val child = getChildPointByHanHu(h, fu, pointOptions)
            val ron = if (dealer) parent.ron.toDouble() else child.ron.toDouble()
            val tsumo = if (dealer) parent.tsumo.toDouble() * (rules.players() - 1)
                else child.tsumoParent.toDouble() + child.tsumoChild.toDouble() * (rules.players() - 2)
            if (ronOnly) ron else (ron + tsumo) / 2
        }.average()
        return payment(lower) * (1 - fraction) + payment(lower + 1) * fraction
    }

    /** Conditional extra-dora payout using an already legal hand's yaku and fu. */
    @JvmStatic
    fun bonusPayment(score: HandScore, extraDora: Int, dealer: Boolean, rules: RiichiRules): Int {
        require(extraDora >= 0)
        if (score.yakuman() > 0 || extraDora == 0) return if (score.ron() > 0) score.ron()
            else if (dealer) score.tsumoDealer() * (rules.players() - 1)
            else score.tsumoDealer() + score.tsumoChild() * (rules.players() - 2)
        val han = score.han() + extraDora
        val pointHan = if (rules.kiriageMangan() && han == 3 && score.fu() == 60) 5 else han
        val options = HanHuOptions(hasKiriageMangan = rules.kiriageMangan(), hasKazoeYakuman = rules.kazoeYakuman())
        val parent = getParentPointByHanHu(pointHan, score.fu(), options)
        val child = getChildPointByHanHu(pointHan, score.fu(), options)
        return (if (score.ron() > 0) {
            if (dealer) parent.ron else child.ron
        } else if (dealer) parent.tsumo * (rules.players() - 1).toUInt()
        else child.tsumoParent + child.tsumoChild * (rules.players() - 2).toUInt()).toInt()
    }

    @JvmStatic
    fun riichiKanKeepsMelds(handBeforeDraw: List<Int>, melds: List<Meld>, kanKind: Int): Boolean {
        // Inspect the original tenpai decompositions, including shapes whose
        // completing tile would be a fifth copy (WRC 8.9.1), not just live waits.
        val analysis = analyze(handBeforeDraw, melds, true)
        if (analysis.shantenInfo.shantenNum != 0) return false
        return analysis.hand.patterns.all { pattern ->
            pattern is RegularHandPattern && pattern.menzenMentsu.any {
                it.type == MentsuType.Kotsu && kind(it.tile) == kanKind
            }
        }
    }

    /**
     * Chooses the qualifying interpretation with the largest total payment under [rules].
     * [hand] contains the concealed remainder: append [winningTile] when its size plus three per meld is 13,
     * otherwise analyze it as complete. [selfWind] and [roundWind] are wind indices 0..3 (East through North).
     * Returns null for a non-winning shape or no qualifying yaku, except the configured Renhou alternative.
     * Tile, wind and yaku-name conversion failures propagate to the caller.
     */
    @JvmStatic
    fun score(hand: List<Int>, melds: List<Meld>, winningTile: Int, tsumo: Boolean,
              selfWind: Int, roundWind: Int, dora: Int, extra: List<String>, rules: RiichiRules): HandScore? =
        score(hand, melds, winningTile, tsumo, selfWind, roundWind, dora, extra, rules, null)

    internal fun score(hand: List<Int>, melds: List<Meld>, winningTile: Int, tsumo: Boolean,
                       selfWind: Int, roundWind: Int, dora: Int, extra: List<String>, rules: RiichiRules,
                       context: CalcContext?): HandScore? =
        scorePattern(hand, melds, winningTile, tsumo, selfWind, roundWind, dora, extra, rules, context)?.score

    internal data class ScoredPattern(val pattern: HoraHandPattern?, val score: HandScore)

    internal fun scorePattern(hand: List<Int>, melds: List<Meld>, winningTile: Int, tsumo: Boolean,
                              selfWind: Int, roundWind: Int, dora: Int, extra: List<String>, rules: RiichiRules,
                              context: CalcContext? = null): ScoredPattern? {
        val complete = if (hand.size + melds.size * 3 == 13) hand + winningTile else hand
        val analysis = analyze(complete, melds, true, context = context)
        if (analysis.shantenInfo.shantenNum != -1) return null
        val options = options(rules)
        val yakus = Yakus(options)
        val renhou = rules.renhouMangan() && !tsumo && selfWind != 0 && extra.contains("Renhou")
        val extraYaku = extra.filter { it !in setOf("Renhou", "RiichiDiscard", "AfterKongDiscard") && (it != "Ippatsu" || rules.ippatsu()) }.map(yakus::getYaku).toSet()
        val agari = LibraryTile[Tile.notation(Tile.kind(winningTile))]
        val self = Wind.entries[selfWind]
        val round = Wind.entries[roundWind]

        // The upstream convenience function compares han before fu. A 3-han 70-fu
        // interpretation can beat 4-han 30-fu, so compare actual payments instead.
        val candidates = analysis.hand.patterns.flatMap {
            HoraHandPattern.build(it, agari, tsumo, self, round)
        }.mapNotNull { pattern ->
            val result = MahjongUtilsInterop.score(pattern, dora, extraYaku, options)
            val closed = melds.all(Meld::closed)
            val selection = rules.yakuSelection()
            val facts = if (selection.isDefault()) null else RiichiYakuFacts.of(pattern, complete, melds, extra)
            val matched = if (facts == null) emptyList() else selection.matching(facts)
            val excluded = YakuSet.excluded(matched)
            val native = (if (facts == null) result.yaku else RiichiNativeAwards.find(pattern, facts, yakus, extraYaku, selection))
                .filter { YakuCatalog.awardId(it.name) !in excluded }
                .map { HandScore.Yaku(it.name, it.han - if (closed) 0 else it.furoLoss, it.isYakuman) }
            val custom = matched.filter { it.id() !in excluded }.map {
                val yakuman = it.reward().type() == YakuSet.RewardType.YAKUMAN
                HandScore.Yaku(it.id(), it.reward().value(closed) * if (yakuman) 13 else 1, yakuman)
            }
            val found = native + custom
            val hasYakuman = found.any { it.yakuman() }
            val awards = found.filter { !hasYakuman || it.yakuman() }.sortedBy { it.name() }
            val awardHan = if (hasYakuman && !rules.compoundYakuman()) awards.maxOf { it.han() } else awards.sumOf { it.han() }
            val han = awardHan + if (hasYakuman) 0 else dora
            val excludedIppatsu = if (!rules.ippatsuCountsTowardMinimum() && awards.any { it.name() == "Ippatsu" }) 1 else 0
            if (awards.isEmpty() || !hasYakuman && awardHan - excludedIppatsu < rules.minHan()) return@mapNotNull null
            val yakuman = if (hasYakuman) han / 13 else 0
            // mahjong-utils 0.8.0 overcounts terminal or honor triplets completed by ron as 6 fu instead of 4.
            val fu = if (pattern is RegularHoraHandPattern) roundFuUp(regularFuItems(pattern, rules).sumOf(FuItem::fu)) else result.hu
            ScoredPattern(pattern, paid(han, fu, yakuman, tsumo, selfWind == 0, awards,
                if (yakuman > 0) 0 else dora, rules))
        }
        val result = candidates.maxWithOrNull(compareBy({
            val s = it.score
            if (!tsumo) s.ron() else if (selfWind == 0) s.tsumoDealer() * (rules.players() - 1)
            else s.tsumoDealer() + s.tsumoChild() * (rules.players() - 2)
        }, { it.score.han() }, { it.score.fu() }))
        // WRC renhou is an alternative mangan, never five han added to the regular hand.
        if (renhou && (result == null || result.score.ron() <= 8000))
            return ScoredPattern(null, HandScore(5, 0, 0, 8000, 0, 0, listOf(HandScore.Yaku("Renhou", 5, false)), 0))
        return result
    }

    /** Prices a han and fu total under the rules' kiriage and kazoe settings; [yakuman] is the yakuman multiple. */
    internal fun paid(han: Int, fu: Int, yakuman: Int, tsumo: Boolean, dealer: Boolean,
                      awards: List<HandScore.Yaku>, dora: Int, rules: RiichiRules): HandScore {
        // mahjong-utils 0.7.7 omits 3-han 60-fu kiriage and applies the kazoe switch to natural
        // yakuman payments. Correct the point-table inputs until upstream handles both cases;
        // ScoringBridgeTest covers these corrections.
        val pointHan = if (yakuman > 0) 13 else if (rules.kiriageMangan() && han == 3 && fu == 60) 5 else han
        val pointOptions = HanHuOptions(hasKiriageMangan = rules.kiriageMangan(),
            hasKazoeYakuman = yakuman > 0 || rules.kazoeYakuman())
        val parent = getParentPointByHanHu(pointHan, fu.coerceAtLeast(20), pointOptions)
        val child = getChildPointByHanHu(pointHan, fu.coerceAtLeast(20), pointOptions)
        val multiplier = yakuman.coerceAtLeast(1).toULong()
        return HandScore(han, fu, yakuman,
            if (tsumo) 0 else Math.toIntExact(((if (dealer) parent.ron else child.ron) * multiplier).toLong()),
            if (!tsumo) 0 else Math.toIntExact(((if (dealer) parent.tsumo else child.tsumoParent) * multiplier).toLong()),
            if (!tsumo) 0 else Math.toIntExact(((if (dealer) parent.tsumo else child.tsumoChild) * multiplier).toLong()),
            awards, dora)
    }
}
