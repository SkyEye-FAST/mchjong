package top.skyeyefast.mchjong.engine

import top.skyeyefast.mchjong.engine.ReplayHand.Kind.DISCARD
import top.skyeyefast.mchjong.engine.ReplayHand.Kind.DORA
import top.skyeyefast.mchjong.engine.ReplayHand.Kind.DRAW
import top.skyeyefast.mchjong.engine.ReplayHand.Kind.MELD
import top.skyeyefast.mchjong.engine.ReplayHand.Kind.NUKI
import top.skyeyefast.mchjong.engine.ReplayHand.Kind.RIICHI

/** Private recorder, persisted alongside the live game and sealed only after settlement. */
internal class ReplayRecorder(game: RiichiGame) {
    private var number = game.handNumber
    private var round = game.round
    private var dealer = game.dealer
    private var honba = game.honba
    private var sticks = game.riichiSticks
    private var initialPoints = points(game)
    private var initialHands = game.players.take(game.rules.players()).map { java.util.List.copyOf(it.hand) }
    private var initialDora = java.util.List.copyOf(game.wall.indicators(false))
    private var wall: ReplayWall? = game.wall.replay()
    private val events = mutableListOf<ReplayHand.Event>()
    private val decisions = mutableListOf<ReplayHand.Decision>()
    private val wins = mutableListOf<ReplayHand.Win>()
    private var pendingDeclaration = -1
    private var indicators = 1

    fun save(): ReplayRecorderState = ReplayRecorderState(
        number, round, dealer, honba, sticks, initialPoints, initialHands, initialDora, wall,
        java.util.List.copyOf(events), java.util.List.copyOf(decisions), java.util.List.copyOf(wins),
        pendingDeclaration, indicators,
    )

    fun riichiSafeTiles(): Map<Int, Long> = RiichiSafety.from(events)

    fun botOpening(seat: Int): BotPosition.Opening = BotPosition.Opening(
        round, dealer, honba, sticks, initialPoints, initialHands[seat], initialDora.first(),
    )

    fun botEvents(viewer: Int): List<BotPosition.Event> = events.map { event ->
        val meld = event.meld
        val kind = if (event.kind == RIICHI) "RIICHI_ACCEPTED"
            else if (event.kind == MELD) RiichiAction.Type.fromMeld(meld!!.type()).name
            else event.kind.name
        val call = meld != null && meld.type() in setOf(Meld.Type.SEQUENCE, Meld.Type.TRIPLET, Meld.Type.OPEN_QUAD)
        val consumed = if (meld == null) emptyList() else meld.tiles().toMutableList().apply {
            if (call) remove(meld.calledTile())
            if (meld.type() == Meld.Type.ADDED_QUAD) remove(event.tile)
        }
        BotPosition.Event(
            kind,
            if (event.kind == DORA) null else event.seat,
            if (event.kind == RIICHI || event.kind == DRAW && event.seat != viewer || event.kind == MELD && call) null
                else event.tile.takeIf { it >= 0 },
            event.tsumogiri,
            event.riichi,
            if (call) meld.fromSeat() else null,
            if (call) meld.calledTile() else null,
            consumed,
        )
    }

    fun draw(seat: Int, tile: Int) {
        events += ReplayHand.Event(DRAW, seat, tile, null, false, false, true)
    }

    fun discard(seat: Int, tile: Int, drawn: Boolean, riichi: Boolean) {
        events += ReplayHand.Event(DISCARD, seat, tile, null, drawn, riichi, true)
    }

    fun riichi(seat: Int) {
        events += ReplayHand.Event(RIICHI, seat, Tile.ABSENT, null, false, false, true)
    }

    fun call(seat: Int, meld: Meld) {
        events += ReplayHand.Event(MELD, seat, meld.calledTile(), meld, false, false, true)
    }

    fun declare(game: RiichiGame, seat: Int, action: RiichiAction) {
        val tile = game.lastTile
        val meld = when (action.type()) {
            RiichiAction.Type.CLOSED_KAN -> Meld(Meld.Type.CONCEALED_QUAD, action.tiles(), seat, Tile.ABSENT)
            RiichiAction.Type.ADDED_KAN -> {
                val pon = game.players[seat].melds.first {
                    it.type() == Meld.Type.TRIPLET && it.kind() == Tile.kind(tile)
                }
                val tiles = pon.tiles().toMutableList()
                tiles += tile
                Meld(Meld.Type.ADDED_QUAD, tiles, pon.fromSeat(), pon.calledTile())
            }
            else -> null
        }
        pendingDeclaration = events.size
        events += ReplayHand.Event(if (action.type() == RiichiAction.Type.NUKI) NUKI else MELD, seat, tile, meld, false, false, false)
    }

    fun confirmDeclaration() {
        if (pendingDeclaration >= 0) events[pendingDeclaration] = events[pendingDeclaration].commit()
        pendingDeclaration = -1
    }

