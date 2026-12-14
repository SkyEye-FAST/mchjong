package top.skyeyefast.mchjong.engine

import java.util.Locale

class CalculatorSetup internal constructor(
    private val variant: MahjongVariant,
    private val rules: Any,
    tiles: List<Int>,
    @get:JvmName("handSize") val handSize: Int,
    meldTypes: Set<Meld.Type>,
    @get:JvmName("flowersAsTiles") val flowersAsTiles: Boolean,
    @get:JvmName("maxDoraIndicators") val maxDoraIndicators: Int,
    @get:JvmName("maxUraIndicators") val maxUraIndicators: Int,
    @get:JvmName("maxNorths") val maxNorths: Int,
    fields: List<CalculatorField>,
) {
    @get:JvmName("tiles") val tiles: List<Int> = java.util.List.copyOf(tiles)
    @get:JvmName("meldTypes") val meldTypes: Set<Meld.Type> = java.util.Set.copyOf(meldTypes)
    @get:JvmName("fields") val fields: List<CalculatorField> = java.util.List.copyOf(fields)

    class Constrained internal constructor(values: Map<String, String>, inapplicable: Set<String>) {
        @get:JvmName("values") val values: Map<String, String> = java.util.Map.copyOf(values)
        @get:JvmName("inapplicable") val inapplicable: Set<String> = java.util.Set.copyOf(inapplicable)
    }

    @JvmOverloads
    fun constrain(situation: Map<String, String>, melds: List<Meld>? = null): Constrained {
        val values = fields.associate { it.id() to it.normalize(situation[it.id()]) }.toMutableMap()
        val inactive = mutableSetOf<String>()
        fun disable(id: String, replacement: String? = null) {
            val field = fields.firstOrNull { it.id() == id } ?: return
            values[id] = replacement ?: field.defaultValue()
            inactive += id
        }
        val method = values.getValue("method")
        val self = method == "self_draw"
        val discard = method == "discard"
        val winner = values.wind("seat_wind")
        if (self) disable("discarder", "none")
        else if (values.wind("discarder") == winner || values.wind("discarder") == -1) {
            values["discarder"] = winds[(winner + 1) % (if (rules is RiichiRules) rules.players() else 4)]
        }
        when (variant) {
            MahjongVariant.RIICHI -> {
                if (values["riichi"] == "none" || !(rules as RiichiRules).ippatsu()) disable("ippatsu")
                if (!self) {
                    disable("rinshan")
                    disable("haitei")
                    disable("first_turn_draw")
                }
                if (self) {
                    disable("houtei")
                    disable("chankan")
                    disable("renhou")
                    disable("riichi_discard")
                    disable("after_kong_discard")
                }
                if (values.flag("rinshan")) disable("haitei")
                if (values.flag("first_turn_draw")) {
                    disable("riichi")
                    disable("ippatsu")
                    disable("rinshan")
                    disable("haitei")
                }
                if (values.flag("chankan")) {
                    disable("houtei")
                    disable("riichi_discard")
                    disable("after_kong_discard")
                }
                if (winner == 0 || values.flag("chankan") || values.flag("houtei")) disable("renhou")
            }
            MahjongVariant.MCR -> {
                if (values["kong_win"] == (if (self) "robbed" else "replacement")) disable("kong_win")
                if (values["kong_win"] == "robbed") disable("last_tile")
            }
            MahjongVariant.SICHUAN -> {
                if (!self) disable("after_kong")
                if (!discard) disable("shoot_after_kong")
                if (!self) winds.forEach { disable("active_$it") }
                else {
                    val opponents = winds.filterIndexed { index, _ -> index != winner }
                    disable("active_${winds[winner]}", "false")
                    if (opponents.none { values.flag("active_$it") }) values["active_${opponents.first()}"] = "true"
                }
                if (!values.flag("shoot_after_kong")) disable("kong_income")
                if (values.number("kong_income") == 0) disable("claimants")
            }
            MahjongVariant.TAIWAN -> {
                if (!self || (rules as TaiwanRules).flowers == TaiwanRules.Flowers.NONE) disable("flower_event")
                val flowerEvent = values.flowerEvent()
                if (flowerEvent?.flowerCount == 7) {
                    if (values.wind("flower_payer") in setOf(-1, winner))
                        values["flower_payer"] = winds[(winner + 1) % 4]
                } else disable("flower_payer")
                if (!self) disable("draw_origin")
                if (flowerEvent?.hasReplacementTile == true)
                    disable("draw_origin", "flower_replacement")
                else if (!flowersAsTiles && values["draw_origin"] == "flower_replacement") disable("draw_origin")
                if (method == "robbing_kong") disable("last_tile")
                if (!melds.isNullOrEmpty()) disable("opening")
                if (values["opening"] != "none" && values["opening"] != when {
                        self && winner == 0 -> "heavenly"
                        self -> "earthly"
                        discard && winner != 0 -> "human"
                        else -> "none"
                    }) disable("opening")
                if (values["opening"] != "none" || values["ready"] == (if (winner == 0) "earthly" else "heavenly")) disable("ready")
            }
            HongKongDefinition.HONG_KONG, ZungJungDefinition.ZUNG_JUNG -> {
                if (!self) {
                    disable("last_draw")
                    disable("consecutive_kongs")
                    disable("kong_replacement")
                }
                if (!discard) disable("last_discard")
                if (self && melds != null) {
                    val kongs = melds.count(Meld::quad)
                    if (kongs == 0) {
                        disable("consecutive_kongs")
                        disable("kong_replacement")
                    } else if (values.number("consecutive_kongs") > kongs) {
                        values["consecutive_kongs"] = kongs.toString()
                    }
                }
                if (values["opening"] == "initial_east_hand" && (!self || winner != 0 || values.flag("last_draw")) ||
                    values["opening"] == "east_first_discard" && (!discard || winner == 0 || values.flag("last_discard"))) disable("opening")
                if (values["opening"] == "east_first_discard") disable("discarder", "east")
                if (variant == HongKongDefinition.HONG_KONG && !self) disable("responsible_seat", values.getValue("discarder"))
                else if (self && (variant == ZungJungDefinition.ZUNG_JUNG || values.number("consecutive_kongs") > 0)) disable("responsible_seat")
                else if (values.wind("responsible_seat") == winner) values["responsible_seat"] = "none"
            }
        }
        return Constrained(values, inactive)
    }
}

