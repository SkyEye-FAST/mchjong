package top.skyeyefast.mchjong.engine

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID
import top.skyeyefast.mchjong.engine.TaiwanAction.Type
import top.skyeyefast.mchjong.engine.TaiwanFixtures.act
import top.skyeyefast.mchjong.engine.TaiwanFixtures.fixture
import top.skyeyefast.mchjong.engine.TaiwanFixtures.pass
import top.skyeyefast.mchjong.engine.TaiwanFixtures.wait

class TaiwanSessionTest {
    private val roster=List(4) { TableParticipant(UUID(0,it+1L),"Player $it") }
    private fun mount(session: TaiwanSession) = session.synchronizeSeats(roster.mapIndexed { s,p -> p.id() to s }.toMap())
    private fun session(game: TaiwanGame, completed: List<TaiwanGameState> = emptyList()): TaiwanSession {
        val initial=TaiwanSession.start(UUID.randomUUID(),roster,81,TaiwanWall.expected(game.rules),game.rules)
        val s=initial.save()
        val futureSeed = s.futureSeed() + (s.futureSeed() - s.room().seed()) * completed.size
        return TaiwanSession.restore(TaiwanSession.State(s.format(),s.room(),s.rules(),s.stock(),s.control(),s.clocks(),
            0,futureSeed,completed,game.save(),null,null,emptyList(),false)).also { mount(it) }
    }
    private fun restore(session: TaiwanSession): TaiwanSession = (TableSessionCodec.restore(TableSessionCodec.save(session)) as TaiwanSession).also {
        assertEquals(session.scores(),it.scores()); assertNotEquals(session.incarnation(),it.incarnation())
        assertEquals(it.game().phase != TaiwanGame.Phase.FINISHED, it.paused())
        mount(it)
    }
    private fun submit(session: TaiwanSession, seat: Int, type: Type, kind: Int?=null) {
        val v=session.view(roster[seat].id()).game()
        val index=v.actions().indexOfFirst { it.type()==type && (kind==null || it.tiles().any { t -> Tile.kind(t)==kind }) }
        assertTrue(index>=0,"Missing $type/$kind")
        assertTrue(session.act(roster[seat].id(),session.tableId(),session.incarnation(),v.decision(),index))
    }
    @Test fun lockingCustomRulesPreservesTheTileSetOfEachLobby() {
        for (preset in TaiwanPreset.entries) {
            val rules = preset.rules()
            val custom = TaiwanRules(rules.name, rules.values, rules.exclusions, rules.sources, rules.flowers,
                rules.flowerSets, rules.pinfu, rules.replacements, 17, rules.reserve, rules.payment)
            val room = TaiwanSession(UUID.randomUUID(), 24, custom)
            room.configureEquipment(false, TaiwanWall.expected(rules))
            room.configureWorld(WorldPolicy(true, false, true, 5000, true, true, true, false, null))
            assertEquals(TaiwanGameState.Rules.of(rules), room.roomSettings().rules())
            assertTrue(room.equipped())
        }
    }

