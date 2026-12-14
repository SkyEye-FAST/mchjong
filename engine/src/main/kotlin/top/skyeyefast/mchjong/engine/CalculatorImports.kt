package top.skyeyefast.mchjong.engine

import top.skyeyefast.mchjong.engine.HandCalculator.FixedRules
import top.skyeyefast.mchjong.engine.SichuanSettlement.Fan

/** Imports winning positions available to the result viewer. Meld provenance is rotated to wind order. */
object CalculatorImports {
    @JvmStatic
    fun points(view: RiichiView): List<Long>? =
        windPoints(view.viewerSeat(), view.dealer(), view.rules().players()) { view.seats()[it].points().toLong() }

    @JvmStatic
    fun points(view: McrView): List<Long>? =
        windPoints(view.viewerSeat(), view.dealer(), 4) { view.seats()[it].points().toLong() }

    @JvmStatic
    fun points(view: SichuanView): List<Long>? =
        windPoints(view.viewerSeat(), view.dealer(), 4) { view.scores()[it].toLong() }

    /** Taiwanese match totals live in the session view; a view without a game has no seats to rotate. */
    @JvmStatic
    fun points(view: TaiwanSession.View): List<Long>? {
        val game = view.game() ?: return null
        return windPoints(view.recipient(), game.dealer(), 4) { view.scores()[it] }
    }

    @JvmStatic
    fun points(view: HongKongView): List<Long>? =
        windPoints(view.viewerSeat(), view.dealer(), 4) { view.seats()[it].points().toLong() }

    @JvmStatic
    fun points(view: ZungJungView): List<Long>? =
        windPoints(view.viewerSeat(), view.dealer(), 4) { view.seats()[it].points().toLong() }

    @JvmStatic
    fun points(view: FreePlayView): List<Long>? {
        val profile = VariantDefinitions.freePlayProfile(view.profileId()).orElse(null) ?: return null
        return windPoints(view.viewerSeat(), view.markers().dealer(), view.seatCount()) { seat ->
            val raw = if (view.holdings().isEmpty()) profile.startingBalance().toLong() else view.holdings()[seat]
            profile.medium().displayScore(raw)
        }
    }

    private inline fun windPoints(viewer: Int, dealer: Int, count: Int, points: (Int) -> Long): List<Long>? =
        if (viewer in 0 until count) List(count) { points((dealer + it) % count) } else null

    @JvmStatic
    fun fromLive(view: RiichiView): List<CalculatorInput> {
        val count = view.rules().players()
        val pots = (view.deltas().take(count).sum() / 1000).coerceAtLeast(0)
        val dora = indicators(view.wall(), 5)
        val ura = indicators(view.wall(), 6)
        return java.util.List.copyOf(view.wins().mapIndexedNotNull { index, win ->
            val hand = view.seats()[win.seat()]
            val circumstances = win.circumstances() ?: buildList {
                win.score().yaku().mapTo(this, HandScore.Yaku::name)
                val payer = view.seats().getOrNull(win.from())
                // A called declaration also turns the next ordinary discard sideways.
                if (payer != null && !payer.riichi() && payer.river().lastOrNull()?.let { it.tile() == win.tile() && it.riichi() } == true)
                    add("RiichiDiscard")
            }
            riichiInput(view.rules(), view.dealer(), view.round(), hand, win.seat(), win.from(), win.tile(), circumstances,
                dora, ura, if (index == 0) view.honba() else 0, if (index == 0) pots else 0, win.kanPao())
        })
    }

