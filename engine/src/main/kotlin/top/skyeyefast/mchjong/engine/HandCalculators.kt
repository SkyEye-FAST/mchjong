package top.skyeyefast.mchjong.engine

import java.util.Optional
import top.skyeyefast.hongkong.HongKongMahjong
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
        if (structural.any(Tile::isFlower) || indicators.any(Tile::isFlower)
            || input.flowers().any { !Tile.isFlower(it) } || tile != null && Tile.isFlower(tile) && !hongKongFlowerWin) {
            return CalculatorResult.Invalid("flower")
        }
        val occupied = structural + indicators + input.flowers() + input.norths() +
            if (hongKongFlowerWin) emptyList() else listOfNotNull(tile)
        val pool = setup.tiles.toHashSet()
        if (occupied.any { it !in pool }) return CalculatorResult.Invalid("tile")
        if (occupied.toSet().size != occupied.size) return CalculatorResult.Invalid("copies")
        if (input.doraIndicators().size > setup.maxDoraIndicators || input.uraIndicators().size > setup.maxUraIndicators ||
            input.uraIndicators().size > input.doraIndicators().size || input.norths().size > setup.maxNorths ||
            input.norths().any { Tile.isFlower(it) || Tile.kind(it) != Tile.NORTH }) return CalculatorResult.Invalid("bonuses")
        if (input.melds().any { !validMeld(it, owner, seats, setup) }) return CalculatorResult.Invalid("meld")
        if (hongKongFlowerWin) return scoreCalculatorWin(input, checkNotNull(tile), facts, seats).asWin()
        val void = listOf("characters", "circles", "bamboo").indexOf(facts["void_suit"])
        if (this == SICHUAN && (structural + listOfNotNull(tile)).any { Tile.kind(it) / 9 == void }) {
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
        val owned = structural.toHashSet()
        val kinds = when (this) {
            RIICHI -> RiichiHandAnalyzer.waits(input.concealed(), input.melds())
            MCR -> McrHandAnalyzer.waits(input.concealed(), input.melds(), owner)
            SICHUAN -> SichuanHandAnalyzer.waits(input.concealed(), input.melds(), void, input.rules() as SichuanRules)
            TAIWAN -> TaiwanHandAnalyzer.waits(input.concealed(), input.melds(), owner)
            HONG_KONG, ZUNG_JUNG -> byKind.filterValues { copies ->
                val candidate = copies.firstOrNull { it !in owned } ?: return@filterValues false
                val complete = input.concealed() + candidate
                if (this == HONG_KONG) HongKongMahjong.winningShapes(HongKongHandAnalyzer.hand(complete, input.melds())).isNotEmpty()
                else ZungJungHandAnalyzer.complete(complete, input.melds())
            }.keys
        }.filter { it in byKind }.sorted()
        if (tile != null) {
            if (Tile.kind(tile) !in kinds) return CalculatorResult.NotWinning()
            return CalculatorResult.Complete(scoreCalculatorWin(input, tile, facts, seats))
        }
        if (kinds.isEmpty()) return CalculatorResult.NotReady()
        val used = occupied.toHashSet()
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
        if (qualifies()) CalculatorResult.Complete(this) else CalculatorResult.NotWinning()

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
