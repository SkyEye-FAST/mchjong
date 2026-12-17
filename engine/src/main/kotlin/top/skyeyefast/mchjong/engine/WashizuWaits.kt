package top.skyeyefast.mchjong.engine

/**
 * Washizu mahjong per-seat tenpai and conditional ron-wait probability estimates
 * derived from visible glass tiles and the unseen opaque tile pool.
 */
internal object WashizuWaits {
    const val SAMPLE_CAP = 4096

    class SeatEstimate(
        val tenpaiProbability: Double,
        val waitProbability: DoubleArray,
        val hasTenpaiSample: Boolean,
        val chankanWaits: Long = 0L,
    )

    fun estimate(view: RiichiView, isRiichi: BooleanArray, needed: BooleanArray, opaque: IntArray): Array<SeatEstimate?> {
        val players = view.rules().players()
        val result = arrayOfNulls<SeatEstimate>(players)
        val pool = opaque.indices.filter { opaque[it] > 0 }.toIntArray()
        val baseSeed = viewSeed(view)
        for (seat in 0..<players) {
            if (!needed[seat]) continue
            result[seat] = estimateSeat(view, seat, isRiichi[seat], pool, baseSeed)
        }
        return result
    }

    private fun estimateSeat(
        view: RiichiView,
        seat: Int,
        riichi: Boolean,
        pool: IntArray,
        baseSeed: Long,
    ): SeatEstimate {
        val opponent = view.seats()[seat]
        val handSize = opponent.hand().size
        if (handSize % 3 != 1) {
            return SeatEstimate(if (riichi) 1.0 else 0.0, DoubleArray(34), false)
        }
        val counts = IntArray(34)
        var glassCount = 0
        for (tile in opponent.hand()) {
            if (view.rules().glassTile(tile)) {
                counts[Tile.kind(tile)]++
                glassCount++
            }
        }
        val hiddenCount = handSize - glassCount
        if (hiddenCount < 0 || hiddenCount > pool.size) {
            return SeatEstimate(if (riichi) 1.0 else 0.0, DoubleArray(34), false)
        }
        val fixed = IntArray(34)
        for (meld in opponent.melds()) {
            val tiles = meld.tiles()
            if (meld.quad() && tiles.any { it < 0 }) {
                val shown = tiles.firstOrNull { it >= 0 && !Tile.isFlower(it) }
                if (shown != null) fixed[Tile.kind(shown)] += 4
            } else {
                for (tile in tiles) if (tile >= 0 && !Tile.isFlower(tile)) fixed[Tile.kind(tile)]++
            }
        }
        var riverMask = 0L
        for (discard in opponent.river()) riverMask = riverMask or (1L shl Tile.kind(discard.tile()))
        val safeMask = if (riichi) view.riichiSafeTiles().getOrDefault(seat, 0L) else 0L
        val ronBlocked = riverMask or safeMask

        val waitCounts = IntArray(34)
        var tenpaiCount = 0
        var totalSamples = 0

        fun evaluateCurrent() {
            totalSamples++
            val waits = RiichiHandAnalyzer.waitsMask(counts, handSize, fixed)
            if (waits != 0L) {
                tenpaiCount++
                if ((waits and ronBlocked) == 0L) {
                    var bits = waits
                    while (bits != 0L) {
                        val kind = java.lang.Long.numberOfTrailingZeros(bits)
                        waitCounts[kind]++
                        bits = bits and (bits - 1)
                    }
                }
            }
        }

        if (hiddenCount == 0) {
            evaluateCurrent()
        } else {
            val totalCombos = combinationsCapped(pool.size, hiddenCount, SAMPLE_CAP)
            if (totalCombos <= SAMPLE_CAP) {
                val chosen = IntArray(hiddenCount) { it }
                while (true) {
                    for (i in 0..<hiddenCount) counts[pool[chosen[i]]]++
                    evaluateCurrent()
                    for (i in 0..<hiddenCount) counts[pool[chosen[i]]]--
                    var pos = hiddenCount - 1
                    while (pos >= 0 && chosen[pos] == pool.size - hiddenCount + pos) pos--
                    if (pos < 0) break
                    chosen[pos]++
                    for (i in pos + 1..<hiddenCount) chosen[i] = chosen[i - 1] + 1
                }
            } else {
                val bag = pool.clone()
                var state = mix64(baseSeed xor (seat.toLong() * -7046029254386353131L))
                repeat(SAMPLE_CAP) {
                    for (i in 0..<hiddenCount) {
                        state += -7046029254386353131L
                        val bound = bag.size - i
                        val pick = i + ((mix64(state) ushr 1) % bound).toInt()
                        val tmp = bag[i]
                        bag[i] = bag[pick]
                        bag[pick] = tmp
                        counts[bag[i]]++
                    }
                    evaluateCurrent()
                    for (i in 0..<hiddenCount) counts[bag[i]]--
                }
            }
        }

        val tenpaiProb = if (riichi) 1.0 else if (totalSamples == 0) 0.0 else tenpaiCount.toDouble() / totalSamples
        val waitProb = DoubleArray(34)
        if (tenpaiCount > 0) {
            val denom = tenpaiCount.toDouble()
            for (kind in 0..<34) {
                if (waitCounts[kind] > 0) waitProb[kind] = waitCounts[kind] / denom
            }
        }
        // A fully visible formal wait can still lack a yaku. Keep structural tenpai
        // for exhaustive draws, but only feed or avoid tiles that can actually ron.
        var chankanWaits = 0L
        if (hiddenCount == 0 && tenpaiCount > 0 && handSize + 3 * opponent.melds().size == 13) {
            val wind = Math.floorMod(seat - view.dealer(), view.rules().players())
            val lastDiscard = view.remaining() == (if (view.phase() == RiichiView.Phase.REACTION) 1 else 0)
            val extra = buildList {
                if (riichi) add(if (opponent.doubleRiichi()) "WRichi" else "Richi")
                if (lastDiscard) add("Houtei")
                if (view.rules().renhouMangan() && opponent.river().isEmpty() &&
                    view.phase() == RiichiView.Phase.TURN && view.seats().all { it.melds().isEmpty() }) add("Renhou")
            }
            fun canRon(kind: Int, circumstances: List<String>) = RiichiHandAnalyzer.score(
                opponent.hand(), opponent.melds(), kind * 4, false, wind,
                view.round() / view.rules().players(), 0, circumstances, view.rules(),
            ) != null
            for (kind in waitProb.indices) {
                if (waitProb[kind] == 0.0 || canRon(kind, extra)) continue
                waitProb[kind] = 0.0
                if (view.actions().any { it.type() == RiichiAction.Type.ADDED_KAN && Tile.kind(it.tiles().first()) == kind } &&
                    canRon(kind, extra + "Chankan")) chankanWaits = chankanWaits or (1L shl kind)
            }
        }
        return SeatEstimate(tenpaiProb, waitProb, tenpaiCount > 0, chankanWaits)
    }

