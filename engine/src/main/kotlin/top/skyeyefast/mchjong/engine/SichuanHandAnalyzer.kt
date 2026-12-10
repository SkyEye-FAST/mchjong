package top.skyeyefast.mchjong.engine

import mahjongutils.models.Tile as LibraryTile
import mahjongutils.shanten.CommonShantenArgs
import mahjongutils.shanten.ShantenWithoutGot

/** Sichuan shape and fan analysis; input collections are not modified. */
object SichuanHandAnalyzer {
    @JvmRecord
    data class Progress(val shanten: Int, val effectiveKinds: Set<Int>, val remainingCount: Int)

    /**
     * Post-discard progress for [voidSuit] 0..2 (characters, circles, bamboo).
     * Requires 13 concealed-equivalent tiles, unique Sichuan physical IDs and no sequence melds.
     * Regular shapes use mahjong-utils; Sichuan counts a four as two pairs.
     * [visible] is deduplicated with owned tiles; invalid visible IDs are ignored and exhausted kinds excluded.
     */
    @JvmStatic
    fun analyze(hand: List<Int>, melds: List<Meld>, voidSuit: Int, visible: List<Int>): Progress {
        val owned = hand + melds.flatMap { it.tiles() }
        require(voidSuit in 0..2 && hand.size + 3 * melds.size == 13
            && owned.all { it in 0..<108 } && owned.distinct().size == owned.size
            && melds.none { it.type() == Meld.Type.SEQUENCE })
        // The library infers the required concealed groups from 13 - 3 * meld count.
        val regular = MahjongUtilsInterop.analyze(CommonShantenArgs(hand.map {
            LibraryTile[Tile.notation(Tile.kind(it))]
        }, bestShantenOnly = true), false).regular.shantenInfo as ShantenWithoutGot
        val counts = IntArray(27)
        hand.forEach { counts[Tile.kind(it)]++ }
        val pairs = if (melds.isEmpty()) 6 - counts.sumOf { it / 2 } else Int.MAX_VALUE
        val shanten = minOf(regular.shantenNum, pairs)
        val effective = sortedSetOf<Int>()
        if (regular.shantenNum == shanten) effective += regular.advance.map { Tile.parseKind(it.toString()) }
        if (pairs == shanten) effective += (0..<27).filter { counts[it] % 2 == 1 }
        val known = (owned + visible).filter { it in 0..<108 }.toSet().groupingBy(Tile::kind).eachCount()
        effective.removeIf { it / 9 == voidSuit || (known[it] ?: 0) >= 4 }
        return Progress(shanten, java.util.Collections.unmodifiableSet(effective), effective.sumOf { 4 - (known[it] ?: 0) })
    }

    /**
     * Post-discard progress for [voidSuit] 0..2, allowing concealed void-suit tiles in [hand].
     * Void-suit tiles cannot form melds or pairs and must be discarded; no void-suit kind is effective.
     */
    @JvmSynthetic
    internal fun progress(hand: List<Int>, melds: List<Meld>, voidSuit: Int): Pair<Int, Set<Int>> {
        val concealed = IntArray(27)
        for (tile in hand) {
            val kind = Tile.kind(tile)
            if (kind / 9 != voidSuit) concealed[kind]++
        }
        val fixed = IntArray(27)
        for (meld in melds) for (tile in meld.tiles()) fixed[Tile.kind(tile)]++
        val regular = regularProgress(concealed, fixed, 4 - melds.size, voidSuit)
        val best = if (melds.isEmpty()) regular.best(sevenPairsProgress(concealed, voidSuit)) else regular
        val effective = (0..<27).filterTo(sortedSetOf()) { best.improvesWith(it) }
        return best.missing - 1 to effective
    }

    private data class Distance(val missing: Int, val improving: Int = 0) {
        fun improvesWith(kind: Int): Boolean = improving and (1 shl kind) != 0
        fun adding(shortfall: Int, kind: Int): Distance =
            if (shortfall <= 0) this else Distance(missing + shortfall, improving or (1 shl kind))
        operator fun plus(other: Distance): Distance = Distance(missing + other.missing, improving or other.improving)
        fun best(other: Distance?): Distance = when {
            other == null || missing < other.missing -> this
            missing > other.missing -> other
            else -> Distance(missing, improving or other.improving)
        }
    }

    private data class State(val carry: Int, val next: Int, val groups: Int, val pairs: Int)

    private fun regularProgress(concealed: IntArray, fixed: IntArray, needed: Int, voidSuit: Int): Distance {
        var combined = Array(needed + 1) { arrayOfNulls<Distance>(2) }
        combined[0][0] = Distance(0)
        for (suit in 0..2) {
            if (suit == voidSuit) continue
            var states = mapOf(State(0, 0, 0, 0) to Distance(0))
            for (rank in 0..8) {
                val kind = suit * 9 + rank
                val updated = HashMap<State, Distance>()
                for ((state, distance) in states) {
                    val maxSequences = if (rank <= 6) needed - state.groups else 0
                    for (sequences in 0..maxSequences) for (triplet in 0..1) for (pair in 0..1) {
                        val groups = state.groups + sequences + triplet
                        val pairs = state.pairs + pair
                        val target = state.carry + sequences + 3 * triplet + 2 * pair
                        if (groups > needed || pairs > 1 || target > 4 - fixed[kind]) continue
                        val next = State(state.next + sequences, sequences, groups, pairs)
                        updated[next] = distance.adding(target - concealed[kind], kind).best(updated[next])
                    }
                }
                states = updated
            }
            val next = Array(needed + 1) { arrayOfNulls<Distance>(2) }
            for (groups in 0..needed) for (pairs in 0..1) {
                val previous = combined[groups][pairs] ?: continue
                for ((state, distance) in states) {
                    if (state.carry != 0 || state.next != 0) continue
                    val totalGroups = groups + state.groups
                    val totalPairs = pairs + state.pairs
                    if (totalGroups > needed || totalPairs > 1) continue
                    next[totalGroups][totalPairs] = (previous + distance).best(next[totalGroups][totalPairs])
                }
            }
            combined = next
        }
        return checkNotNull(combined[needed][1])
    }

