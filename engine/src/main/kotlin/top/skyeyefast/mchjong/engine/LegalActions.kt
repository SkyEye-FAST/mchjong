package top.skyeyefast.mchjong.engine

import top.skyeyefast.mchjong.engine.RiichiAction.Type.*

/** Computes all choices, including alternate red-five and Washizu mahjong glass-copy consumption, before issuing a decision. */
internal object LegalActions {
    @JvmStatic
    fun onTurn(game: RiichiGame, seat: Int): List<RiichiAction> {
        val player = game.players[seat]
        val actions = ArrayList<RiichiAction>()
        if (player.drawn >= 0 && score(game, seat, player.drawn, true) != null) {
            actions += RiichiAction(TSUMO, player.drawn)
        }
        val ordered = ArrayList(player.hand)
        ordered.sortWith(Tile.ORDER)
        for (tile in ordered) {
            if (player.riichi && tile != player.drawn) continue
            if (Tile.kind(tile) !in player.forbiddenDiscards) actions += RiichiAction(DISCARD, tile)
        }
        if (!player.canDeclare) return actions.toList()
        if (!player.riichi && player.closed() && game.wall.remaining() >= game.rules.minRiichiWall() &&
            (!game.rules.needsRiichiDeposit() || player.points >= 1000)
        ) {
            val tenpai = RiichiHandAnalyzer.tenpaiDiscards(player.hand, player.melds)
            for (tile in ordered) if (Tile.kind(tile) in tenpai) actions += RiichiAction(RIICHI, tile)
        }
        if (game.rules.abortiveDraws() && player.firstTurn && game.uninterrupted &&
            player.hand.asSequence().map(Tile::kind).filter(Tile::terminalOrHonor).distinct().count() >= 9
        ) actions += RiichiAction(ABORT_NINE)

        if (!game.wall.canReplace()) return actions.toList()
        if (game.rules.sanma()) {
            // North copies are equivalent; issue one declaration, then offer the next after replacement.
            ordered.firstOrNull { Tile.kind(it) == Tile.NORTH && (!player.riichi || it == player.drawn) }
                ?.let { actions += RiichiAction(NUKI, it) }
        }
        if (game.kanCount() >= 4) return actions.toList()
        for (kind in 0..<34) {
            val matching = matching(player.hand, kind)
            if (matching.size == 4 && (!player.riichi || legalRiichiKan(game, seat, kind, matching))) {
                actions += RiichiAction(CLOSED_KAN, matching)
            }
        }
        if (!player.riichi) for (meld in player.melds) if (meld.type() == Meld.Type.TRIPLET) {
            for (tile in matching(player.hand, meld.kind())) actions += RiichiAction(ADDED_KAN, tile)
        }
        return actions.toList()
    }

    private fun legalRiichiKan(game: RiichiGame, seat: Int, kind: Int, quad: List<Int>): Boolean {
        val player = game.players[seat]
        if (player.drawn < 0 || Tile.kind(player.drawn) != kind) return false
        val before = ArrayList(player.hand)
        before.remove(player.drawn)
        val after = ArrayList(player.hand)
        after.removeAll(quad.toSet())
        val melds = ArrayList(player.melds)
        melds += Meld(Meld.Type.CONCEALED_QUAD, quad, seat, Tile.ABSENT)
        val waits = RiichiHandAnalyzer.waits(before, player.melds)
        if (waits != RiichiHandAnalyzer.waits(after, melds)) return false
        if (game.rules.riichiKanKeepsMelds() && !RiichiHandAnalyzer.riichiKanKeepsMelds(before, player.melds, kind)) return false
        if (game.rules.riichiKanKeepsYaku()) for (wait in waits) for (tsumo in booleanArrayOf(false, true)) {
            val previous = RiichiHandAnalyzer.score(
                before, player.melds, wait * 4, tsumo, game.wind(seat), game.round / game.rules.players(),
                0, listOf("Richi"), game.rules
            )
            val next = RiichiHandAnalyzer.score(
                after, melds, wait * 4, tsumo, game.wind(seat), game.round / game.rules.players(),
                0, listOf("Richi"), game.rules
            )
            if (previous != null && (next == null || previous.yaku().any { !next.hasYaku(it.name()) })) return false
        }
        return true
    }

