package top.skyeyefast.mchjong.hongkong.engine

import top.skyeyefast.hongkong.HongKongMahjong
import top.skyeyefast.mchjong.engine.Meld
import top.skyeyefast.mchjong.engine.Tile
import top.skyeyefast.mchjong.hongkong.engine.HongKongAction.Type.*
import kotlin.math.abs
import kotlin.math.min

/** Plans scored hands from the same private and public information available to a seated player. */
object HongKongBot {
    private data class Progress(val cost: Int, val outs: Int, val shanten: Int)
    private val progress = compareBy<Progress> { it.cost }.thenByDescending { it.outs }

    @JvmStatic
    fun choose(view: HongKongView): Int {
        val seat = view.viewerSeat()
        val actions = view.actions()
        if (seat < 0 || actions.isEmpty()) return -1
        val win = actions.indexOfFirst { it.type() == WIN || it.type() == FLOWER_WIN }
        if (win >= 0) return win
        if (actions.size == 1) return 0
        val player = view.seats()[seat]
        val known = buildSet {
            addAll(player.hand())
            for (other in view.seats()) {
                addAll(other.river().map { it.tile() })
                addAll(other.melds().flatMap(Meld::tiles))
            }
            view.focus()?.let { add(it.tile()) }
        }
        val publicCounts = known.groupingBy(Tile::kind).eachCount()
        val dangerousSeats = view.seats().withIndex().filter { (index, other) ->
            index != seat && (other.melds().size >= 3 || view.remaining() <= 24)
        }
        val context = HongKongWinContext(HongKongWinContext.Method.SELF_DRAW, player.wind(), view.prevailingWind(),
            view.rules().flowers(), false, 0, HongKongWinContext.Opening.NONE, false)
        val claimedContext = HongKongWinContext(HongKongWinContext.Method.DISCARD, player.wind(), view.prevailingWind(),
            view.rules().flowers(), false, 0, HongKongWinContext.Opening.NONE, false)

        fun evaluate(concealed: List<Int>, melds: List<Meld>): Progress {
            val hand = HongKongHandAnalyzer.hand(concealed, melds)
            val visible = (known - concealed.toSet() - melds.flatMap(Meld::tiles).toSet()).map(Tile::kind)
            val shape = HongKongMahjong.analyze(hand, visible)
            if (shape.shanten == 0) {
                var outs = 0
                for (draw in shape.effectiveTiles) {
                    val tile = (0..3).map { Tile.id(draw.kind, it, false) }.first { it !in known }
                    val completed = concealed + tile
                    if (HongKongHandAnalyzer.score(completed, melds, tile, context, player.flowers())?.meetsMinimum() == true)
                        outs += draw.remaining
                    if (HongKongHandAnalyzer.score(completed, melds, tile, claimedContext, player.flowers())?.meetsMinimum() == true)
                        outs += draw.remaining
                }
                if (outs > 0) return Progress(0, outs, 0)
            }
            val route = scoringRoute(hand.concealed, melds, publicCounts, player.wind(), view.prevailingWind(),
                view.rules().flowers(), player.flowers().map { it.name }, shape.shanten)
            val legalShapeDistance = if (shape.shanten == 0) 2 else shape.shanten
            return Progress(6 * legalShapeDistance + route + if (shape.remaining == 0) 12 else 0, shape.remaining, legalShapeDistance)
        }

        fun safety(tile: Int): Int {
            val kind = Tile.kind(tile)
            val seen = publicCounts.getOrDefault(kind, 0)
            return dangerousSeats.sumOf { (_, other) ->
                val river = other.river().map { Tile.kind(it.tile()) }
                when {
                    kind in river -> 0
                    kind >= Tile.EAST -> (4 - seen) * 2
                    else -> {
                        val rank = kind % 9
                        val boundary = if (rank == 0 || rank == 8) 3 else 0
                        val suji = if (river.any { it / 9 == kind / 9 && abs(kind - it) == 3 }) 2 else 0
                        9 - boundary - suji - min(seen, 3)
                    }
                }
            }
        }

        val pass = actions.indexOfFirst { it.type() == PASS }
        var selected = pass
        var best: Progress? = if (pass >= 0) evaluate(player.hand(), player.melds()) else null
        var bestRisk = Int.MAX_VALUE
        val byDiscard = HashMap<Int, Progress>()
        for ((index, action) in actions.withIndex()) {
            if (action.type() != DISCARD) continue
            val tile = action.tiles().single()
            val candidate = byDiscard.getOrPut(Tile.kind(tile)) { evaluate(player.hand() - tile, player.melds()) }
            val risk = safety(tile)
            val defense = if (view.remaining() <= 24 && candidate.shanten >= 2) risk else risk / 4
            val adjusted = candidate.copy(cost = candidate.cost + defense)
            val comparison = best?.let { progress.compare(adjusted, it) } ?: -1
            if (comparison < 0 || comparison == 0 && risk < bestRisk) {
                selected = index
                best = adjusted
                bestRisk = risk
            }
        }

        for ((index, action) in actions.withIndex()) {
            val remaining = player.hand() - action.tiles().toSet()
            val melds = player.melds().toMutableList()
            when (action.type()) {
                CONCEALED_KONG -> melds += Meld(Meld.Type.CONCEALED_QUAD, action.tiles(), seat, Tile.ABSENT)
                ADDED_KONG -> {
                    val kind = Tile.kind(action.tiles().single())
                    val pung = melds.indexOfFirst { it.type() == Meld.Type.TRIPLET && it.kind() == kind }
                    val old = melds[pung]
                    melds[pung] = Meld(Meld.Type.ADDED_QUAD, old.tiles() + action.tiles(), old.fromSeat(), old.calledTile())
                }
                CHOW, PUNG, OPEN_KONG -> {
                    val focus = checkNotNull(view.focus())
                    val type = when (action.type()) {
                        CHOW -> Meld.Type.SEQUENCE
                        PUNG -> Meld.Type.TRIPLET
                        else -> Meld.Type.OPEN_QUAD
                    }
                    melds += Meld(type, action.tiles() + focus.tile(), focus.seat(), focus.tile())
                }
                else -> continue
            }
            val candidate = if (action.type() == CHOW || action.type() == PUNG) {
                remaining.filter { HongKongClaimRules.legalDiscard(action, it) }.distinctBy(Tile::kind)
                    .map { evaluate(remaining - it, melds) }.minWithOrNull(progress) ?: continue
            } else evaluate(remaining, melds)
            val comparison = best?.let { progress.compare(candidate, it) } ?: -1
            if (comparison < 0 || comparison == 0 && action.type() == CONCEALED_KONG) {
                best = candidate
                selected = index
            }
        }
        return selected
    }

