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
                        score: TaiwanHandAnalyzer.Score?, flowers: TaiwanHandAnalyzer.FlowerScore?, flowerPayer: Int?): List<Transfer> {
            val transfers = mutableListOf<TaiwanSettlement.Transfer>()
            if (winner != null) {
                val ordinaryTai = if (flowers == null) score?.tai ?: 0 else minOf(score?.rawTai ?: 0, maxOf(0, flowers.tai - minOf(flowers.award.tai, flowers.tai)))
                val flowerTai = flowers?.let { minOf(it.award.tai, it.tai) } ?: 0
                for (payer in 0..3) if (payer != winner) {
                    val ordinaryPays = score != null && (flowers != null || supplier == null || supplier == payer)
                    val flowerPays = flowers != null && (flowerPayer == null || flowerPayer == payer)
                    if (!ordinaryPays && !flowerPays) continue
                    val tai = (if (ordinaryPays) ordinaryTai else 0) + (if (flowerPays) flowerTai else 0)
                    val dealerTai = if (payer == dealer || winner == dealer) rules.payment.dealerTai + continuation * rules.payment.repeatTai else 0
                    val amount = Math.addExact(rules.payment.base, Math.multiplyExact(rules.payment.perTai, (tai.toLong() + dealerTai)))
                    transfers += TaiwanSettlement.Transfer(payer, winner, rules.payment.base, tai, dealerTai, amount)
                }
            }
            return transfers
        }
    }
}