    @JvmStatic
    fun onReaction(game: RiichiGame, seat: Int): List<RiichiAction> {
        val player = game.players[seat]
        val actions = ArrayList<RiichiAction>()
        val kind = Tile.kind(game.lastTile)
        val waits = RiichiHandAnalyzer.waits(player.hand, player.melds)
        if (kind in waits && !player.temporaryFuriten && !player.riichiFuriten &&
            player.river.none { Tile.kind(it.tile()) in waits }
        ) {
            val score = score(game, seat, game.lastTile, false)
            val kokushi = score?.yaku()?.any { it.name().startsWith("Kokushi") } == true
            val pending = game.pending
            val permitted = pending == null || when (pending.type()) {
                ADDED_KAN -> true
                CLOSED_KAN -> game.rules.robConcealedKan() && kokushi
                NUKI -> game.rules.robNorthWithoutKokushi() || kokushi
                else -> false
            }
            if (score != null && permitted) actions += RiichiAction(RON, game.lastTile)
        }
        if (game.pending == null && !player.riichi && game.wall.remaining() > 0 && !game.fourKanAbort) {
            val matching = matching(player.hand, kind)
            for (a in matching.indices) for (b in a + 1..<matching.size) {
                val used = listOf(matching[a], matching[b])
                if (canDiscardAfter(player, used, setOf(kind))) actions += RiichiAction(PON, used)
            }
            if (matching.size == 3 && game.wall.canReplace() && game.kanCount() < 4) {
                actions += RiichiAction(OPEN_KAN, matching)
            }
            if (!game.rules.sanma() && seat == game.next(game.lastFrom) && kind < 27) {
                for (low in maxOf(kind / 9 * 9, kind - 2)..minOf(kind, kind / 9 * 9 + 6)) {
                    val others = ArrayList<Int>(2)
                    for (tileKind in low..low + 2) if (tileKind != kind) others += tileKind
                    for (first in matching(player.hand, others[0])) for (second in matching(player.hand, others[1])) {
                        val used = listOf(first, second)
                        val action = RiichiAction(CHI, used)
                        if (canDiscardAfter(player, used, forbiddenAfterCall(action, game.lastTile))) actions += action
                    }
                }
            }
        }
        if (actions.isNotEmpty()) actions += RiichiAction(PASS)
        // Physical copies with the same face, red status and Washizu mahjong material make the same call.
        return actions.distinctBy { action ->
            action.type() to action.tiles().map { Triple(Tile.kind(it), Tile.red(it), game.rules.glassTile(it)) }
        }
    }

    private fun canDiscardAfter(player: RiichiPlayerState, used: List<Int>, forbidden: Set<Int>): Boolean =
        player.hand.any { it !in used && Tile.kind(it) !in forbidden }

    /** Shared by legal generation, call execution and bot simulation. */
    @JvmStatic
    fun forbiddenAfterCall(action: RiichiAction, claimed: Int): Set<Int> {
        val called = Tile.kind(claimed)
        val forbidden = HashSet<Int>()
        forbidden += called
        if (action.type() == CHI) {
            val low = minOf(called, action.tiles().minOf(Tile::kind))
            if (called == low && low % 9 < 6) forbidden += low + 3
            if (called == low + 2 && low % 9 > 0) forbidden += low - 1
        }
        return forbidden
    }

    private fun matching(hand: List<Int>, kind: Int): List<Int> = hand.filter { Tile.kind(it) == kind }.sorted()

    fun circumstances(game: RiichiGame, seat: Int, tsumo: Boolean): List<String> {
        val player = game.players[seat]
        val extra = ArrayList<String>()
        if (player.riichi) {
            extra += if (player.doubleRiichi) "WRichi" else "Richi"
            if (game.rules.ippatsu() && player.ippatsu) extra += "Ippatsu"
        }
        if (tsumo) {
            if (player.rinshan) extra += "Rinshan"
            else if (player.lastDraw) extra += "Haitei"
            if (player.firstTurn && game.uninterrupted) extra += if (seat == game.dealer) "Tenhou" else "Chihou"
        } else if (game.pending?.type() == ADDED_KAN) extra += "Chankan"
        else if (game.pending == null && game.wall.remaining() == 0) extra += "Houtei"
        if (!tsumo && seat != game.dealer && player.firstTurn && game.uninterrupted) {
            extra += "Renhou"
        }
        if (!tsumo && game.pending == null) {
            val discarder = game.players[game.turn]
            if (discarder.pendingRiichi) extra += "RiichiDiscard"
            if (discarder.afterKan) extra += "AfterKongDiscard"
        }
        return extra
    }

    @JvmStatic
    @JvmOverloads
    fun score(game: RiichiGame, seat: Int, tile: Int, tsumo: Boolean,
              extra: List<String> = circumstances(game, seat, tsumo)): HandScore? {
        val player = game.players[seat]
        val dora = HandBonuses.count(
            player.hand, player.melds, player.norths, tile,
            HandBonuses.indicators(game.wall.indicators(game.rules.uraDora() && player.riichi), game.rules.sanma())
        )
        return RiichiHandAnalyzer.score(
            player.hand, player.melds, tile, tsumo, game.wind(seat), game.round / game.rules.players(),
            dora, extra, game.rules
        )
    }

    @JvmStatic
    fun formalTenpai(game: RiichiGame, seat: Int): Boolean {
        val player = game.players[seat]
        return formalTenpai(player.hand, player.melds, game.rules)
    }

    @JvmStatic
    fun formalTenpai(hand: List<Int>, melds: List<Meld>, rules: RiichiRules): Boolean =
        RiichiHandAnalyzer.waits(hand, if (rules.formalTenpaiIgnoresMelds()) emptyList() else melds).isNotEmpty()
}