    @JvmStatic
    fun fromReplay(rules: RiichiRules, hand: ReplayHand): List<CalculatorInput> =
        java.util.List.copyOf(hand.wins.mapNotNull { win ->
            val circumstances = win.circumstances ?: buildList {
                win.score.yaku().mapTo(this, HandScore.Yaku::name)
                val last = hand.events.indexOfLast { it.kind == ReplayHand.Kind.DISCARD }
                val discard = hand.events.getOrNull(last)?.takeIf { it.seat == win.from && it.tile == win.tile }
                if (discard?.riichi == true) add("RiichiDiscard")
                if (discard != null) {
                    val prior = hand.events.subList(0, last).lastOrNull {
                        it.kind in setOf(ReplayHand.Kind.MELD, ReplayHand.Kind.NUKI, ReplayHand.Kind.DISCARD)
                    }
                    if (prior?.seat == win.from && prior.meld?.quad() == true) add("AfterKongDiscard")
                }
            }
            // A replay's single pao seat can also represent dragons or winds. Committed calls retain the kong order.
            val kanPao = if (!rules.suukantsuPao() || !win.score.hasYaku("Sukantsu")) null else {
                val last = hand.events.lastOrNull { it.seat == win.seat && it.committed && it.meld?.quad() == true }?.meld
                if (last == null) win.pao.takeIf { it < 0 }
                else if (last.type() == Meld.Type.OPEN_QUAD) last.fromSeat() else -1
            }
            riichiInput(rules, hand.dealer, hand.round, hand.finalSeats[win.seat], win.seat, win.from, win.tile,
                circumstances, hand.dora, hand.ura, win.honba, win.sticks, kanPao)
        })

    @JvmStatic
    fun fromLive(view: McrView): List<CalculatorInput> {
        val win = view.result() as? McrSettlement.Win ?: return emptyList()
        val seat = view.seats()[win.winner()]
        val context = win.context()
        return listOf(position(MahjongVariant.MCR, FixedRules.MCR, view.dealer(), win.winner(), win.fromSeat(),
            seat.hand(), seat.melds(), win.tile(), seat.flowers(), mapOf(
                "method" to context.method().calculatorId(), "round_wind" to winds[context.roundWind() - Tile.EAST],
                "kong_win" to context.kongWin().calculatorId(), "last_tile" to context.wallLast().toString(),
                "last_copy" to context.lastCopy().toString())))
    }

    @JvmStatic
    fun fromLive(view: SichuanView): List<CalculatorInput> {
        val result = view.result() ?: return emptyList()
        return sichuanInputs(view.rules(), view.dealer(), view.seats(), result)
    }

    @JvmStatic
    fun fromLive(view: TaiwanView): List<CalculatorInput> {
        val result = view.result() ?: return emptyList()
        val winner = result.winner() ?: return emptyList()
        val win = result.winFacts() ?: return emptyList()
        val seat = view.seats()[winner]
        val dealer = view.dealer()
        val values = mutableMapOf("method" to win.method().calculatorId(), "round_wind" to winds[view.roundWind() - Tile.EAST],
            "continuation" to view.continuation().toString(), "draw_origin" to win.drawOrigin().calculatorId(),
            "last_tile" to win.lastTile().toString(), "opening" to win.opening().calculatorId(), "ready" to seat.ready().calculatorId())
        if (win.flowerEvent() != null) {
            values["flower_event"] = win.flowerEvent().calculatorId()
            values["flower_payer"] = result.supplier()?.let { winds[Math.floorMod(it - dealer, 4)] } ?: "none"
        }
        return listOf(position(MahjongVariant.TAIWAN, view.rules().restore(), dealer, winner, result.supplier() ?: -1,
            seat.concealed(), seat.melds(), win.tile().takeIf { it >= 0 }, seat.flowers().map(FlowerTile::id), values))
    }

    @JvmStatic
    fun fromReplay(hand: TaiwanReplayHand): List<CalculatorInput> {
        val winner = hand.settlement().winner() ?: return emptyList()
        return fromLive(TaiwanGame.restore(hand.finalState()).view(winner))
    }

    @JvmStatic
    fun fromLive(view: HongKongView): List<CalculatorInput> {
        val win = view.result()?.win() ?: return emptyList()
        val seat = view.seats()[win.winner()]
        val c = win.context()
        return listOf(position(HongKongDefinition.HONG_KONG, view.rules(), view.dealer(), win.winner(), win.fromSeat(),
            seat.hand(), seat.melds(), win.tile(), seat.flowers().map(FlowerTile::id), mapOf(
                "method" to c.method().calculatorId(), "round_wind" to winds[c.prevailingWind() - Tile.EAST],
                "last_draw" to c.lastDraw().toString(), "consecutive_kongs" to c.consecutiveKongs().toString(),
                "opening" to c.opening().calculatorId(), "east_concealed_kong" to c.eastDeclaredConcealedKong().toString(),
                "responsible_seat" to seatId(win.responsibleSeat(), view.dealer(), 4))))
    }

