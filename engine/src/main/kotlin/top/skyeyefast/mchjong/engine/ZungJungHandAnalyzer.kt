package top.skyeyefast.mchjong.engine

import top.skyeyefast.zungjung.Group
import top.skyeyefast.zungjung.GroupType
import top.skyeyefast.zungjung.Hand
import top.skyeyefast.zungjung.OpeningWin
import top.skyeyefast.zungjung.WinContext
import top.skyeyefast.zungjung.WinMethod
import top.skyeyefast.zungjung.WinningShape
import top.skyeyefast.zungjung.ZungJungMahjong
import top.skyeyefast.zungjung.ZungJungScoring

/** Maps engine physical tiles to the scoring library's kinds and back to engine records. */
object ZungJungHandAnalyzer {
    private fun hand(concealed: List<Int>, melds: List<Meld>): Hand {
        val owned = concealed + melds.flatMap { it.tiles() }
        require(owned.all { it in 0 until ZungJungWallLayout.SLOTS } && owned.toSet().size == owned.size) {
            "Expected distinct Zung Jung physical tiles"
        }
        return Hand(concealed.map(Tile::kind), melds.map { meld ->
            val type = when (meld.type()) {
                Meld.Type.SEQUENCE -> GroupType.SEQUENCE
                Meld.Type.TRIPLET -> GroupType.TRIPLET
                Meld.Type.OPEN_QUAD, Meld.Type.ADDED_QUAD -> GroupType.OPEN_KONG
                Meld.Type.CONCEALED_QUAD -> GroupType.CONCEALED_KONG
            }
            val kinds = meld.tiles().map(Tile::kind).sorted()
            require(kinds.isNotEmpty()) { "Empty Zung Jung meld" }
            Group(type, kinds.first()).also { require(it.tiles == kinds) { "Invalid Zung Jung meld" } }
        })
    }

    @JvmStatic
    fun complete(concealed: List<Int>, melds: List<Meld>): Boolean =
        ZungJungMahjong.winningShapes(hand(concealed, melds)).isNotEmpty()

    /** The concealed tiles already own the winning physical tile. */
    @JvmStatic
    fun score(concealed: List<Int>, melds: List<Meld>, winningTile: Int, context: ZungJungWinContext): ZungJungHandScore? {
        require(winningTile in concealed)
        val win = WinContext(WinMethod.valueOf(context.method().name), context.seatWind(), context.finalDraw(),
            context.finalDiscard(), context.kongReplacement(), OpeningWin.valueOf(context.opening().name),
            context.eastDeclaredConcealedKong())
        val score = ZungJungScoring.score(hand(concealed, melds), Tile.kind(winningTile), win) ?: return null
        val shape = when (val chosen = score.shape) {
            is WinningShape.Regular -> ZungJungHandScore.Shape(ZungJungHandScore.Form.REGULAR, listOf(chosen.pair),
                chosen.groups.map { ZungJungHandScore.Group(ZungJungHandScore.GroupType.valueOf(it.type.name), it.kind) })
            is WinningShape.SevenPairs -> ZungJungHandScore.Shape(ZungJungHandScore.Form.SEVEN_PAIRS, chosen.pairs, emptyList())
            is WinningShape.ThirteenTerminals -> ZungJungHandScore.Shape(ZungJungHandScore.Form.THIRTEEN_TERMINALS,
                listOf(chosen.pair), emptyList())
        }
        return ZungJungHandScore(score.points, score.rawPoints,
            score.awards.map { ZungJungHandScore.Award(it.id, it.value) }, shape, score.winningGroupIndex)
    }

    internal fun analyze(concealed: List<Int>, melds: List<Meld>, known: Set<Int>) =
        ZungJungMahjong.analyze(hand(concealed, melds), visible(concealed, melds, known))

    internal fun discards(concealed: List<Int>, melds: List<Meld>, known: Set<Int>) =
        ZungJungMahjong.discards(hand(concealed, melds), visible(concealed, melds, known))

    @JvmStatic
    fun ready(concealed: List<Int>, melds: List<Meld>): Boolean = progress(concealed, melds).first == 0

    /** Structural shanten and improving kinds (excluding 5th copies owned in hand/melds). */
    @JvmSynthetic
    internal fun progress(concealed: List<Int>, melds: List<Meld>): Pair<Int, Set<Int>> {
        val analysis = ZungJungMahjong.analyze(hand(concealed, melds))
        return analysis.shanten to analysis.effectiveTiles.mapTo(sortedSetOf()) { it.kind }
    }

    private fun visible(concealed: List<Int>, melds: List<Meld>, known: Set<Int>): List<Int> =
        (known - concealed.toSet() - melds.flatMap { it.tiles() }.toSet()).map(Tile::kind)
}
