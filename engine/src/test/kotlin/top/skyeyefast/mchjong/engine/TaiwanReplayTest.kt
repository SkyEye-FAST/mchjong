package top.skyeyefast.mchjong.engine

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID
import top.skyeyefast.mchjong.engine.TaiwanAction.Type
import top.skyeyefast.mchjong.engine.TaiwanFixtures.fixture
import top.skyeyefast.mchjong.engine.TaiwanFixtures.wait
import top.skyeyefast.mchjong.engine.TaiwanReplayHand.Kind
import top.skyeyefast.mchjong.engine.stats.MatchSummary

class TaiwanReplayTest {
    private val players = (0..3).map { ReplayMatch.Participant(UUID(71,it.toLong()),"Player $it",it != 0) }
    private fun match(hand: TaiwanReplayHand) = ReplayMatch(UUID.randomUUID(),UUID(72,1),1,2,players,
        MahjongVariant.TAIWAN,false,TaiwanReplay(hand.recording().rules(),listOf(hand)))
    private inner class Run(var game: TaiwanGame, number: Int = 1, scores: List<Long> = List(4) { 0L }) {
        var recorder = TaiwanReplayRecorder(number,scores,game)
        fun act(seat: Int, type: Type, kind: Int? = null) {
            val d = game.decisions().single { it.seat == seat }
            val selected = d.actions.indexOfFirst { it.type == type && (kind == null || it.tiles.any { t -> Tile.kind(t) == kind }) }
            assertTrue(selected >= 0,"Missing $type/$kind")
            val before = game.save()
            game.submit(seat,d.token,selected)
            recorder.accepted(before,seat,d.actions,selected,game)
        }
        fun pass() { game.decisions().toList().forEach { act(it.seat,Type.PASS) } }
        fun restore() {
            val recording = StrictJson.decode(ReplayCodec.encode(recorder.save()),TaiwanReplayRecorder.State::class.java,8*1024*1024)
            game = TaiwanCodec.restore(TaiwanCodec.save(game)); recorder = TaiwanReplayRecorder(recording)
            assertTrue(TaiwanReplayPlayback.samePosition(TaiwanReplayPlayback.reconstruct(recording).save(),game.save()))
        }
        fun finish(preserveHand: Int? = null): TaiwanReplayHand {
            var moves = 0
            while (game.phase != TaiwanGame.Phase.FINISHED) {
                assertTrue(++moves < 1000)
                if (game.phase == TaiwanGame.Phase.REACTION) pass()
                else act(game.turn,Type.DISCARD,if (game.turn == preserveHand) Tile.kind(game.save().drawn()) else null)
            }
            val hand = recorder.finish(game)
            val replay = ReplayCodec.decode(ReplayCodec.encode(match(hand)),ReplayMatch::class.java)
            ReplayCodec.validate(replay)
            val timeline = TaiwanReplayPlayback.timeline(replay,0)
            assertTrue(TaiwanReplayPlayback.samePosition(game.save(),timeline.frames().last().state()))
            assertEquals(hand.finalScores(),timeline.frames().last().scores())
            assertEquals(hand.events(),timeline.frames().map { it.event() })
            for (frame in timeline.frames()) {
                val state = frame.state()
                val owned = state.wall().slots().filter { it >= 0 } + state.players().flatMap { p ->
                    p.hand()+p.melds().flatMap { it.tiles() }+p.flowers().map { it.id() }+p.river() }
                assertEquals(hand.recording().wall().toSet(),owned.toSet())
                assertEquals(owned.size,owned.toSet().size)
            }
            return hand
        }
    }
    @Test fun bothWallsOrdinaryPlayAndRecorderRestoreKeepExactPhysicalState() {
        for (preset in TaiwanPreset.entries) {
            val run = Run(TaiwanGame.shuffled(4,preset.rules()))
            val sameSeed = TaiwanGame.shuffled(4,preset.rules())
            assertEquals(sameSeed.wall.physicalSlots(),run.game.wall.physicalSlots())
            assertEquals((0..3).map { sameSeed.player(it).concealed },(0..3).map { run.game.player(it).concealed })
            run.act(0,Type.DISCARD); run.restore()
            run.act(run.game.decisions().first().seat,Type.PASS); run.restore() // Partial reaction.
            run.pass()
            val hand = run.finish()
            assertEquals(if (preset == TaiwanPreset.POCKET_COMMON) 144 else 136,hand.recording().wall().size)
            assertTrue(hand.events().any { it.kind() == Kind.DRAW })
            assertNull(hand.settlement().winner())
            assertEquals(0,run.game.wall.drawable)
            assertEquals(run.game.opening.dealer,hand.settlement().nextDealer())
            assertEquals(1,hand.settlement().nextContinuation())
            assertEquals(0L,hand.settlement().deltas().sum())
        }
    }
    @Test fun initialAndContinuousFlowersAreAutomaticFramesWithNoInventedDecision() {
        val run = Run(fixture(mapOf(0 to listOf(136),1 to listOf(137)),draws=listOf(139),tail=listOf(138,32,33,140,31)))
        run.act(0,Type.DISCARD); run.pass()
        val hand = run.finish()
        val opening = hand.events().filter { it.actionCursor() == 0 }
        assertEquals(listOf(136,137,138),opening.filter { it.kind() == Kind.FLOWER }.map { it.tile() })
        assertEquals(3,opening.count { it.kind() == Kind.REPLACEMENT })
        assertTrue(hand.events().any { it.kind() == Kind.REPLACEMENT && it.tile() == 140 })
        assertTrue(hand.decisions().all { d -> d.options().none { it.type().name.contains("FLOWER") } })
    }
    @Test fun chowPongAndReactionPriorityComeFromAcceptedEngineChoices() {
        val pong = Run(fixture(mapOf(0 to listOf(4),1 to listOf(3,5),2 to listOf(4,4))))
        pong.act(0,Type.DISCARD,4); pong.act(1,Type.CHOW); pong.restore(); pong.act(3,Type.PASS); pong.act(2,Type.PONG)
        val hand = pong.finish()
        assertTrue(hand.events().any { it.kind() == Kind.PONG })
        assertFalse(hand.events().any { it.kind() == Kind.CHOW })
        val chow = Run(fixture(mapOf(0 to listOf(4),1 to listOf(3,5))))
        chow.act(0,Type.DISCARD,4); chow.act(1,Type.CHOW); chow.pass()
        assertTrue(chow.finish().events().any { it.kind() == Kind.CHOW })
    }
    @Test fun allKongsReplacementWinAndRobbingWindowReplayExactly() {
        val concealed = Run(fixture(mapOf(0 to listOf(0,0,0,0)),tail=listOf(136,33)))
        concealed.act(0,Type.CONCEALED_KONG,0); concealed.restore()
        assertTrue(concealed.finish().events().any { it.kind() == Kind.CONCEALED_KONG })
        val caller = listOf(0,0,0,3,4,5,9,10,11,18,19,20,24,25,26,31)
        val open = Run(fixture(mapOf(0 to listOf(0),1 to caller),tail=listOf(31)))
        open.act(0,Type.DISCARD,0); open.act(1,Type.OPEN_KONG); open.pass(); open.act(1,Type.WIN)
        assertTrue(open.finish().events().any { it.kind() == Kind.OPEN_KONG })
        fun pending(): Run {
            val run = Run(TaiwanFixtures.addedKongDeal())
            run.act(0,Type.DISCARD,0); run.act(1,Type.PONG); run.pass(); run.act(1,Type.DISCARD,30); run.pass()
            repeat(3) { run.act(run.game.turn,Type.DISCARD,32); run.pass() }
            run.act(1,Type.ADDED_KONG); run.act(3,Type.PASS); run.restore()
            return run
        }
        val robbed = pending(); robbed.act(2,Type.WIN); robbed.pass()
        val robbery = robbed.finish()
        assertEquals(TaiwanWinContext.Method.ROBBING_KONG,robbery.finalState().outcome().method())
        assertTrue(robbery.events().any { it.kind() == Kind.KONG_OFFER })
        assertTrue(robbery.events().any { it.kind() == Kind.ROBBING_KONG })
        assertFalse(robbery.events().any { it.kind() == Kind.ADDED_KONG })
        val committed = pending(); committed.pass()
        assertTrue(committed.finish().events().any { it.kind() == Kind.ADDED_KONG })
    }
    @Test fun standingsUseTheLeastFavorableDiscarderAndPayDealerContinuation() {
        val rules = TaiwanPreset.POCKET_COMMON.rules()
        val target = CalculatorStandings.overtakes(MahjongVariant.TAIWAN, rules, listOf(-1L, 0L, 6L, -1L),
            mapOf("seat_wind" to "south", "continuation" to "2")).single()
        assertEquals(Overtake(2, 6, Requirement(3, 0, null, 4, listOf(0L, 0L, 4L, 0L)),
            Requirement(6, 0, null, 7, listOf(0L, 0L, 0L, 7L)), Requirement(0, 0, null, 8, listOf(6L, 0L, 1L, 1L))), target)
    }

