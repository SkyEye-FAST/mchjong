package top.skyeyefast.mchjong.engine

import top.skyeyefast.hongkong.Flower
import top.skyeyefast.hongkong.Group
import top.skyeyefast.hongkong.GroupType
import top.skyeyefast.hongkong.Hand
import top.skyeyefast.hongkong.HongKongMahjong
import top.skyeyefast.hongkong.HongKongScore
import top.skyeyefast.hongkong.HongKongScoring
import top.skyeyefast.hongkong.KongReplacement
import top.skyeyefast.hongkong.OpeningWin
import top.skyeyefast.hongkong.WinContext
import top.skyeyefast.hongkong.WinMethod
import top.skyeyefast.hongkong.WinningShape

/** Adapts the engine's physical tiles and draw history to HKMA scoring. */
object HongKongHandAnalyzer {
    internal fun hand(concealed: List<Int>, melds: List<Meld>): Hand {
        val owned = concealed + melds.flatMap(Meld::tiles)
        require(owned.all { it in 0..<136 } && owned.distinct().size == owned.size)
        return Hand(concealed.map(Tile::kind), melds.map { meld ->
            val type = when (meld.type()) {
                Meld.Type.SEQUENCE -> GroupType.SEQUENCE
                Meld.Type.TRIPLET -> GroupType.TRIPLET
                Meld.Type.OPEN_QUAD, Meld.Type.ADDED_QUAD -> GroupType.OPEN_KONG
                Meld.Type.CONCEALED_QUAD -> GroupType.CONCEALED_KONG
            }
            val kinds = meld.tiles().map(Tile::kind).sorted()
            Group(type, kinds.first()).also { require(it.tiles == kinds) }
        })
    }

    /** Structural waits as engine kinds; excludes fifth copies already owned in hand or melds. */
    @JvmStatic
    fun waits(concealed: List<Int>, melds: List<Meld>): Set<Int> =
        java.util.Collections.unmodifiableSet(HongKongMahjong.waitingTiles(hand(concealed, melds)).toSortedSet())

    /** Structural shanten and improving kinds (excluding 5th copies owned in hand/melds). */
    @JvmSynthetic
    internal fun progress(concealed: List<Int>, melds: List<Meld>): Pair<Int, Set<Int>> {
        val analysis = HongKongMahjong.analyze(hand(concealed, melds))
        return analysis.shanten to analysis.effectiveTiles.mapTo(sortedSetOf()) { it.kind }
    }

    @JvmStatic
    fun score(concealed: List<Int>, melds: List<Meld>, winningTile: Int, context: HongKongWinContext,
              flowers: List<FlowerTile>): HongKongHandScore? {
        require(winningTile in concealed)
        if (context.method().robbingKong() && concealed.count { Tile.kind(it) == Tile.kind(winningTile) } != 1) return null
        return HongKongScoring.score(hand(concealed, melds), Tile.kind(winningTile), context.scoring(),
            flowers.scoring())?.toEngine()
    }

    @JvmStatic
    fun scoreFlowerWin(flowers: List<FlowerTile>, context: HongKongWinContext): HongKongHandScore? =
        HongKongScoring.scoreFlowerWin(flowers.scoring(), context.scoring())?.toEngine()

    private fun HongKongWinContext.scoring() = WinContext(WinMethod.valueOf(method().name), seatWind(), prevailingWind(),
        flowers(), lastDraw(), KongReplacement(consecutiveKongs()), OpeningWin.valueOf(opening().name), eastDeclaredConcealedKong())

    // The engine and library enumerate the two final plants in different orders.
    private fun List<FlowerTile>.scoring() = mapTo(linkedSetOf()) { Flower.valueOf(it.name) }

    private fun HongKongScore.toEngine(): HongKongHandScore {
        val reading = when (val chosen = shape) {
            is WinningShape.Regular -> HongKongHandScore.Shape(HongKongHandScore.Form.REGULAR, chosen.pair,
                chosen.groups.map { HongKongHandScore.Group(HongKongHandScore.GroupType.valueOf(it.type.name), it.kind) })
            is WinningShape.ThirteenOrphans -> HongKongHandScore.Shape(HongKongHandScore.Form.THIRTEEN_ORPHANS,
                chosen.pair, emptyList())
            null -> null
        }
        return HongKongHandScore(faan, rawFaan, awards.map { HongKongHandScore.Award(it.id, it.faan) }, reading, winningGroupIndex)
    }
}
