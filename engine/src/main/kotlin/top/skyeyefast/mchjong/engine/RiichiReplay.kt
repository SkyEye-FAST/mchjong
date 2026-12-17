package top.skyeyefast.mchjong.engine

/** Riichi-only rules and completed hand records. */
@JvmRecord
data class RiichiReplay(val rules: RiichiRules, val initialDealer: Int, val redFives: RedFives, val hands: List<ReplayHand>) : ReplayPayload {
    init {
        require(rules.allows(redFives) && initialDealer in 0 until rules.players() && hands.size <= 1024)
        require(hands.all { it.initialHands.size == rules.players() })
        require(hands.all { hand ->
            val stakes = hand.washizu
            stakes == null || rules.preset() == RiichiPreset.WASHIZU &&
                stakes.totalHanchan() == rules.washizuHanchan() &&
                stakes.challengerInitial() == rules.washizuChallengerStake() &&
                stakes.defenderInitial() == rules.washizuDefenderStake()
        }) { "Replay stakes do not match the rules" }
    }

    override fun handCount(): Int = hands.size
    override fun players(): Int = rules.players()
    override fun headerRules(): RiichiRules = rules
    override fun validateCompletion(complete: Boolean) {
        require(!complete || hands.last().let { it.finalScores.size == players() && it.finalRanks.size == players() }) {
            "Missing final replay standings"
        }
    }
    override fun finalStandings(): ReplayPayload.Standings =
        hands.last().let { ReplayPayload.Standings(it.finalScores, it.finalRanks, emptyList()) }

    override fun append(hand: ReplayPayload.Hand): RiichiReplay =
        copy(hands = java.util.List.copyOf(hands + (hand as ReplayHand)))
}
