package top.skyeyefast.mchjong.engine

import java.util.ArrayList
import java.util.Collections
import java.util.LinkedHashMap

/** Payments and match progression are separate from action legality and transport. */
internal object RiichiSettlement {
    @JvmStatic
    fun win(game: RiichiGame, winners: List<Int>, from: Int, tile: Int) {
        val before = points(game)
        game.wins.clear()
        for ((index, seat) in winners.withIndex()) {
            val circumstances = LegalActions.circumstances(game, seat, from < 0)
            val score = LegalActions.score(game, seat, tile, from < 0, circumstances)
                ?: throw IllegalStateException("Settlement requires a legal winning hand")
            val player = game.players[seat]
            val win = RiichiView.Win(seat, from, tile, score, circumstances, player.kanPao)
            game.wins.add(win)
            game.exposed[seat] = true
            val receiveHonba = index == 0
            val winBefore = ReplayRecorder.points(game)
            val liable = pao(game.rules, score, player.dragonPao, player.windPao, player.kanPao)
            for (payment in winPayments(game.rules, game.dealer, seat, from, score, if (receiveHonba) game.honba else 0, liable)) {
                transfer(game, payment.payer(), payment.receiver(), payment.points().toInt())
            }
            game.recorder?.win(
                game,
                win,
                winBefore,
                liable.keys.firstOrNull() ?: -1,
                if (receiveHonba) game.honba else 0,
            )
        }
        game.players[winners.first()].points += depositPoints(game.riichiSticks)
        game.recorder?.awardDeposit(game.riichiSticks)
        game.riichiSticks = 0
        finish(game, game.dealer in winners, false, false, if (from < 0) "tsumo" else "ron", before)
    }

    fun depositPoints(sticks: Int): Int = sticks * 1000

    fun winPayments(rules: RiichiRules, dealer: Int, winner: Int, from: Int, score: HandScore, honba: Int,
                    liable: Map<Int, Int>): List<PointTransfer> = buildList {
        fun transfer(payer: Int, recipient: Int, points: Int) {
            if (points != 0) add(PointTransfer(payer, recipient, points.toLong()))
        }
        val liableUnits = liable.values.sum()
        val normalUnits = score.yakuman() - liableUnits
        if (score.yakuman() == 0 || normalUnits > 0) {
            val ron = if (score.yakuman() == 0) score.ron() else normalUnits * if (winner == dealer) 48000 else 32000
            val dealerPay = if (score.yakuman() == 0) score.tsumoDealer() else normalUnits * 16000
            val childPay = if (score.yakuman() == 0) score.tsumoChild() else normalUnits * if (winner == dealer) 16000 else 8000
            if (from >= 0) {
                transfer(from, winner, ron)
            } else {
                for (payer in 0 until rules.players()) if (payer != winner) {
                    transfer(payer, winner, tsumoPayment(payer, dealer, dealerPay, childPay))
                }
            }
        }
        for ((payer, units) in liable) {
            var total = units * if (winner == dealer) 48000 else 32000
            if (from < 0) {
                if (rules.sanma()) total -= units * if (winner == dealer) 16000 else 8000
                transfer(payer, winner, total)
            } else if (payer == from) {
                transfer(from, winner, total)
            } else {
                transfer(payer, winner, total / 2)
                transfer(from, winner, total / 2)
            }
        }
        val honbaTotal = honba * 100 * (rules.players() - 1)
        if (
            liable.isNotEmpty() && !(from >= 0 && rules.paoRonHonbaByDiscarder()) &&
            !(from < 0 && rules.paoTsumoHonbaShared() && normalUnits > 0)
        ) {
            transfer(liable.keys.first(), winner, honbaTotal)
        } else if (from >= 0) {
            transfer(from, winner, honbaTotal)
        } else {
            for (payer in 0 until rules.players()) if (payer != winner) {
                transfer(payer, winner, honba * 100)
            }
        }
    }

