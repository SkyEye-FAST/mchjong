package top.skyeyefast.mchjong.engine

/** One hand, balanced transfers and inputs for the next hand; no balances or session lifecycle. */
class TaiwanSettlement internal constructor(
    val winner: Int?, val supplier: Int?, val score: TaiwanHandAnalyzer.Score?,
    val flowerScore: TaiwanHandAnalyzer.FlowerScore?, transfers: List<Transfer>,
    val nextDealer: Int, val nextContinuation: Int,
) {
    @JvmRecord data class Transfer(val from: Int, val to: Int, val base: Long, val handTai: Int, val dealerTai: Int, val amount: Long) {
        init { require(from in 0..3 && to in 0..3 && from != to && base in 0..1_000_000 && handTai in 0..1_000_000 && dealerTai >= 0 && amount >= base) }
    }
    val transfers: List<Transfer> = java.util.List.copyOf(transfers)
    val deltas: List<Long> = paymentDeltas(this.transfers)

    internal companion object {
        fun paymentDeltas(transfers: List<Transfer>): List<Long> = java.util.List.copyOf(List(4) { seat ->
            transfers.sumOf { if (it.to == seat) it.amount else if (it.from == seat) -it.amount else 0L }
        })

        fun winPayments(rules: TaiwanRules, dealer: Int, continuation: Int, winner: Int?, supplier: Int?,
                        score: TaiwanHandAnalyzer.Score?, flowers: TaiwanHandAnalyzer.FlowerScore? = null): List<Transfer> =
            winPayments(rules, dealer, continuation, winner, supplier, score?.rawTai, flowers?.award?.tai)

        /**
         * The flower award takes priority under the cap. Its sole payer, if any, is the supplier.
         * A winning replacement hand charges everyone a base even when the flowers exhaust the cap.
         */
        fun winPayments(rules: TaiwanRules, dealer: Int, continuation: Int, winner: Int?, supplier: Int?,
                        handTai: Int?, awardTai: Int? = null): List<Transfer> = buildList {
            if (winner == null) return@buildList
            val cap = rules.taiLimit ?: Int.MAX_VALUE
            val flowerTai = awardTai?.coerceAtMost(cap)
            val ordinaryTai = handTai?.coerceAtMost(cap - (flowerTai ?: 0))
            for (payer in 0..3) if (payer != winner) {
                val ordinary = ordinaryTai.takeIf { flowerTai != null || supplier == null || supplier == payer }
                val flower = flowerTai.takeIf { supplier == null || supplier == payer }
                if (ordinary == null && flower == null) continue
                val tai = (ordinary ?: 0) + (flower ?: 0)
                val dealerTai = if (payer == dealer || winner == dealer) rules.payment.dealerTai + continuation * rules.payment.repeatTai else 0
                val amount = Math.addExact(rules.payment.base, Math.multiplyExact(rules.payment.perTai, (tai.toLong() + dealerTai)))
                add(Transfer(payer, winner, rules.payment.base, tai, dealerTai, amount))
            }
        }
    }
}