    @Test fun standingsSeparateFlowerLiabilityFromAWinningReplacementHand() {
        fun targets(event: String, west: Long, north: Long) =
            CalculatorStandings.overtakes(MahjongVariant.TAIWAN, TaiwanFixtures.pocket, listOf(-1L, 0L, west, north),
                mapOf("seat_wind" to "south", "method" to "self_draw", "flower_event" to event, "flower_payer" to "west"))
        val ordinary = targets("none", 17, 9)
        for (event in listOf("seven_on_opponent_flower", "seven_after_initial_replacement")) {
            val (payer, other) = targets(event, 17, 9)
            assertEquals(Requirement(8, 0, null, 9, listOf(0L, 0L, 9L, 0L)), payer.selfDraw)
            assertNull(other.selfDraw) // Gaining nine only ties North.
            assertEquals(ordinary.first().direct, payer.direct)
            assertEquals(ordinary.last().other, other.other)
        }
        assertEquals(Requirement(8, 0, null, 28, listOf(10L, 0L, 9L, 9L)),
            targets("eight_after_initial_replacement", -1, 36).single().selfDraw)
        assertEquals(Requirement(13, 0, null, 27, listOf(7L, 0L, 14L, 6L)),
            targets("seven_after_replacement", -1, 32).single().selfDraw)
    }