    private fun combinationsCapped(n: Int, k: Int, cap: Int): Int {
        if (k < 0 || k > n) return 0
        val r = minOf(k, n - k)
        var result = 1L
        for (i in 1..r) {
            result = result * (n - r + i) / i
            if (result > cap) return cap + 1
        }
        return result.toInt()
    }

    /** Deterministic seed from viewer-visible table state, ignoring hidden tile positions and action order. */
    private fun viewSeed(view: RiichiView): Long {
        var h = -3750763034362895579L
        fun feed(value: Int) {
            h = (h xor value.toLong()) * 1099511628211L
        }
        feed(view.handNumber())
        feed(view.round())
        feed(view.honba())
        feed(view.dealer())
        feed(view.turn())
        feed(view.remaining())
        feed(view.viewerSeat())
        for (seatIndex in view.seats().indices) {
            val seat = view.seats()[seatIndex]
            feed(seatIndex)
            feed(if (seat.riichi()) 1 else 0)
            feed(seat.hand().size)
            val kindCounts = IntArray(34)
            if (seatIndex == view.viewerSeat()) {
                for (tile in seat.hand()) if (tile >= 0 && !Tile.isFlower(tile)) kindCounts[Tile.kind(tile)]++
            } else {
                for (tile in seat.hand()) if (view.rules().glassTile(tile)) kindCounts[Tile.kind(tile)]++
            }
            for (kind in 0..<34) if (kindCounts[kind] > 0) {
                feed(kind)
                feed(kindCounts[kind])
            }
            feed(seat.melds().size)
            for (meld in seat.melds()) {
                feed(meld.type().ordinal)
                for (tile in meld.tiles()) if (tile >= 0 && !Tile.isFlower(tile)) feed(Tile.kind(tile))
            }
            feed(seat.river().size)
            for (discard in seat.river()) feed(Tile.kind(discard.tile()))
            feed(seat.norths().size)
            for (north in seat.norths()) feed(Tile.kind(north))
        }
        for (tile in view.wall()) if (tile >= 0 && !Tile.isFlower(tile)) feed(Tile.kind(tile))
        view.focus()?.let {
            feed(it.seat())
            feed(Tile.kind(it.tile()))
            feed(if (it.declaration()) 1 else 0)
        }
        return mix64(h)
    }

    private fun mix64(value: Long): Long {
        var z = value
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }
}
