package top.skyeyefast.mchjong.engine

import java.util.Optional
import top.skyeyefast.mchjong.engine.HandCalculator.FixedRules
import top.skyeyefast.mchjong.engine.HandCalculator.Preset

object HandCalculators {
    private val calculators: List<HandCalculator> = java.util.List.copyOf(BuiltInCalculator.entries)

    @JvmStatic fun all(): List<HandCalculator> = calculators
    @JvmStatic fun get(variant: MahjongVariant): Optional<HandCalculator> =
        Optional.ofNullable(calculators.firstOrNull { it.variant() == variant })
}

private enum class BuiltInCalculator(private val identity: MahjongVariant) : HandCalculator {
    RIICHI(MahjongVariant.RIICHI),
    MCR(MahjongVariant.MCR),
    SICHUAN(MahjongVariant.SICHUAN),
    TAIWAN(MahjongVariant.TAIWAN),
    HONG_KONG(HongKongDefinition.HONG_KONG),
    ZUNG_JUNG(ZungJungDefinition.ZUNG_JUNG);

    override fun variant(): MahjongVariant = identity

    override fun presets(): List<Preset> = java.util.List.copyOf(when (this) {
        RIICHI -> RiichiPreset.entries.map { Preset(it.calculatorId(), it.translationKey(), it.config()) }
        MCR -> listOf(Preset("standard", "variant.mchjong.mcr", FixedRules.MCR))
        SICHUAN -> SichuanPreset.entries.map { Preset(it.calculatorId(), it.translationKey(), it.config()) }
        TAIWAN -> TaiwanPreset.entries.map { Preset(it.calculatorId(), "taiwan.mchjong.preset." + it.calculatorId(), it.rules()) }
        HONG_KONG -> listOf(Preset("with_flowers", "calculator.mchjong.preset.with_flowers", HongKongRules(true)),
            Preset("without_flowers", "calculator.mchjong.preset.without_flowers", HongKongRules(false)))
        ZUNG_JUNG -> listOf(Preset("standard", "variant.mchjong.zung_jung", FixedRules.ZUNG_JUNG))
    })

    private fun accepts(rules: Any): Boolean = when (this) {
        RIICHI -> rules is RiichiRules
        MCR -> rules == FixedRules.MCR
        SICHUAN -> rules is SichuanRules
        TAIWAN -> rules is TaiwanRules
        HONG_KONG -> rules is HongKongRules
        ZUNG_JUNG -> rules == FixedRules.ZUNG_JUNG
    }

    override fun setup(rules: Any): CalculatorSetup {
        require(accepts(rules))
        return calculatorSetup(identity, rules)
    }