    @Test fun readyNormalWinAndCompulsoryFlowerVictoriesAreNative() {
        val ready = Run(fixture(mapOf(0 to wait+30),draws=listOf(31,31,31,32)))
        ready.act(0,Type.READY_DISCARD,30); ready.pass(); ready.restore()
        assertTrue(ready.finish().events().any { it.kind() == Kind.READY })
        val win = Run(fixture(mapOf(0 to listOf(33),1 to wait,2 to wait)))
        win.act(0,Type.DISCARD,33); win.act(2,Type.WIN); win.restore(); win.act(3,Type.PASS); win.act(1,Type.WIN)
        val hand = win.finish()
        assertEquals(1, hand.settlement().winner())
        val input = CalculatorImports.fromReplay(hand).single()
        val result = HandCalculators.get(input.variant()).orElseThrow().evaluate(input) as CalculatorResult.Complete
        val score = result.score().nativeScore() as TaiwanHandAnalyzer.Score
        assertEquals(hand.settlement().score()!!.awards(), score.awards)
        assertEquals(hand.settlement().score()!!.tai(), score.tai)
        assertEquals(hand.settlement().deltas(), result.score().deltas())
        val invalid = CalculatorInput(input.variant(), input.rules(), input.concealed(), input.melds(),
            input.winningTile(), emptyList(), emptyList(), emptyList(), emptyList(),
            input.situation() + mapOf("method" to "self_draw", "flower_event" to "eight_after_replacement"), emptyList())
        assertEquals(CalculatorResult.Invalid("flower_event"), HandCalculators.get(input.variant()).orElseThrow().evaluate(invalid))
        val restored = TaiwanGame.restore(hand.finalState())
        assertTrue(CalculatorImports.fromLive(restored.view(0)).isEmpty())
        assertEquals(input.situation(), CalculatorImports.fromLive(restored.view(1)).single().situation())
        for (eight in listOf(false,true)) {
            val flowers = Run(fixture(if (eight) mapOf(1 to (136..143).toList()) else mapOf(1 to (136..142).toList(),2 to listOf(143))))
            val flowerHand = flowers.finish()
            assertTrue(flowerHand.decisions().isEmpty())
            assertTrue(flowerHand.events().any { it.kind() == Kind.FLOWER_WIN && it.actionCursor() == 0 })
            val flowerInput = CalculatorImports.fromReplay(flowerHand).single()
            val flowerResult = HandCalculators.get(flowerInput.variant()).orElseThrow().evaluate(flowerInput) as CalculatorResult.Complete
            assertEquals(flowerHand.settlement().deltas(), flowerResult.score().deltas())
        }
        val steal = Run(fixture(mapOf(1 to (136..142).toList()),draws=listOf(32,143)))
        steal.act(0,Type.DISCARD); steal.pass(); steal.act(1,Type.DISCARD,32); steal.pass()
        assertEquals(TaiwanHandAnalyzer.FlowerEvent.SEVEN_ON_OPPONENT_FLOWER,steal.finish().finalState().outcome().flowerEvent())
        for (eight in listOf(false,true)) {
            val own=Run(fixture(if (eight) mapOf(1 to (136..142).toList()) else mapOf(1 to (136..141).toList(),2 to listOf(143)),
                draws=listOf(if (eight) 143 else 142),tail=(0..7).toList()))
            own.act(0,Type.DISCARD); own.pass()
            assertEquals(if (eight) TaiwanHandAnalyzer.FlowerEvent.EIGHT_AFTER_REPLACEMENT else TaiwanHandAnalyzer.FlowerEvent.SEVEN_AFTER_REPLACEMENT,
                own.finish().finalState().outcome().flowerEvent())
        }
    }
    @Test fun drawStatisticsCountUndeclaredReadyHands() {
        val run = Run(fixture(mapOf(0 to wait+30),rules=TaiwanPreset.SOUTHERN_COMMON.rules()))
        run.act(0,Type.DISCARD,30)
        val hand = run.finish(preserveHand=0)
        assertNull(hand.settlement().winner())
        assertEquals(TaiwanWinContext.Ready.NONE,hand.finalState().players()[0].ready())
        val summary = MatchSummary.of(match(hand),players[0].id)
        assertEquals(1,summary.drawHands())
        assertEquals(1,summary.readyAtDraw())
    }
    @Test fun changedOptionsSelectionEventsWallAndSettlementAreRejected() {
        val run = Run(fixture(mapOf(0 to listOf(33),1 to wait)))
        run.act(0,Type.DISCARD,33); run.act(1,Type.WIN); run.pass()
        val replay = match(run.finish())
        fun altered(change: (com.google.gson.JsonObject) -> Unit) {
            val tree = JsonParser.parseString(ReplayCodec.encode(replay)).asJsonObject
            val hand = tree.getAsJsonObject("taiwan").getAsJsonArray("hands")[0].asJsonObject
            change(hand)
            assertThrows(IllegalArgumentException::class.java) { ReplayCodec.validate(ReplayCodec.decode(tree.toString(),ReplayMatch::class.java)) }
        }
        altered { h -> h.getAsJsonObject("recording").getAsJsonArray("decisions")[0].asJsonObject.addProperty("selected",999) }
        altered { h -> h.getAsJsonObject("recording").getAsJsonArray("decisions")[0].asJsonObject.getAsJsonArray("options").remove(0) }
        altered { h -> h.getAsJsonObject("recording").getAsJsonArray("events")[1].asJsonObject.addProperty("tile",135) }
        altered { h -> val wall=h.getAsJsonObject("recording").getAsJsonArray("wall"); val a=wall[6]; wall.set(6,wall[7]); wall.set(7,a) }
        altered { h -> h.getAsJsonObject("settlement").addProperty("nextContinuation",1) }
        altered { h -> h.getAsJsonObject("finalState").getAsJsonObject("wall").addProperty("tail",99) }
    }
    @Test fun headerKeepsAdjacentLongScoresDistinctAboveDoubleIntegerPrecision() {
        val scores=listOf(9_007_199_254_740_993L,9_007_199_254_740_992L,-9_007_199_254_740_992L,-9_007_199_254_740_993L)
        val header=ReplayMatch.Header(UUID(72,2),1,2,MahjongVariant.TAIWAN,TaiwanGameState.Rules.of(TaiwanFixtures.pocket),
            16,true,players.map { it.name },emptyList(),listOf(1,2,3,4),scores)
        assertEquals(header,ReplayCodec.decode(ReplayCodec.encode(header),ReplayMatch.Header::class.java))
        assertThrows(IllegalArgumentException::class.java) {
            header.copy(finalRanks=listOf(1,1,3,4))
        }
    }
    @Test fun finalHandWithThreeBotsReplacesThePendingArchiveAndKeepsStandingsAndPermissions() {
        val seated = players.drop(1) + players.first()
        val human = seated[3].id
        val roster = seated.map { TableParticipant(it.id,it.name,it.bot,false,BotDifficulty.EASY,null,true) }
        val rules = TaiwanPreset.SOUTHERN_COMMON.rules()
        val start = TaiwanSession.start(UUID(72,1),roster,4,TaiwanWall.expected(rules),rules).save()
        val hands = mutableListOf<TaiwanReplayHand>()
        fun record(game: TaiwanGame, play: (Run) -> Unit) {
            val run = Run(game,hands.size+1,hands.lastOrNull()?.finalScores() ?: List(4) { 0L })
            play(run)
            hands += run.recorder.finish(run.game)
        }
        for (rotation in 0 until 15) {
            val dealer = rotation % 4
            val wind = Tile.EAST + rotation / 4
            val winner = (dealer + 1) % 4
            if (rotation == 2) {
                val caller = listOf(0,0,0,3,4,5,9,10,11,18,19,20,24,25,26,31)
                record(fixture(mapOf(dealer to listOf(0),3 to caller),tail=listOf(31),rules=rules,dealer=dealer)) { run ->
                    run.act(dealer,Type.DISCARD,0); run.act(3,Type.OPEN_KONG); run.pass(); run.act(3,Type.WIN)
                }
            } else {
                if (rotation == 3) {
                    record(fixture(mapOf(3 to wait+30),draws=listOf(32,32,32,30,33),rules=rules,dealer=3)) { run ->
                        run.act(3,Type.DISCARD,30); run.pass()
                        for (seat in 0..2) { run.act(seat,Type.DISCARD,32); run.pass() }
                        run.act(3,Type.READY_DISCARD,30); run.pass()
                        run.act(0,Type.DISCARD,33); run.act(3,Type.WIN); run.pass()
                    }
                }
                record(fixture(mapOf(dealer to listOf(33),winner to wait),rules=rules,dealer=dealer,roundWind=wind,
                    continuation=if (rotation == 3) 1 else 0)) { run ->
                    run.act(dealer,Type.DISCARD,33); run.act(winner,Type.WIN); run.pass()
                }
            }
        }
        val previous = start.replay().copy(payload=TaiwanReplay(start.rules(),hands))
        val last = fixture(mapOf(3 to listOf(33),0 to wait),rules=rules,dealer=3,roundWind=Tile.NORTH)
        val recorder = TaiwanReplayRecorder(hands.size+1,hands.last().finalScores(),last)
        val futureSeed = start.futureSeed() + (start.futureSeed() - start.room().seed()) * hands.size
        var room = TaiwanSession.restore(TaiwanSession.State(start.format(),start.room(),start.rules(),start.stock(),start.control(),
            start.clocks(),0,futureSeed,hands.map { it.finalState() },last.save(),previous,recorder.save(),listOf(previous),false))
        fun mount() = room.synchronizeSeats(mapOf(human to 3))
        mount()
        val view = room.view(human).game()
        val discard = view.actions().indexOfFirst { it.type() == Type.DISCARD && Tile.kind(it.tiles().single()) == 33 }
        assertTrue(room.act(human,room.tableId(),room.incarnation(),view.decision(),discard))
        room = TableSessionCodec.restore(TableSessionCodec.save(room)) as TaiwanSession; mount()
        repeat(TableSession.AUTO_ACTION_TICKS) { room.tick() }
        assertEquals(TableSession.Lifecycle.FINISHED,room.lifecycle())
        val archive=room.pendingReplays().single()
        assertEquals(previous.id,archive.id); assertEquals(hands.size+1,archive.handCount())
        assertTrue(archive.complete); assertEquals(room.scores(),archive.header().exactScores)
        assertEquals(room.scores().map { s -> 1+room.scores().count { it>s } },archive.header().finalRanks)
        assertEquals(3,archive.participants.count { it.bot }); assertTrue(archive.permits(human))
        assertFalse(archive.permits(players[1].id)); assertFalse(archive.permits(UUID.randomUUID()))
        val summary = MatchSummary.of(archive,human)
        assertEquals(3,summary.seat())
        assertEquals(archive.header().finalRanks[3],summary.rank())
        assertEquals(room.scores()[3],summary.finalPoints())
        assertNull(MatchSummary.of(archive,players[1].id))
        assertEquals(5,summary.wins())
        assertEquals(4,summary.dealIns())
        assertEquals(1,summary.calledHands())
        assertEquals(1,summary.patterns()["mchjong:taiwan/declared_ready"])
        ReplayCodec.validate(archive)
        room = TableSessionCodec.restore(TableSessionCodec.save(room)) as TaiwanSession; mount(); repeat(10) { room.tick() }
        assertEquals(listOf(archive),room.pendingReplays())
        room.acknowledgeReplay(archive.id); room = TableSessionCodec.restore(TableSessionCodec.save(room)) as TaiwanSession; room.clearMatch()
        assertTrue(room.pendingReplays().isEmpty())
    }
}