    fun pao(rules: RiichiRules, score: HandScore, dragon: Int, wind: Int, kan: Int): Map<Int, Int> {
        val liable = LinkedHashMap<Int, Int>()
        if (!rules.pao() || score.yakuman() == 0) return liable
        if (dragon >= 0 && score.hasYaku("Daisangen")) merge(liable, dragon, 1)
        if (wind >= 0 && score.hasYaku("Daisushi")) {
            merge(liable, wind, if (rules.doubleYakuman()) 2 else 1)
        }
        if (kan >= 0 && score.hasYaku("Sukantsu")) merge(liable, kan, 1)
        if (rules.wholeHandPao() && liable.isNotEmpty()) {
            val payer = liable.keys.first()
            liable.clear()
            liable[payer] = score.yakuman()
        } else if (!rules.compoundYakuman()) {
            var remaining = score.yakuman()
            val entries = liable.entries.iterator()
            while (entries.hasNext()) {
                val entry = entries.next()
                val units = minOf(remaining, entry.value)
                if (units == 0) entries.remove() else entry.setValue(units)
                remaining -= units
            }
        }
        return liable
    }

    private fun merge(values: MutableMap<Int, Int>, key: Int, amount: Int) {
        values[key] = (values[key] ?: 0) + amount
    }

    @JvmStatic
    fun abort(game: RiichiGame, reason: String) {
        finish(game, true, true, true, reason, points(game))
    }

    @JvmStatic
    fun exhaustive(game: RiichiGame) {
        val before = points(game)
        val tenpai = BooleanArray(4)
        val nagashi = mutableListOf<Int>()
        var count = 0
        for (seat in 0 until game.rules.players()) {
            val player = game.players[seat]
            tenpai[seat] = LegalActions.formalTenpai(game, seat)
            if (tenpai[seat]) count++
            game.exposed[seat] = tenpai[seat]
            if (nagashiEligible(game.rules, player.melds, player.river)) {
                nagashi += seat
            }
        }
        if (nagashi.isNotEmpty()) {
            for (seat in nagashi) {
                val score = nagashiScore(seat == game.dealer)
                game.wins.add(RiichiView.Win(seat, -1, Tile.ABSENT, score))
                // Nagashi replaces noten payments. It does not take the riichi pot or honba.
                for (payment in winPayments(game.rules, game.dealer, seat, -1, score, 0, emptyMap())) {
                    transfer(game, payment.payer(), payment.receiver(), payment.points().toInt())
                }
            }
        } else if (count > 0 && count < game.rules.players()) {
            if (game.rules.preset() == RiichiPreset.WASHIZU && count == 2) {
                for (payer in 0 until 4) if (!tenpai[payer]) {
                    val receiver = if (tenpai[payer xor 1]) payer xor 1 else payer xor 3
                    transfer(game, payer, receiver, 1500)
                }
            } else {
                val pool = if (game.rules.sanma()) 2000 else 3000
                val payment = pool / (count * (game.rules.players() - count))
                for (payer in 0 until game.rules.players()) if (!tenpai[payer]) {
                    for (receiver in 0 until game.rules.players()) if (tenpai[receiver]) transfer(game, payer, receiver, payment)
                }
            }
        }
        finish(game, tenpai[game.dealer], true, false, if (nagashi.isEmpty()) "exhaustive" else "nagashi", before)
    }

    @JvmStatic
    fun nagashiEligible(rules: RiichiRules, melds: List<Meld>, river: List<RiichiDiscard>): Boolean =
        rules.nagashiMangan() && river.isNotEmpty() &&
            (rules.nagashiAllowsCalls() || melds.all { it.closed() }) &&
            river.all { !it.called() && Tile.terminalOrHonor(Tile.kind(it.tile())) }

    @JvmStatic
    fun nagashiScore(dealer: Boolean): HandScore = HandScore(
        5, 0, 0, if (dealer) 12000 else 8000, 4000, if (dealer) 4000 else 2000,
        listOf(HandScore.Yaku("Nagashi", 5, false)), 0,
    )

    @JvmStatic
    fun tsumoPayment(payer: Int, dealer: Int, dealerPay: Int, childPay: Int): Int =
        if (payer == dealer) dealerPay else childPay

    private fun transfer(game: RiichiGame, payer: Int, recipient: Int, points: Int) {
        if (payer == recipient || points < 0) throw IllegalStateException("Invalid point transfer")
        if (points == 0) return
        game.players[payer].points -= points
        game.players[recipient].points += points
        game.transfers.add(PointTransfer(payer, recipient, points.toLong()))
    }

    private fun points(game: RiichiGame): IntArray = IntArray(game.players.size) { game.players[it].points }