    override fun evaluate(input: CalculatorInput): CalculatorResult {
        if (input.variant() != identity || !accepts(input.rules())) return CalculatorResult.Invalid("rules")
        val setup = setup(input.rules())
        val facts = setup.constrain(input.situation(), input.melds()).values
        val owner = facts.wind("seat_wind")
        val seats = (input.rules() as? RiichiRules)?.players() ?: 4
        val size = input.concealed().size + 3L * input.melds().size
        if (size > setup.handSize) return CalculatorResult.Invalid("hand_size")
        val tile = input.winningTile()
        val hongKongFlowerWin = this == HONG_KONG && tile != null && tile in input.flowers() && facts["method"] == "self_draw"
        val structural = input.concealed() + input.melds().flatMap(Meld::tiles)
        val indicators = input.doraIndicators() + input.uraIndicators()
        if (structural.any(Tile::isFlower) || indicators.any(Tile::isFlower) || input.seen().any(Tile::isFlower)
            || input.flowers().any { !Tile.isFlower(it) } || tile != null && Tile.isFlower(tile) && !hongKongFlowerWin) {
            return CalculatorResult.Invalid("flower")
        }
        val occupied = structural + indicators + input.flowers() + input.norths() +
            if (hongKongFlowerWin) emptyList() else listOfNotNull(tile)
        val allTiles = occupied + input.seen()
        val pool = setup.tiles.toHashSet()
        if (allTiles.any { it !in pool }) return CalculatorResult.Invalid("tile")
        if (allTiles.toSet().size != allTiles.size) return CalculatorResult.Invalid("copies")
        if (input.doraIndicators().size > setup.maxDoraIndicators || input.uraIndicators().size > setup.maxUraIndicators ||
            input.uraIndicators().size > input.doraIndicators().size || input.norths().size > setup.maxNorths ||
            input.norths().any { Tile.isFlower(it) || Tile.kind(it) != Tile.NORTH }) return CalculatorResult.Invalid("bonuses")
        if (input.melds().any { !validMeld(it, owner, seats, setup) }) return CalculatorResult.Invalid("meld")
        if (hongKongFlowerWin) return scoreCalculatorWin(input, checkNotNull(tile), facts, seats).asWin()
        val void = listOf("characters", "circles", "bamboo").indexOf(facts["void_suit"])
        if (this == SICHUAN && input.melds().flatMap(Meld::tiles).any { Tile.kind(it) / 9 == void }) {
            return CalculatorResult.Invalid("void_suit")
        }
        if (size < setup.handSize) return CalculatorResult.Incomplete()
        val flowerEvent = facts["flower_event"]
        if (flowerEvent != null && flowerEvent != "none") {
            val requiredFlowers = if (flowerEvent.startsWith("eight_")) 8 else 7
            if (input.flowers().size != requiredFlowers) return CalculatorResult.Invalid("flower_event")
            val replacement = flowerEvent in setOf("eight_after_replacement", "seven_after_replacement")
            if (replacement && tile == null) return CalculatorResult.Incomplete()
            if (!replacement && tile != null) return CalculatorResult.Invalid("flower_event")
            return scoreCalculatorWin(input, tile ?: Tile.ABSENT, facts, seats).asWin()
        }

        val byKind = setup.tiles.filterNot(Tile::isFlower).groupBy(Tile::kind)
        val used = allTiles.toHashSet()
        fun remainingOf(kind: Int): Int = byKind.getValue(kind).count { it !in used }
        fun effectiveList(kinds: Iterable<Int>): List<CalculatorResult.Effective> =
            kinds.filter { it in byKind }.distinct().sorted().map { CalculatorResult.Effective(it, remainingOf(it)) }
        fun waitsFor(concealed: List<Int>): List<Int> = when (this) {
            RIICHI -> RiichiHandAnalyzer.waits(concealed, input.melds())
            MCR -> McrHandAnalyzer.waits(concealed, input.melds(), owner)
            SICHUAN -> SichuanHandAnalyzer.waits(concealed, input.melds(), void, input.rules() as SichuanRules)
            TAIWAN -> TaiwanHandAnalyzer.waits(concealed, input.melds(), owner)
            HONG_KONG -> HongKongHandAnalyzer.waits(concealed, input.melds())
            ZUNG_JUNG -> byKind.filterValues { copies ->
                val owned = (concealed + input.melds().flatMap(Meld::tiles)).toHashSet()
                val candidate = copies.firstOrNull { it !in owned } ?: return@filterValues false
                ZungJungHandAnalyzer.complete(concealed + candidate, input.melds())
            }.keys
        }.filter { it in byKind }.sorted()
        fun progressFor(concealed: List<Int>): Pair<Int, List<CalculatorResult.Effective>> {
            val ownedCounts = IntArray(34)
            for (t in concealed) ownedCounts[Tile.kind(t)]++
            for (m in input.melds()) for (t in m.tiles()) ownedCounts[Tile.kind(t)]++
            val (rawShanten, rawEffective) = when (this) {
                RIICHI -> RiichiHandAnalyzer.handEfficiency(concealed, input.melds(), false).let { it.shanten to it.improving }
                MCR -> McrHandAnalyzer.progress(concealed, input.melds(), owner)
                SICHUAN -> SichuanHandAnalyzer.progress(concealed, input.melds(), void)
                TAIWAN -> TaiwanHandAnalyzer.analyze(concealed, input.melds(), owner, emptyList()).let { analysis ->
                    analysis.shanten to analysis.effectiveTiles.map { it.kind }
                }
                HONG_KONG -> HongKongHandAnalyzer.progress(concealed, input.melds())
                ZUNG_JUNG -> ZungJungHandAnalyzer.progress(concealed, input.melds())
            }
            val filtered = rawEffective.filter { it in byKind && ownedCounts[it] < 4 }
            val shanten = if (rawShanten == 0 && filtered.isEmpty()) 1 else rawShanten
            return shanten to effectiveList(filtered)
        }

        val owned = structural.toHashSet()
        val kinds = waitsFor(input.concealed())
        if (tile != null) {
            if (Tile.kind(tile) in kinds) {
                if (this == SICHUAN && Tile.kind(tile) / 9 == void) return CalculatorResult.Invalid("void_suit")
                return CalculatorResult.Complete(scoreCalculatorWin(input, tile, facts, seats))
            }
            val complete = input.concealed() + tile
            val voidTiles = if (this == SICHUAN) complete.filter { Tile.kind(it) / 9 == void } else emptyList()
            val discards = voidTiles.ifEmpty { complete }.groupBy(Tile::kind).values.map { group ->
                val discardTile = group.minBy { if (Tile.red(it)) 1 else 0 }
                val after = complete - discardTile
                val (shanten, effective) = progressFor(after)
                CalculatorResult.Discard(Tile.kind(discardTile), shanten, effective)
            }.sortedWith(
                compareBy<CalculatorResult.Discard> { it.shanten() }
                    .thenByDescending { it.effective().sumOf(CalculatorResult.Effective::remaining) }
                    .thenBy { it.kind() }
            )
            return CalculatorResult.NotWinning(discards)
        }
        if (kinds.isEmpty()) {
            val (shanten, effective) = progressFor(input.concealed())
            return CalculatorResult.NotReady(shanten, effective)
        }
        return CalculatorResult.Ready(kinds.map { kind ->
            val copies = byKind.getValue(kind)
            val available = copies.filterNot { it in used }
            val candidate = available.firstOrNull { !Tile.red(it) } ?: available.firstOrNull()
                ?: copies.first { it !in owned }
            fun score(method: String): CalculatorScore? {
                val chosen = facts.getValue("method")
                val target = if (method == "discard" && chosen != "self_draw") chosen else method
                val constrained = if (chosen == target) facts
                    else setup.constrain(input.situation() + ("method" to target), input.melds()).values
                if (chosen != target && facts.any { (key, value) ->
                        key in methodFacts && value != constrained[key] && value !in ordinaryValues
                    }) return null
                return scoreCalculatorWin(input, candidate, constrained, seats).takeIf { it.qualifies() }
            }
            CalculatorResult.Wait(kind, available.size, score("discard"), score("self_draw"))
        })
    }