    fun dora(game: RiichiGame) {
        val revealed = game.wall.indicators(false)
        while (indicators < revealed.size) {
            events += ReplayHand.Event(DORA, -1, revealed[indicators++], null, false, false, true)
        }
    }

    fun decision(seat: Int, options: List<RiichiAction>, selected: Int) {
        decisions += ReplayHand.Decision(seat, events.size, java.util.List.copyOf(options), selected)
    }

    fun win(
        game: RiichiGame,
        win: RiichiView.Win,
        before: List<Int>,
        pao: Int,
        bonus: Int,
    ) {
        val changes = List(game.rules.players()) { game.players[it].points - before[it] }
        val player = game.players[win.seat()]
        val score = win.score()
        val tile = win.tile()
        val all = player.hand.toMutableList()
        if (tile >= 0 && all.size + player.melds.size * 3 == 13) all += tile
        player.melds.forEach { all.addAll(it.tiles()) }
        all.addAll(player.norths)
        val bonuses = score.yakuman() == 0 && !score.hasYaku("Renhou")
        val red = if (bonuses) all.count(Tile::red) else 0
        val north = if (bonuses) player.norths.size else 0
        var ura = 0
        if (bonuses && game.rules.uraDora() && player.riichi) {
            for (i in 0 until game.wall.revealed) {
                val indicator = game.wall.tiles[game.wall.ura[i]]
                val kind = Tile.doraAfter(Tile.kind(indicator), game.rules.sanma())
                ura += all.count { Tile.kind(it) == kind }
            }
        }
        wins += ReplayHand.Win(
            win.seat(),
            win.from(),
            tile,
            score,
            java.util.List.copyOf(changes),
            pao,
            bonus,
            0,
            maxOf(0, score.dora() - red - ura - north),
            ura,
            red,
            north,
            win.circumstances(),
        )
    }

    fun awardDeposit(amount: Int) {
        if (wins.isNotEmpty()) wins[0] = wins.first().withDeposit(amount)
    }

    fun finish(game: RiichiGame): ReplayHand {
        val view = game.view(null)
        val allSeats = mutableListOf<RiichiView.Seat>()
        for (i in 0 until game.rules.players()) {
            val visible = view.seats()[i]
            val player = game.players[i]
            val hand = player.hand.toMutableList()
            hand.sortWith(game.rules.handOrder())
            if (player.drawn >= 0 && hand.remove(player.drawn)) hand += player.drawn
            allSeats += RiichiView.Seat(
                visible.entityBot(),
                ReplayMatch.recordedName(visible.name()),
                visible.occupied(),
                visible.bot(),
                visible.ready(),
                visible.points(),
                hand,
                player.drawn,
                visible.melds(),
                visible.river(),
                visible.norths(),
                visible.riichi(),
                visible.exposed(),
                visible.doubleRiichi(),
            )
        }
        val ura = mutableListOf<Int>()
        if (game.rules.uraDora() && game.wins.any { game.players[it.seat()].riichi }) {
            for (i in 0 until game.wall.revealed) ura += game.wall.tiles[game.wall.ura[i]]
        }
        return ReplayHand(
            number,
            round,
            dealer,
            honba,
            sticks,
            initialPoints,
            initialHands,
            initialDora,
            wall ?: Wall.replay(game.rules, game.session.seed + 0x9e3779b97f4a7c15uL.toLong() * number, dealer, game.suppliedTiles),
            java.util.List.copyOf(events),
            java.util.List.copyOf(decisions),
            java.util.List.copyOf(allSeats),
            java.util.List.copyOf(wins),
            game.result,
            java.util.List.copyOf(game.deltas.subList(0, game.rules.players())),
            java.util.List.copyOf(game.wall.indicators(false)),
            java.util.List.copyOf(ura),
            java.util.List.copyOf(game.finalScores),
            java.util.List.copyOf(game.finalRanks),
            java.util.List.copyOf(game.transfers),
            view.washizu(),
        )
    }

    companion object {
        fun points(game: RiichiGame): List<Int> = List(game.rules.players()) { game.players[it].points }

        @JvmStatic
        fun restore(game: RiichiGame, saved: ReplayRecorderState): ReplayRecorder = ReplayRecorder(game).apply {
            number = saved.number()
            round = saved.round()
            dealer = saved.dealer()
            honba = saved.honba()
            sticks = saved.sticks()
            initialPoints = saved.initialPoints()
            initialHands = saved.initialHands()
            initialDora = saved.initialDora()
            wall = saved.wall()
            events.clear(); events.addAll(saved.events())
            decisions.clear(); decisions.addAll(saved.decisions())
            wins.clear(); wins.addAll(saved.wins())
            pendingDeclaration = saved.pendingDeclaration()
            indicators = saved.indicators()
        }
    }
}