    @Test fun humanRoomUsesBothStocksAndRegisteredVariantDispatch() {
        for (preset in TaiwanPreset.entries) {
            val rules=preset.rules(); val room=TaiwanSession(UUID.randomUUID(),24,rules)
            roster.forEachIndexed { seat,p -> assertTrue(room.join(p.id(),p.name(),seat)) }
            assertTrue(room.configureEquipment(false,TaiwanWall.expected(rules)))
            assertEquals(MahjongVariant.TAIWAN,room.variant()); assertTrue(room.view(roster[0].id()).equipped())
            val lobby=(TableSessionCodec.restore(TableSessionCodec.save(room)) as TaiwanSession)
            mount(lobby)
            val actions=lobby.roomActions(roster[0].id())
            val begin=actions.indexOfFirst { it.type()==RoomAction.Type.BEGIN_SEATING }
            assertTrue(lobby.actRoom(roster[0].id(),lobby.tableId(),lobby.incarnation(),lobby.decision(),begin))
            // Seat assignment can permute the humans, so remount each authenticated identity.
            lobby.synchronizeSeats(lobby.participants().mapIndexed { s,p -> p.id() to s }.toMap())
            for (p in lobby.participants()) {
                val ready=lobby.roomActions(p.id()).indexOfFirst { it.type()==RoomAction.Type.READY }
                assertTrue(lobby.actRoom(p.id(),lobby.tableId(),lobby.incarnation(),lobby.decision(),ready))
            }
            assertEquals(TableSession.Lifecycle.PLAYING,lobby.lifecycle())
            assertEquals(if (preset==TaiwanPreset.POCKET_COMMON) 144 else 136,lobby.game().wall.physicalSlots().size)
            val view=lobby.view(lobby.participants()[0].id())
            assertEquals(view,TaiwanCodec.decodeSessionView(TaiwanCodec.encodeSessionView(view)))
        }
    }
    @Test fun reactionClocksAndViewsRevealOnlyTheRecipientsOwnResponse() {
        var session=session(fixture(mapOf(0 to listOf(33),1 to wait,2 to wait)))
        submit(session,0,Type.DISCARD,33)
        val before=JsonParser.parseString(TaiwanCodec.encodeSessionView(session.view(UUID.randomUUID()))).asJsonObject
        submit(session,2,Type.WIN)
        val after=JsonParser.parseString(TaiwanCodec.encodeSessionView(session.view(UUID.randomUUID()))).asJsonObject
        before.remove("revision"); after.remove("revision"); before.getAsJsonObject("game").remove("revision"); after.getAsJsonObject("game").remove("revision")
        assertEquals(before,after)
        assertNull(session.view(UUID.randomUUID()).clock())
        val clocks=session.save().clocks()
        session.tick()
        assertEquals(clocks[2],session.save().clocks()[2])
        assertEquals(clocks[1].moveTicks()-1,session.save().clocks()[1].moveTicks())
        session=restore(session)
        assertTrue(session.view(roster[2].id()).game().responded())
        submit(session,1,Type.WIN); submit(session,3,Type.PASS)
        assertEquals(1,session.game().settlement!!.winner)
    }
    @Test fun seatedPreferencesRespondToReactionsAfterTheDelay() {
        val session=session(fixture(mapOf(0 to listOf(33),1 to wait,2 to wait)))
        submit(session,0,Type.DISCARD,33)
        fun enable(seat: Int, option: MatchAutomation.Option) = assertTrue(session.configureAutomation(
            roster[seat].id(),session.tableId(),session.incarnation(),session.view(roster[seat].id()).game().decision(),option,true))
        enable(2,MatchAutomation.Option.WIN); enable(3,MatchAutomation.Option.NO_CALLS)
        repeat(TableSession.AUTO_ACTION_TICKS-1) { session.tick() }
        assertFalse(session.view(roster[2].id()).game().responded())
        session.tick()
        assertTrue(session.view(roster[2].id()).game().responded())
        assertTrue(session.view(roster[3].id()).game().responded())
        assertFalse(session.view(roster[1].id()).game().responded())
    }
    @Test fun pauseRestorationAndExitVotesPreserveAllClockAllowances() {
        var session=session(fixture())
        session.tick()
        val clocks=session.save().clocks(); val age=session.save().age()
        session.synchronizeSeats(emptyMap<UUID,Int>(),roster.map { it.id() }.toSet())
        repeat(15) { session.tick() }
        assertTrue(session.paused()); assertEquals(clocks,session.save().clocks()); assertEquals(age,session.save().age())
        val oldIncarnation=session.incarnation(); val oldToken=session.game().decision
        session=restore(session)
        assertFalse(session.act(roster[0].id(),session.tableId(),oldIncarnation,oldToken,0))
        assertEquals(clocks,session.save().clocks())
        for (p in roster) session.unseat(p.id())
        val leave=session.view(roster.last().id())
        assertTrue(leave.leaveDecision()); assertEquals(-1,leave.recipient()); assertTrue(leave.game().seats().all { it.concealed().isEmpty() })
        assertEquals(leave,TaiwanCodec.decodeSessionView(TaiwanCodec.encodeSessionView(leave)))
        assertFalse(session.view(UUID.randomUUID()).leaveDecision())
        session=restore(session)
        assertTrue(session.requestExit(roster[0].id()))
        val withVote=restore(session)
        repeat(10) { withVote.tick() }
        assertEquals(clocks,withVote.save().clocks())
        assertTrue(withVote.answerExit(roster[1].id(),withVote.save().room().exitVote().id(),false))
        withVote.tick(); assertEquals(clocks[0].moveTicks()-1,withVote.save().clocks()[0].moveTicks())
    }
    @Test fun drawRetainsDealerAndPartialAcknowledgementsResumeWithoutPayingTwice() {
        val game=fixture()
        while (game.phase!=TaiwanGame.Phase.FINISHED) if (game.phase==TaiwanGame.Phase.REACTION) pass(game) else act(game,game.turn,Type.DISCARD)
        var session=session(game)
        val token=session.game().decision
        assertTrue(session.confirmNextHand(roster[0].id(),session.tableId(),session.incarnation(),token))
        assertFalse(session.confirmNextHand(roster[0].id(),session.tableId(),session.incarnation(),token))
        repeat(31) { session.tick() }
        session=restore(session)
        assertEquals(1,session.save().room().settlement().skipped())
        assertEquals(SettlementTiming.POINTS_TICKS - 31,session.save().room().settlement().ticks())
        for (seat in 1..3) assertTrue(session.confirmNextHand(roster[seat].id(),session.tableId(),session.incarnation(),session.game().decision))
        assertEquals(0,session.game().opening.dealer); assertEquals(1,session.game().continuation); assertEquals(Tile.EAST,session.game().roundWind)
        assertEquals(2,session.view(roster[0].id()).handNumber()); assertEquals(listOf(0L,0L,0L,0L),session.scores())
        assertTrue(session.game().decision>token)
        restore(session)
    }
    @Test fun settlementContinuesForAbsentPlayersAndTimeoutNeverClaimsAWin() {
        val game=fixture(mapOf(0 to listOf(33),1 to wait))
        act(game,0,Type.DISCARD,33); act(game,1,Type.WIN); pass(game)
        var room=session(game)
        val scores=room.scores(); val token=room.game().decision
        room.synchronizeSeats(emptyMap<UUID,Int>())
        room.tick()
        assertEquals(SettlementTiming.POINTS_TICKS,room.roomView(null).settlement().ticks())
        repeat(SettlementTiming.POINTS_TICKS - 1) { room.tick() }
        assertEquals(1,room.view(roster[0].id()).handNumber())
        room=restore(room); room.tick()
        assertEquals(2,room.view(roster[0].id()).handNumber()); assertEquals(scores,room.scores())
        assertEquals(1,room.game().opening.dealer); assertEquals(0,room.game().continuation)
        assertTrue(room.game().decision>token)
        val nextView = TaiwanCodec.decodeSessionView(TaiwanCodec.encodeSessionView(room.view(roster[0].id())))
        assertEquals(scores, nextView.scores())
        assertEquals(scores.drop(1) + scores.first(), CalculatorImports.points(nextView))
        assertNull(CalculatorImports.points(room.view(UUID.randomUUID())))

        val waiting=session(fixture(mapOf(0 to listOf(33),1 to wait)))
        submit(waiting,0,Type.DISCARD,33)
        val saved=waiting.save()
        val timed=TaiwanSession.restore(TaiwanSession.State(saved.format(),saved.room(),saved.rules(),saved.stock(),TimeControl(0,1),
            List(4) { TimeControl.Clock(20,0,false) },saved.age(),saved.futureSeed(),saved.completed(),saved.game(),saved.replay(),saved.recorder(),saved.archiveQueue(),false))
        mount(timed); repeat(20) { timed.tick() }
        assertEquals(TaiwanGame.Phase.TURN,timed.game().phase); assertNull(timed.game().settlement)
        assertTrue(timed.game().player(1).passedWin)
    }

