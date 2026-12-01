package top.skyeyefast.mchjong.engine

/** MCR-only completed hands. */
@JvmRecord
data class McrReplay(val hands: List<McrReplayHand>) : ReplayPayload {
    init { require(hands.size <= 16 && hands.withIndex().all { (index, hand) -> hand.number == index + 1 }) }

    override fun handCount(): Int = hands.size
    override fun players(): Int = 4
    override fun headerRules(): Any? = null
    override fun validateCompletion(complete: Boolean) {
        require(!complete || hands.size == 16) { "Missing final replay standings" }
    }
    override fun finalStandings(): ReplayPayload.Standings = ReplayPayload.Standings.fromPoints(hands.last().finalPoints())

    override fun append(hand: ReplayPayload.Hand): McrReplay =
        copy(hands = java.util.List.copyOf(hands + (hand as McrReplayHand)))
}