    private fun scoringRoute(kinds: List<Int>, melds: List<Meld>, known: Map<Int, Int>, seatWind: Int,
                             roundWind: Int, flowerRule: Boolean, flowers: List<String>, shanten: Int): Int {
        val counts = kinds.groupingBy { it }.eachCount()
        fun value(kind: Int) = (if (kind >= Tile.WHITE) 1 else 0) +
            (if (kind == seatWind) 1 else 0) + (if (kind == roundWind) 1 else 0)
        val guaranteed = melds.filter { it.type() != Meld.Type.SEQUENCE }.sumOf { value(it.kind()) } +
            counts.filterValues { it >= 3 }.keys.sumOf(::value)
        val developing = counts.filter { (kind, count) -> count == 2 && known.getOrDefault(kind, 0) < 4 }.keys.sumOf(::value)
        val base = if (flowerRule) {
            if (flowers.isEmpty()) 1 else flowers.count { flower ->
                val number = when (flower) {
                    "SPRING", "PLUM" -> 0
                    "SUMMER", "ORCHID" -> 1
                    "AUTUMN", "CHRYSANTHEMUM" -> 2
                    else -> 3
                }
                number + Tile.EAST == seatWind
            }
        } else if (melds.isEmpty()) 1 else 0
        val sequences = melds.all { it.type() == Meld.Type.SEQUENCE }
        val valueRoute = (3 - guaranteed - base - if (sequences) 1 else 0).coerceAtLeast(0) * 5 - min(4, developing * 2)
        val flushRoute = (0..2).filter { suit -> melds.all { it.kind() >= Tile.EAST || it.kind() / 9 == suit } }
            .minOfOrNull { suit -> 2 * kinds.count { it < Tile.EAST && it / 9 != suit } } ?: 20
        val tripletRoute = if (melds.any { it.type() == Meld.Type.SEQUENCE }) 20 else {
            val costs = counts.mapNotNull { (kind, count) ->
                if (count + 4 - known.getOrDefault(kind, 0) >= 3) (3 - count).coerceAtLeast(0) else null
            }.sorted()
            (costs.take(4 - melds.size).sum() + 3 * (4 - melds.size - costs.size).coerceAtLeast(0) - shanten)
                .coerceAtLeast(0) * 3
        }
        return minOf(valueRoute, flushRoute, tripletRoute)
    }
}