    private fun advance(session: TaiwanSession) {
        val token = session.game().decision
        for (p in roster) assertTrue(session.acknowledgeSettlement(p.id(),session.tableId(),session.incarnation(),token))
        for (p in roster) assertTrue(session.confirmNextHand(p.id(),session.tableId(),session.incarnation(),token))
    }

    @Test fun bothPresetsRotateFourRoundsAndRetainTheFinalDealerAfterAWin() {
        for (preset in TaiwanPreset.entries) {
            val rules = preset.rules()
            val completed = mutableListOf<TaiwanGameState>()
            val totals = MutableList(4) { 0L }
            fun record(room: TaiwanSession) {
                val hand = room.game().save()
                completed += hand
                for (seat in 0..3) totals[seat] += hand.settlement().deltas()[seat]
                assertEquals(totals, room.scores())
            }
            for (rotation in 0..15) {
                val dealer = rotation % 4
                val wind = Tile.EAST + rotation / 4
                val winner = (dealer + 1) % 4
                if (rotation == 15) {
                    val repeat = session(fixture(mapOf(dealer to wait + 33),rules=rules,dealer=dealer,roundWind=wind),completed)
                    submit(repeat,dealer,Type.WIN)
                    record(repeat)
                    assertFalse(repeat.matchEnded())
                    assertEquals(TableSession.Lifecycle.PLAYING,repeat.lifecycle())
                    val restored = restore(repeat)
                    advance(restored)
                    assertEquals(dealer,restored.game().opening.dealer)
                    assertEquals(wind,restored.game().roundWind)
                    assertEquals(1,restored.game().continuation)
                }
                val hand = fixture(mapOf(dealer to listOf(33),winner to wait),rules=rules,dealer=dealer,
                    roundWind=wind,continuation=if (rotation == 15) 1 else 0)
                val room = session(hand,completed)
                submit(room,dealer,Type.DISCARD,33)
                submit(room,winner,Type.WIN)
                for (decision in room.game().decisions().toList()) submit(room,decision.seat,Type.PASS)
                record(room)
                assertEquals(rotation == 15,room.matchEnded())
                if (rotation < 15) {
                    advance(room)
                    assertEquals(winner,room.game().opening.dealer)
                    assertEquals(Tile.EAST + (rotation + 1) / 4,room.game().roundWind)
                    assertEquals(0,room.game().continuation)
                    assertEquals(totals,room.scores())
                } else {
                    assertEquals(TableSession.Lifecycle.FINISHED,room.lifecycle())
                    val restored = restore(room)
                    assertEquals(totals,restored.scores())
                    assertFalse(restored.confirmNextHand(roster[0].id(),restored.tableId(),restored.incarnation(),restored.game().decision))
                    assertTrue(restored.view(null).game().seats().all { it.concealed().isEmpty() })
                }
            }
        }
    }
    @Test fun malformedSessionChainAndViewCannotCrossTheSaveBoundary() {
        val session=session(fixture())
        val data=JsonParser.parseString(TableSessionCodec.save(session)).asJsonObject
        data.getAsJsonObject("state").getAsJsonObject("game").addProperty("roundWind",Tile.SOUTH)
        assertThrows(IllegalArgumentException::class.java) { TableSessionCodec.restore(data.toString()) }
        assertThrows(IllegalArgumentException::class.java) { TaiwanCodec.decodeSessionView(TableSessionCodec.save(session)) }
        assertThrows(IllegalArgumentException::class.java) { TableSessionCodec.restore(TaiwanCodec.encodeSessionView(session.view(roster[0].id()))) }
    }
    @Test fun extremeTaiwaneseScoresSaturatePaymentBalanceInsteadOfOverflowing() {
        val base = TaiwanPreset.SOUTHERN_COMMON.rules()
        val extremeValues = base.values.mapValues { 1000 }
        val extreme = TaiwanRules(
            base.name, extremeValues, base.exclusions, base.sources,
            base.flowers, base.flowerSets, base.pinfu, base.replacements,
            null, base.reserve, TaiwanRules.Payment(1_000_000, 1_000_000, 1000, 1000), base.yakuSelection
        )
        val allHonors = listOf(27, 27, 27, 28, 28, 28, 29, 29, 29, 31, 31, 31, 32, 32, 32, 33, 33)
        val room = session(fixture(mapOf(0 to allHonors), rules = extreme, dealer = 0, continuation = 0))
        submit(room, 0, Type.WIN)
        assertTrue(room.scores()[0] > Int.MAX_VALUE)
        assertTrue(room.scores()[1] < Int.MIN_VALUE)
        assertEquals(Int.MAX_VALUE, room.paymentBalance(0))
        assertEquals(Int.MIN_VALUE, room.paymentBalance(1))
    }
}
