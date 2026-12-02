package top.skyeyefast.mchjong.engine

import top.skyeyefast.mchjong.engine.ZungJungAction.Type.*
import top.skyeyefast.zungjung.HandAnalysis

/** One deterministic policy using the player's hand and public tile information. */
object ZungJungBot {
    private val progressOrder = compareBy<HandAnalysis> { it.shanten }
        .thenByDescending { it.remaining }
        .thenByDescending { it.effectiveTiles.size }

    @JvmStatic
    fun choose(view: ZungJungView): Int {
        val actions = view.actions()
        val seat = view.viewerSeat()
        if (seat < 0 || actions.isEmpty()) return -1
        val win = actions.indexOfFirst { it.type() == WIN }
        if (win >= 0) return win
        if (actions.size == 1) return 0

        val player = view.seats()[seat]
        val known = buildSet {
            addAll(player.hand())
            for (other in view.seats()) {
                addAll(other.river().map { it.tile() })
                addAll(other.melds().flatMap { it.tiles() })
            }
            view.focus()?.let { add(it.tile()) }
        }
        fun discards(hand: List<Int>, melds: List<Meld>) =
            ZungJungHandAnalyzer.discards(hand, melds, known).associate { it.kind to it.analysis }

        var selected = actions.indexOfFirst { it.type() == PASS }
        var best: HandAnalysis
        if (selected >= 0) {
            best = ZungJungHandAnalyzer.analyze(player.hand(), player.melds(), known)
        } else {
            val options = discards(player.hand(), player.melds())
            selected = actions.indices.filter { actions[it].type() == DISCARD }.minWithOrNull { left, right ->
                progressOrder.compare(options.getValue(Tile.kind(actions[left].tiles().single())),
                    options.getValue(Tile.kind(actions[right].tiles().single())))
            } ?: return -1
            best = options.getValue(Tile.kind(actions[selected].tiles().single()))
        }

        for ((index, action) in actions.withIndex()) {
            if (action.type() !in listOf(CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG)) continue
            val hand = player.hand() - action.tiles().toSet()
            val melds = player.melds().toMutableList()
            when (action.type()) {
                CONCEALED_KONG -> melds += Meld(Meld.Type.CONCEALED_QUAD, action.tiles(), seat, Tile.ABSENT)
                ADDED_KONG -> {
                    val kind = Tile.kind(action.tiles().single())
                    val pung = melds.indexOfFirst { it.type() == Meld.Type.TRIPLET && it.kind() == kind }
                    val old = melds[pung]
                    melds[pung] = Meld(Meld.Type.ADDED_QUAD, old.tiles() + action.tiles(), old.fromSeat(), old.calledTile())
                }
                else -> {
                    val focus = checkNotNull(view.focus())
                    val type = when (action.type()) { CHOW -> Meld.Type.SEQUENCE; PUNG -> Meld.Type.TRIPLET; else -> Meld.Type.OPEN_QUAD }
                    melds += Meld(type, action.tiles() + focus.tile(), focus.seat(), focus.tile())
                }
            }
            val candidate = if (action.type() == CHOW || action.type() == PUNG)
                discards(hand, melds).values.minWith(progressOrder)
            else ZungJungHandAnalyzer.analyze(hand, melds, known)
            val comparison = progressOrder.compare(candidate, best)
            // A tied concealed kong preserves the concealed hand and earns a supplement.
            if (comparison < 0 || comparison == 0 && action.type() == CONCEALED_KONG) {
                best = candidate
                selected = index
            }
        }
        return selected
    }
}