internal val winds = listOf("east", "south", "west", "north")
internal fun Map<String, String>.wind(id: String): Int = winds.indexOf(this[id])
internal fun Map<String, String>.flag(id: String): Boolean = this[id] == "true"
internal fun Map<String, String>.number(id: String): Int = this[id]?.toInt() ?: 0
internal fun Map<String, String>.flowerEvent(): TaiwanHandAnalyzer.FlowerEvent? =
    this["flower_event"]?.takeUnless { it == "none" }?.let { option<TaiwanHandAnalyzer.FlowerEvent>("flower_event") }
internal fun Enum<*>.calculatorId(): String = name.lowercase(Locale.ROOT)

internal fun calculatorSetup(variant: MahjongVariant, rules: Any): CalculatorSetup {
    val riichi = rules as? RiichiRules
    val sanma = riichi?.sanma() == true
    val flowers = variant == MahjongVariant.MCR || (rules as? HongKongRules)?.flowers() == true ||
        (rules as? TaiwanRules)?.flowers == TaiwanRules.Flowers.SEAT_NUMBER
    val tiles = when {
        riichi != null -> Tile.set(sanma, riichi.redFives())
        variant == MahjongVariant.SICHUAN -> Tile.sichuanSet()
        flowers -> Tile.standard144Set()
        else -> Tile.set(false, RedFives.NONE)
    }
    val seats = winds.take(if (sanma) 3 else 4)
    val fields = buildList {
        fun choice(id: String, vararg options: String) {
            add(CalculatorField(id, CalculatorField.Type.CHOICE, options.toList(), 0, 0, options.first()))
        }
        fun toggle(id: String, default: Boolean = false) {
            add(CalculatorField(id, CalculatorField.Type.TOGGLE, emptyList(), 0, 0, default.toString()))
        }
        fun count(id: String, max: Int, min: Int = 0) {
            add(CalculatorField(id, CalculatorField.Type.COUNT, emptyList(), min, max, min.toString()))
        }
        val extraMethods = when (variant) {
            MahjongVariant.SICHUAN, MahjongVariant.TAIWAN, ZungJungDefinition.ZUNG_JUNG -> listOf("robbing_kong")
            HongKongDefinition.HONG_KONG -> listOf("rob_added_kong", "rob_concealed_kong")
            else -> emptyList()
        }
        choice("method", "self_draw", "discard", *extraMethods.toTypedArray())
        choice("seat_wind", *seats.toTypedArray())
        if (variant != MahjongVariant.SICHUAN && variant != ZungJungDefinition.ZUNG_JUNG) choice("round_wind", *winds.toTypedArray())
        choice("discarder", "none", *seats.toTypedArray())
        when (variant) {
            MahjongVariant.RIICHI -> {
                choice("riichi", "none", "riichi", "double_riichi")
                listOf("ippatsu", "rinshan", "haitei", "houtei", "chankan", "first_turn_draw", "renhou",
                    "riichi_discard", "after_kong_discard").forEach { toggle(it) }
                count("honba", 1_000_000)
                count("deposits", 1_000_000)
            }
            MahjongVariant.MCR -> {
                choice("kong_win", "none", "replacement", "robbed")
                toggle("last_tile")
                toggle("last_copy")
            }
            MahjongVariant.SICHUAN -> {
                choice("void_suit", "characters", "circles", "bamboo")
                toggle("after_kong")
                toggle("shoot_after_kong")
                toggle("last_tile")
                winds.forEach { toggle("active_$it", true) }
                if ((rules as SichuanRules).transferKongOnShoot()) {
                    count("kong_income", 96)
                    count("claimants", 3, 1)
                }
            }
            MahjongVariant.TAIWAN -> {
                choice("draw_origin", "ordinary", "kong_replacement", "flower_replacement")
                choice("opening", "none", "heavenly", "earthly", "human")
                choice("ready", "none", "ordinary", "heavenly", "earthly")
                toggle("last_tile")
                count("continuation", 1_000_000)
                if (flowers) {
                    choice("flower_event", "none", *TaiwanHandAnalyzer.FlowerEvent.entries.map { it.calculatorId() }.toTypedArray())
                    choice("flower_payer", "none", *seats.toTypedArray())
                }
            }
            HongKongDefinition.HONG_KONG, ZungJungDefinition.ZUNG_JUNG -> {
                choice("opening", "none", "initial_east_hand", "east_first_discard")
                toggle("last_draw")
                toggle("east_concealed_kong")
                choice("responsible_seat", "none", *seats.toTypedArray())
                if (variant == HongKongDefinition.HONG_KONG) count("consecutive_kongs", 4)
                else {
                    toggle("last_discard")
                    toggle("kong_replacement")
                }
            }
        }
    }
    val melds = Meld.Type.entries.filter { it != Meld.Type.SEQUENCE || !sanma && variant != MahjongVariant.SICHUAN }.toSet()
    val dora = if (riichi == null) 0 else if (riichi.kanDora()) 5 else 1
    return CalculatorSetup(variant, rules, tiles, if (variant == MahjongVariant.TAIWAN) 16 else 13, melds,
        flowers, dora, if (riichi?.uraDora() == true) dora else 0, if (sanma) 4 else 0, fields)
}