    private fun CalculatorScore.asWin(): CalculatorResult =
        if (qualifies()) CalculatorResult.Complete(this) else CalculatorResult.NotWinning(emptyList())

    private fun validMeld(meld: Meld, owner: Int, seats: Int, setup: CalculatorSetup): Boolean {
        if (meld.type() !in setup.meldTypes || meld.tiles().size != when (meld.type()) {
                Meld.Type.SEQUENCE, Meld.Type.TRIPLET -> 3
                else -> 4
            }) return false
        val kinds = meld.tiles().map(Tile::kind).sorted()
        if (meld.type() == Meld.Type.SEQUENCE) {
            if (kinds[0] >= 27 || kinds[0] / 9 != kinds[2] / 9 || kinds[1] != kinds[0] + 1 ||
                kinds[2] != kinds[0] + 2 || meld.fromSeat() != (owner + seats - 1) % seats) return false
        } else if (kinds.any { it != kinds[0] }) return false
        return if (meld.closed()) meld.fromSeat() == owner && meld.calledTile() == Tile.ABSENT
        else meld.fromSeat() in 0..<seats && meld.fromSeat() != owner && meld.calledTile() in meld.tiles()
    }

    companion object {
        private val methodFacts = setOf("method", "kong_win", "rinshan", "haitei", "houtei", "chankan",
            "first_turn_draw", "renhou", "riichi_discard", "after_kong_discard", "after_kong", "shoot_after_kong",
            "draw_origin", "opening", "last_draw", "last_discard", "consecutive_kongs", "kong_replacement")
        private val ordinaryValues = setOf("none", "false", "0", "ordinary", "self_draw", "discard")
    }
}
