package top.skyeyefast.mchjong.engine

/** Cached structural waits; availability is the number of unseen copies, not a peek at the wall. */
class TenpaiHints {
    @JvmRecord
    data class Wait(val kind: Int, val remaining: Int)

    private var variant: MahjongVariant? = null
    private var hand: List<Int> = emptyList()
    private var melds: List<Meld> = emptyList()
    private var voidSuit: Int = -1
    private var kinds: Set<Int> = emptySet()
    private var snapshot: Any? = null
    private var result: List<Wait> = emptyList()

    fun waits(view: RiichiView): List<Wait> = cached(view) { calculate(view) }
    fun waits(view: McrView): List<Wait> = cached(view) { calculate(view) }
    fun waits(view: SichuanView): List<Wait> = cached(view) { calculate(view) }
    fun waits(view: TaiwanView): List<Wait> = cached(view) { calculate(view) }
    fun waits(view: HongKongView): List<Wait> = cached(view) { calculate(view) }
    fun waits(view: ZungJungView): List<Wait> = cached(view) { calculate(view) }

    private inline fun cached(view: Any, compute: () -> List<Wait>): List<Wait> {
        if (snapshot !== view) {
            result = compute()
            snapshot = view
        }
        return result
    }

    private fun calculate(view: RiichiView): List<Wait> {
        val seat = view.viewerSeat()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = view.exitVote() == null &&
            (view.phase() == RiichiView.Phase.TURN || view.phase() == RiichiView.Phase.REACTION || view.phase() == RiichiView.Phase.DRAW)
        return waitsFor(
            variant = MahjongVariant.RIICHI,
            active = active,
            concealed = self.hand(),
            melds = self.melds(),
            handSize = 13,
            known = { VisibleTiles.counts(view) },
            filterKind = { !view.rules().sanma() || it == 0 || it >= 8 },
            computeWaits = { RiichiHandAnalyzer.waits(self.hand(), self.melds()) },
        )
    }

    private fun calculate(view: McrView): List<Wait> {
        val seat = view.viewerSeat()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = view.phase() == McrGame.Phase.TURN ||
            view.phase() == McrGame.Phase.REACTION ||
            view.phase() == McrGame.Phase.DRAW
        return waitsFor(
            variant = MahjongVariant.MCR,
            active = active,
            concealed = self.hand(),
            melds = self.melds(),
            handSize = 13,
            known = { VisibleTiles.counts(view) },
            computeWaits = { McrHandAnalyzer.waits(self.hand(), self.melds(), seat) },
        )
    }

    private fun calculate(view: SichuanView): List<Wait> {
        val seat = view.viewerSeat()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = !self.won() && self.voidSuit() >= 0 &&
            (view.phase() == SichuanGame.Phase.TURN || view.phase() == SichuanGame.Phase.REACTION)
        return waitsFor(
            variant = MahjongVariant.SICHUAN,
            active = active,
            concealed = self.hand(),
            melds = self.melds(),
            handSize = 13,
            voidSuit = self.voidSuit(),
            known = { VisibleTiles.counts(view) },
            computeWaits = { SichuanHandAnalyzer.waits(self.hand(), self.melds(), self.voidSuit(), view.rules()).toSet() },
        )
    }

    private fun calculate(view: TaiwanView): List<Wait> {
        val seat = view.recipient()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = view.phase() == TaiwanGame.Phase.TURN ||
            view.phase() == TaiwanGame.Phase.REACTION ||
            view.phase() == TaiwanGame.Phase.DRAW
        return waitsFor(
            variant = MahjongVariant.TAIWAN,
            active = active,
            concealed = self.concealed(),
            melds = self.melds(),
            handSize = 16,
            known = { VisibleTiles.counts(view) },
            computeWaits = { TaiwanHandAnalyzer.waits(self.concealed(), self.melds(), seat) },
        )
    }

    private fun calculate(view: HongKongView): List<Wait> {
        val seat = view.viewerSeat()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = view.phase() == HongKongGame.Phase.TURN ||
            view.phase() == HongKongGame.Phase.REACTION ||
            view.phase() == HongKongGame.Phase.DRAW
        return waitsFor(
            variant = HongKongDefinition.HONG_KONG,
            active = active,
            concealed = self.hand(),
            melds = self.melds(),
            handSize = 13,
            known = { VisibleTiles.counts(view) },
            computeWaits = { HongKongHandAnalyzer.waits(self.hand(), self.melds()) },
        )
    }

    private fun calculate(view: ZungJungView): List<Wait> {
        val seat = view.viewerSeat()
        if (seat !in view.seats().indices) return emptyList()
        val self = view.seats()[seat]
        val active = view.phase() == ZungJungGame.Phase.TURN ||
            view.phase() == ZungJungGame.Phase.REACTION ||
            view.phase() == ZungJungGame.Phase.DRAW
        return waitsFor(
            variant = ZungJungDefinition.ZUNG_JUNG,
            active = active,
            concealed = self.hand(),
            melds = self.melds(),
            handSize = 13,
            known = { VisibleTiles.counts(view) },
            computeWaits = { zungJungWaits(self.hand(), self.melds()) },
        )
    }

    private fun waitsFor(
        variant: MahjongVariant,
        active: Boolean,
        concealed: List<Int>,
        melds: List<Meld>,
        handSize: Int,
        voidSuit: Int = -1,
        known: () -> IntArray,
        filterKind: (Int) -> Boolean = { true },
        computeWaits: () -> Set<Int>,
    ): List<Wait> {
        if (!active || concealed.size + melds.size * 3 != handSize ||
            concealed.any { it < 0 || Tile.isFlower(it) } ||
            melds.any { meld -> meld.tiles().any { it < 0 || Tile.isFlower(it) } }
        ) return emptyList()
        if (this.variant !== variant || this.hand != concealed || this.melds != melds || this.voidSuit != voidSuit) {
            this.variant = variant
            this.hand = concealed
            this.melds = melds
            this.voidSuit = voidSuit
            this.kinds = computeWaits()
        }
        val counts = known()
        return java.util.List.copyOf(
            kinds.asSequence()
                .filter(filterKind)
                .sorted()
                .map { Wait(it, maxOf(0, 4 - counts[it])) }
                .toList(),
        )
    }

    private fun zungJungWaits(concealed: List<Int>, melds: List<Meld>): Set<Int> {
        val owned = (concealed + melds.flatMap { it.tiles() }).toSet()
        return (0..<34).filterTo(sortedSetOf()) { kind ->
            val tile = (kind * 4..<kind * 4 + 4).firstOrNull { it !in owned } ?: return@filterTo false
            ZungJungHandAnalyzer.complete(concealed + tile, melds)
        }
    }
}