    @JvmStatic
    fun fromLive(view: ZungJungView): List<CalculatorInput> {
        val win = view.result()?.win() ?: return emptyList()
        val seat = view.seats()[win.winner()]
        val c = win.context()
        return listOf(position(ZungJungDefinition.ZUNG_JUNG, FixedRules.ZUNG_JUNG, view.dealer(), win.winner(), win.fromSeat(),
            seat.hand(), seat.melds(), win.tile(), emptyList(), mapOf(
                "method" to c.method().calculatorId(), "last_draw" to c.finalDraw().toString(),
                "last_discard" to c.finalDiscard().toString(), "kong_replacement" to c.kongReplacement().toString(),
                "opening" to c.opening().calculatorId(), "east_concealed_kong" to c.eastDeclaredConcealedKong().toString(),
                "responsible_seat" to seatId(win.responsibleSeat(), view.dealer(), 4))))
    }

    @JvmStatic
    fun fromHand(view: RiichiView): CalculatorInput? {
        val viewer = view.viewerSeat()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                RiichiView.Phase.DRAW, RiichiView.Phase.TURN, RiichiView.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        val count = view.rules().players()
        val dora = indicators(view.wall(), 5)
        val values = mapOf(
            "round_wind" to winds[(view.round() / count) % 4],
            "riichi" to if (!seat.riichi()) "none" else if (seat.doubleRiichi()) "double_riichi" else "riichi",
            "honba" to view.honba().toString(),
            "deposits" to view.riichiSticks().toString(),
        )
        return handPosition(MahjongVariant.RIICHI, view.rules(), view.dealer(), viewer, 13, seat.hand(), seat.drawn(),
            seat.melds(), emptyList(), values, VisibleTiles.tiles(view), dora, seat.norths())
    }

    @JvmStatic
    fun fromHand(view: McrView): CalculatorInput? {
        val viewer = view.viewerSeat()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                McrGame.Phase.INITIAL_FLOWERS, McrGame.Phase.REPLACE_FLOWER,
                McrGame.Phase.DRAW, McrGame.Phase.TURN, McrGame.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        val values = mapOf("round_wind" to winds[view.roundWind() - Tile.EAST])
        return handPosition(MahjongVariant.MCR, FixedRules.MCR, view.dealer(), viewer, 13, seat.hand(), seat.drawn(),
            seat.melds(), seat.flowers(), values, VisibleTiles.tiles(view))
    }

    @JvmStatic
    fun fromHand(view: SichuanView): CalculatorInput? {
        val viewer = view.viewerSeat()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                SichuanGame.Phase.VOIDING, SichuanGame.Phase.TURN, SichuanGame.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        if (seat.won()) return null
        val values = buildMap {
            if (seat.voidSuit() in 0..2) put("void_suit", listOf("characters", "circles", "bamboo")[seat.voidSuit()])
            for (i in view.seats().indices) {
                put("active_${seatId(i, view.dealer(), 4)}", (!view.seats()[i].won()).toString())
            }
        }
        return handPosition(MahjongVariant.SICHUAN, view.rules(), view.dealer(), viewer, 13, seat.hand(), seat.drawn(),
            seat.melds(), emptyList(), values, VisibleTiles.tiles(view))
    }

    @JvmStatic
    fun fromHand(view: TaiwanView): CalculatorInput? {
        val viewer = view.recipient()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                TaiwanGame.Phase.DRAW, TaiwanGame.Phase.TURN, TaiwanGame.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        val values = mapOf(
            "round_wind" to winds[view.roundWind() - Tile.EAST],
            "continuation" to view.continuation().toString(),
            "ready" to seat.ready().calculatorId(),
        )
        return handPosition(MahjongVariant.TAIWAN, view.rules().restore(), view.dealer(), viewer, 16, seat.concealed(),
            seat.drawn(), seat.melds(), seat.flowers().map(FlowerTile::id), values, VisibleTiles.tiles(view))
    }

