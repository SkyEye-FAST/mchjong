package top.skyeyefast.mchjong.engine

import java.util.HashSet

/** Public table information, the recipient's own hand, and opponents' public glass tiles. */
object VisibleTiles {
    @JvmStatic fun counts(view: RiichiView): IntArray = counts(tiles(view))
    @JvmStatic fun counts(view: McrView): IntArray = counts(tiles(view))
    @JvmStatic fun counts(view: SichuanView): IntArray = counts(tiles(view))
    @JvmStatic fun counts(view: TaiwanView): IntArray = counts(tiles(view))
    @JvmStatic fun counts(view: HongKongView): IntArray = counts(tiles(view))
    @JvmStatic fun counts(view: ZungJungView): IntArray = counts(tiles(view))

    internal fun tiles(view: RiichiView): Set<Int> = collect(
        view.viewerSeat(),
        view.seats(),
        { it.hand() },
        { it.melds() },
        { it.river().map { discard -> discard.tile() } },
    ) {
        for (seat in view.seats()) {
            for (tile in seat.hand()) if (view.rules().glassTile(tile)) add(tile)
            addAll(seat.norths())
        }
        addAll(view.wall())
        view.focus()?.let { add(it.tile()) }
    }

    internal fun tiles(view: McrView): Set<Int> = collect(
        view.viewerSeat(),
        view.seats(),
        { it.hand() },
        { it.melds() },
        { it.river().map { discard -> discard.tile() } },
    ) {
        view.focus()?.let { add(it.tile()) }
    }

    internal fun tiles(view: SichuanView): Set<Int> = collect(
        view.viewerSeat(),
        view.seats(),
        { it.hand() },
        { it.melds() },
        { it.river().map { discard -> discard.tile() } },
    ) {
        if (view.focus() >= 0) add(view.focus())
        view.winners().forEach { add(it.tile()) }
    }

    internal fun tiles(view: TaiwanView): Set<Int> = collect(
        view.recipient(),
        view.seats(),
        { it.concealed() },
        { it.melds() },
        { it.river() },
    ) {
        view.focus()?.let { add(it.tile()) }
    }

    internal fun tiles(view: HongKongView): Set<Int> = collect(
        view.viewerSeat(),
        view.seats(),
        { it.hand() },
        { it.melds() },
        { it.river().map { discard -> discard.tile() } },
    ) {
        view.focus()?.let { add(it.tile()) }
    }

    internal fun tiles(view: ZungJungView): Set<Int> = collect(
        view.viewerSeat(),
        view.seats(),
        { it.hand() },
        { it.melds() },
        { it.river().map { discard -> discard.tile() } },
    ) {
        view.focus()?.let { add(it.tile()) }
    }

    private fun counts(tiles: Set<Int>): IntArray {
        val counts = IntArray(34)
        for (tile in tiles) counts[Tile.kind(tile)]++
        return counts
    }

    private inline fun <S> collect(
        viewerSeat: Int,
        seats: List<S>,
        hand: (S) -> List<Int>,
        melds: (S) -> List<Meld>,
        river: (S) -> List<Int>,
        extra: MutableSet<Int>.() -> Unit,
    ): Set<Int> {
        val visible = HashSet<Int>()
        if (viewerSeat in seats.indices) visible += hand(seats[viewerSeat])
        for (seat in seats) {
            visible += river(seat)
            melds(seat).forEach { meld ->
                val tiles = meld.tiles()
                visible += tiles
                if (meld.quad() && tiles.any { it < 0 }) {
                    val shown = tiles.firstOrNull { it >= 0 && !Tile.isFlower(it) }
                    if (shown != null) {
                        val kind = Tile.kind(shown)
                        for (copy in 0..<4) {
                            val id = kind * 4 + copy
                            if (tiles.none { it >= 0 && !Tile.isFlower(it) && Tile.physicalId(it) == id }) visible += id
                        }
                    }
                }
            }
        }
        visible.extra()
        visible.removeIf { it < 0 || Tile.isFlower(it) }
        return visible
    }
}