    private fun sevenPairsProgress(concealed: IntArray, voidSuit: Int): Distance {
        var existingPairs = 0
        var oddCount = 0
        for (kind in 0..<27) {
            if (kind / 9 == voidSuit) continue
            existingPairs += concealed[kind] / 2
            if (concealed[kind] % 2 == 1) oddCount++
        }
        val neededPairs = 7 - existingPairs
        val missing = neededPairs + maxOf(0, neededPairs - oddCount)
        var improving = 0
        val needSingles = oddCount < neededPairs
        for (kind in 0..<27) {
            if (kind / 9 == voidSuit || concealed[kind] >= 4) continue
            if (concealed[kind] % 2 == 1 || needSingles) improving = improving or (1 shl kind)
        }
        return Distance(missing, improving)
    }

    /** Scores a complete [hand]; invalid size, physical IDs, duplicates, sequences or non-winning shapes return null. */
    @JvmStatic
    fun score(hand: List<Int>, melds: List<Meld>, rules: SichuanRules,
              afterKong: Boolean, shootAfterKong: Boolean, robbing: Boolean, lastTile: Boolean): SichuanSettlement.Score? {
        val owned = hand + melds.flatMap { it.tiles() }
        if (hand.size + melds.size * 3 != 14 || melds.any { it.type() == Meld.Type.SEQUENCE }
            || owned.any { it !in 0..<108 } || owned.distinct().size != owned.size) return null
        val counts = IntArray(27)
        hand.forEach { counts[Tile.kind(it)]++ }
        val sevenPairs = melds.isEmpty() && counts.all { it % 2 == 0 }
        val allPungs = counts.count { it % 3 == 2 } == 1 && counts.all { it % 3 != 1 }
        val regular = MahjongUtilsInterop.analyze(CommonShantenArgs(hand.map {
            LibraryTile[Tile.notation(Tile.kind(it))]
        }, bestShantenOnly = true), false).regular.shantenInfo.shantenNum == -1
        if (!sevenPairs && !regular) return null
        val patterns = mutableListOf<SichuanSettlement.Fan>()
        if (sevenPairs) patterns += SichuanSettlement.Fan.SEVEN_PAIRS
        else if (allPungs) {
            patterns += SichuanSettlement.Fan.ALL_PUNGS
            if (melds.size == 4) patterns += SichuanSettlement.Fan.GOLDEN_SINGLE_WAIT
        }
        if (owned.map { Tile.kind(it) / 9 }.distinct().size == 1) patterns += SichuanSettlement.Fan.FULL_FLUSH
        val kongKinds = melds.filter { it.quad() }.map { it.kind() }.toSet()
        owned.groupBy { Tile.kind(it) }.filter { it.value.size == 4 }.forEach { (kind, _) ->
            patterns += if (rules.separateKongFan() && kind in kongKinds) SichuanSettlement.Fan.KONG else SichuanSettlement.Fan.ROOT
        }
        if (afterKong) patterns += SichuanSettlement.Fan.WIN_AFTER_KONG
        if (shootAfterKong) patterns += SichuanSettlement.Fan.SHOOT_AFTER_KONG
        if (robbing) patterns += SichuanSettlement.Fan.ROBBING_KONG
        if (lastTile) patterns += SichuanSettlement.Fan.UNDER_THE_SEA
        val fan = patterns.sumOf { if (it == SichuanSettlement.Fan.SEVEN_PAIRS || it == SichuanSettlement.Fan.FULL_FLUSH) 2 else 1 }
        return SichuanSettlement.Score(fan, rules.value(fan), patterns)
    }

    /**
     * Maximum structural base value over non-void completions, without situational fan or public-copy availability.
     * Returns zero when the void suit is unset or still held, the hand size is wrong, or no completion scores.
     */
    @JvmStatic
    fun readyValue(hand: List<Int>, melds: List<Meld>, voidSuit: Int, rules: SichuanRules): Int {
        var value = 0
        forEachCompletion(hand, melds, voidSuit, rules) { _, score -> value = maxOf(value, score.value()) }
        return value
    }

    /** Tile kinds that score under the same completion rules as [readyValue]. */
    @JvmStatic
    fun waits(hand: List<Int>, melds: List<Meld>, voidSuit: Int, rules: SichuanRules): List<Int> = buildList {
        forEachCompletion(hand, melds, voidSuit, rules) { kind, _ -> add(kind) }
    }

    private inline fun forEachCompletion(hand: List<Int>, melds: List<Meld>, voidSuit: Int, rules: SichuanRules,
                                         accept: (Int, SichuanSettlement.Score) -> Unit) {
        val owned = hand + melds.flatMap { it.tiles() }
        if (voidSuit < 0 || owned.any { Tile.kind(it) / 9 == voidSuit } || hand.size + melds.size * 3 != 13) return
        for (kind in 0..<27) {
            if (kind / 9 == voidSuit || owned.count { Tile.kind(it) == kind } >= 4) continue
            val tile = (kind * 4..<kind * 4 + 4).first { it !in owned }
            val completion = score(hand + tile, melds, rules, false, false, false, false) ?: continue
            accept(kind, completion)
        }
    }
}