    @JvmStatic
    fun fromHand(view: HongKongView): CalculatorInput? {
        val viewer = view.viewerSeat()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                HongKongGame.Phase.DRAW, HongKongGame.Phase.TURN, HongKongGame.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        val values = mapOf("round_wind" to winds[view.prevailingWind() - Tile.EAST])
        return handPosition(HongKongDefinition.HONG_KONG, view.rules(), view.dealer(), viewer, 13, seat.hand(),
            seat.drawn(), seat.melds(), seat.flowers().map(FlowerTile::id), values, VisibleTiles.tiles(view))
    }

    @JvmStatic
    fun fromHand(view: ZungJungView): CalculatorInput? {
        val viewer = view.viewerSeat()
        if (viewer !in view.seats().indices || view.phase() !in setOf(
                ZungJungGame.Phase.DRAW, ZungJungGame.Phase.TURN, ZungJungGame.Phase.REACTION)) return null
        val seat = view.seats()[viewer]
        return handPosition(ZungJungDefinition.ZUNG_JUNG, FixedRules.ZUNG_JUNG, view.dealer(), viewer, 13, seat.hand(),
            seat.drawn(), seat.melds(), emptyList(), emptyMap(), VisibleTiles.tiles(view))
    }

    /** Uses existing replay validation and reconstruction for formats that store moves instead of final hands. */
    @JvmStatic
    fun fromReplay(match: ReplayMatch, handIndex: Int): List<CalculatorInput> = when (match.variant) {
        MahjongVariant.RIICHI -> match.payload(RiichiReplay::class.java).let { fromReplay(it.rules, it.hands[handIndex]) }
        MahjongVariant.MCR -> fromLive(McrReplayPlayback.timeline(match, handIndex).frames().last().view())
        MahjongVariant.SICHUAN -> {
            val frame = SichuanReplayPlayback.timeline(match, handIndex).frames().last()
            val state = frame.state()
            sichuanInputs(state.rules(), state.wall().dealer(), frame.seats(), checkNotNull(state.result()))
        }
        MahjongVariant.TAIWAN -> fromReplay(match.payload(TaiwanReplay::class.java).hands()[handIndex])
        HongKongDefinition.HONG_KONG -> fromLive(HongKongReplayPlayback.timeline(match, handIndex).last().view())
        ZungJungDefinition.ZUNG_JUNG -> fromLive(ZungJungReplayPlayback.timeline(match, handIndex).last().view())
        else -> emptyList()
    }
}

private fun indicators(wall: List<Int>, offset: Int): List<Int> =
    (0..4).mapNotNull { wall.getOrNull(wall.size - offset - 2 * it)?.takeIf { tile -> tile >= 0 } }

private fun seatId(seat: Int, dealer: Int, count: Int): String =
    if (seat < 0) "none" else winds[Math.floorMod(seat - dealer, count)]

private fun handPosition(variant: MahjongVariant, rules: Any, dealer: Int, viewer: Int, handSize: Int,
                         hand: List<Int>, drawn: Int, melds: List<Meld>, flowers: List<Int>,
                         values: Map<String, String>, visible: Set<Int>,
                         dora: List<Int> = emptyList(), norths: List<Int> = emptyList()): CalculatorInput? {
    if (hand.any { it < 0 || Tile.isFlower(it) } ||
        melds.any { meld -> meld.tiles().any { it < 0 || Tile.isFlower(it) } }) return null
    val tile = if (hand.size + 3 * melds.size == handSize + 1) drawn.takeIf { it >= 0 && it in hand } ?: hand.last() else null
    val situation = if (tile != null) values + ("method" to "self_draw") else values
    val owned = (hand + melds.flatMap(Meld::tiles) + dora + norths).toHashSet()
    val seen = (visible - owned).sorted()
    return position(variant, rules, dealer, viewer, -1, hand, melds, tile, flowers, situation,
        dora, emptyList(), norths, seen)
}

