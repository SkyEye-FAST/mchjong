package top.skyeyefast.mchjong.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Random

class RiichiHandAnalyzerTest {
    // Washizu mahjong bots use the allocation-free wait search thousands of times per decision.
    @Test
    fun waitsMaskMatchesLibraryWaits() {
        val random = Random(20261216)
        repeat(4000) { round ->
            val hand = if (round % 4 == 0) (0 until 136).shuffled(random).take(13) else tenpaiHand(random)
            val counts = IntArray(34)
            hand.forEach { counts[Tile.kind(it)]++ }
            var expected = 0L
            RiichiHandAnalyzer.waits(hand, listOf()).forEach { expected = expected or (1L shl it) }
            assertEquals(expected, RiichiHandAnalyzer.waitsMask(counts, hand.size, IntArray(34)), hand.map { Tile.notation(Tile.kind(it)) }.toString())
        }
    }

    private fun tenpaiHand(random: Random): List<Int> {
        while (true) {
            val counts = IntArray(34)
            val groups = 4 - random.nextInt(4)
            if (groups == 4 && random.nextInt(6) == 0) {
                (0 until 34).shuffled(random).take(7).forEach { counts[it] = 2 }
            } else {
                repeat(groups) {
                    if (random.nextInt(3) == 0) {
                        counts[random.nextInt(34)] += 3
                    } else {
                        val start = random.nextInt(3) * 9 + random.nextInt(7)
                        for (kind in start..start + 2) counts[kind]++
                    }
                }
                counts[random.nextInt(34)] += 2
            }
            if (counts.any { it > 4 }) continue
            val tiles = counts.indices.flatMap { kind -> List(counts[kind]) { Tile.id(kind, it, false) } }.toMutableList()
            tiles.removeAt(random.nextInt(tiles.size))
            return tiles
        }
    }
}