    private fun finish(game: RiichiGame, repeats: Boolean, draw: Boolean, abort: Boolean, reason: String, before: IntArray) {
        game.dealerRepeats = repeats
        game.drawResult = draw
        game.abortResult = abort
        game.result = reason
        for (player in game.players) player.member.ready = false
        var series = game.session.washizuSeries()
        if (series != null) {
            series = series.applyDirectTransfers(game.transfers)
        }
        val exhausted = series != null && series.exhausted()
        val end = exhausted || matchEnds(game)
        game.newDecision(if (end) RiichiGame.Phase.MATCH_END else RiichiGame.Phase.HAND_END)
        if (end) finalScores(game)
        if (series != null) {
            if (end && !exhausted) {
                series = series.applyEndOfHanchan(
                    game.finalScores[WashizuSeries.CHALLENGER_PRINCIPAL],
                    game.finalScores[WashizuSeries.DEFENDER_PRINCIPAL],
                )
            }
            game.session.setWashizuSeries(series)
        }
        game.deltas = ArrayList()
        for (seat in 0 until 4) game.deltas.add(game.players[seat].points - before[seat])
        game.finishReplay()
    }

    private fun matchEnds(game: RiichiGame): Boolean {
        val n = game.rules.players()
        if (game.rules.bankruptcy()) {
            for (seat in 0 until n) if (game.players[seat].points < 0) return true
        }
        if (game.round < game.rules.scheduledRounds() - 1 || game.abortResult) return false
        val top = ranking(game).first()
        if (game.dealerRepeats) {
            return game.rules.agariYame() && top == game.dealer && game.players[top].points >= game.rules.targetPoints()
        }
        if (!game.rules.extension()) return true
        return game.players[top].points >= game.rules.targetPoints() || game.round >= game.rules.scheduledRounds() + n - 1
    }

    private fun ranking(game: RiichiGame): List<Int> =
        (0 until game.rules.players()).sortedWith(
            compareBy<Int> { -game.players[it].points }
                .thenBy { Math.floorMod(it - game.initialDealer, game.rules.players()) },
        )

    private fun finalScores(game: RiichiGame) {
        val ranking = ranking(game)
        val groups = mutableListOf<MutableList<Int>>()
        for (seat in ranking) {
            if (
                groups.isNotEmpty() && game.rules.sharedRanks() &&
                game.players[groups.last().first()].points == game.players[seat].points
            ) {
                groups.last().add(seat)
            } else {
                groups += mutableListOf(seat)
            }
        }
        val top = groups.first()
        if (game.rules.awardFinalDeposits()) {
            for (i in top.indices) {
                game.players[top[i]].points += game.riichiSticks * (10 / top.size + if (i < 10 % top.size) 1 else 0) * 100
            }
            game.riichiSticks = 0
        }
        val floating = ranking.count { game.players[it].points >= game.rules.returnPoints() }
        val bonus = game.rules.placementPoints(floating)
        val uma = bonus.copyOf()
        bonus[0] += (game.rules.returnPoints() - game.rules.startingPoints()) * game.rules.players()
        game.finalScores = ArrayList(Collections.nCopies(game.rules.players(), 0.0))
        game.finalUma = ArrayList(Collections.nCopies(game.rules.players(), 0.0))
        game.finalRanks = ArrayList(Collections.nCopies(game.rules.players(), 0))
        var place = 0
        for (group in groups) {
            val rank = place + 1
            var placement = 0
            var umaPlacement = 0
            for (ignored in group.indices) {
                umaPlacement += uma[place]
                placement += bonus[place++]
            }
            for (i in group.indices) {
                val seat = group[i]
                // Combine points before converting to thousands. Two rounded doubles
                // can put an exact 50-point Washizu stake tie just below half.
                fun share(total: Int, points: Int = 0): Double {
                    if (!game.rules.roundSharedPlacement()) {
                        return (points.toLong() * group.size + total) / (1000.0 * group.size)
                    }
                    val units = Math.floorDiv(total / 100, group.size) + if (i < Math.floorMod(total / 100, group.size)) 1 else 0
                    return (points + units * 100L) / 1000.0
                }
                game.finalRanks[seat] = rank
                game.finalScores[seat] = share(placement, game.players[seat].points - game.rules.returnPoints())
                val umaShare = share(umaPlacement)
                game.finalUma[seat] = umaShare
                val player = game.players[seat]
                if (game.rules.preset() != RiichiPreset.WASHIZU && player.member.id != null && !player.member.bot) {
                    val experience = game.session.worldPolicy.experienceChange(umaShare)
                    if (experience != 0) game.session.pendingExperience.merge(player.member.id, experience, Integer::sum)
                }
            }
        }
    }
}