private fun position(variant: MahjongVariant, rules: Any, dealer: Int, winner: Int, supplier: Int, hand: List<Int>,
                     melds: List<Meld>, tile: Int?, flowers: List<Int>, values: Map<String, String>,
                     dora: List<Int> = emptyList(), ura: List<Int> = emptyList(), norths: List<Int> = emptyList(),
                     seen: List<Int> = emptyList()): CalculatorInput {
    val count = (rules as? RiichiRules)?.players() ?: 4
    val rotated = melds.map { Meld(it.type(), it.tiles(), Math.floorMod(it.fromSeat() - dealer, count), it.calledTile()) }
    return CalculatorInput(variant, rules, if (tile == null) hand else hand - tile, rotated, tile, dora, ura, flowers, norths,
        values + mapOf("seat_wind" to seatId(winner, dealer, count), "discarder" to seatId(supplier, dealer, count)), seen)
}

private fun riichiInput(rules: RiichiRules, dealer: Int, round: Int, hand: RiichiView.Seat, winner: Int,
                        supplier: Int, tile: Int, circumstances: List<String>, dora: List<Int>, ura: List<Int>,
                        honba: Int, deposits: Int, kanPao: Int?): CalculatorInput? {
    if (tile < 0 || hand.hand().any { it < 0 }) return null
    val values = riichiFlags.mapValues { (_, flag) -> (flag in circumstances).toString() } + mapOf(
        "method" to if (supplier < 0) "self_draw" else "discard",
        "round_wind" to winds[round / rules.players()],
        "riichi" to if (!hand.riichi()) "none" else if (hand.doubleRiichi()) "double_riichi" else "riichi",
        "ippatsu" to ("Ippatsu" in circumstances).toString(),
        "first_turn_draw" to ("Tenhou" in circumstances || "Chihou" in circumstances).toString(),
        "honba" to honba.toString(), "deposits" to deposits.toString())
    val melds = hand.melds()
    val imported = if (rules.suukantsuPao() && kanPao == -1 && melds.fourthOpenKan() != null && melds.any { it.type() == Meld.Type.ADDED_QUAD })
        values + (SUPERSEDED_OPEN_KAN to melds.kanLayout(winner, rules.players())) else values
    return position(MahjongVariant.RIICHI, rules, dealer, winner, supplier, hand.hand(), hand.melds(), tile, emptyList(),
        imported, dora, if (hand.riichi()) ura else emptyList(), hand.norths())
}

private fun sichuanInputs(rules: SichuanRules, dealer: Int, seats: List<SichuanView.Seat>,
                          result: SichuanSettlement.Result): List<CalculatorInput> =
    java.util.List.copyOf(result.wins().mapIndexed { index, win ->
        val seat = seats[win.seat()]
        val prior = result.wins().take(index).map(SichuanSettlement.Win::seat).toSet()
        val patterns = win.score().patterns()
        val method = if (win.selfDraw()) "self_draw" else if (win.robbingKong()) "robbing_kong" else "discard"
        val claimants = result.wins().filter {
            !it.selfDraw() && it.supplier() == win.supplier() && it.tile() == win.tile()
        }.map(SichuanSettlement.Win::seat)
        val sources = result.ledger().filter {
            it.type() == SichuanSettlement.Type.KONG_TRANSFER && it.payer() == win.supplier() && it.recipient() in claimants
        }.map(SichuanSettlement.Entry::relatedEntry).toSet()
        val income = sources.sumOf { result.ledger()[it].amount() }
        val values = mapOf("method" to method,
            "void_suit" to listOf("characters", "circles", "bamboo")[seat.voidSuit()],
            "after_kong" to (Fan.WIN_AFTER_KONG in patterns).toString(), "shoot_after_kong" to (Fan.SHOOT_AFTER_KONG in patterns).toString(),
            "last_tile" to (Fan.UNDER_THE_SEA in patterns).toString(), "kong_income" to income.toString(),
            "claimants" to claimants.size.toString()) + seats.indices.associate {
            "active_${seatId(it, dealer, 4)}" to (it !in prior).toString()
        }
        position(MahjongVariant.SICHUAN, rules, dealer, win.seat(), if (win.selfDraw()) -1 else win.supplier(),
            seat.hand(), seat.melds(), win.tile(), emptyList(), values)
    })
