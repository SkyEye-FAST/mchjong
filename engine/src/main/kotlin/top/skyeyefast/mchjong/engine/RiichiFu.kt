package top.skyeyefast.mchjong.engine

import mahjongutils.hora.RegularHoraHandPattern
import mahjongutils.models.FuroType
import mahjongutils.models.MentsuType
import mahjongutils.models.TatsuType
import mahjongutils.models.isSangen
import mahjongutils.models.isYaochu

/** Fu items in receipt order; [raw] is their sum and [fu] the scored fu. */
@JvmRecord
data class FuBreakdown(val items: List<FuItem>, val raw: Int, val fu: Int)

/** One fu source in a [FuBreakdown]. */
@JvmRecord
data class FuItem(val kind: FuKind, val fu: Int)

enum class FuKind {
    BASE, CLOSED_RON, SELF_DRAW, PINFU_SELF_DRAW,
    SIMPLE_OPEN_TRIPLET, YAOCHU_OPEN_TRIPLET, SIMPLE_CLOSED_TRIPLET, YAOCHU_CLOSED_TRIPLET,
    SIMPLE_RON_TRIPLET, YAOCHU_RON_TRIPLET,
    SIMPLE_OPEN_QUAD, YAOCHU_OPEN_QUAD, SIMPLE_CLOSED_QUAD, YAOCHU_CLOSED_QUAD,
    DRAGON_PAIR, SEAT_WIND_PAIR, ROUND_WIND_PAIR, DOUBLE_WIND_PAIR,
    EDGE_WAIT, CLOSED_WAIT, PAIR_WAIT, SEVEN_PAIRS, OPEN_PINFU
}

/**
 * Counts a regular Riichi hand's fu items in receipt order.
 *
 * Kept here instead of reading mahjong-utils' rounded total because mahjong-utils 0.8.0 scores every concealed
 * triplet as closed and subtracts 2 on a two-pair ron wait, overcounting a terminal or honor triplet completed by ron
 * as 6 fu instead of 4.
 */
internal fun regularFuItems(pattern: RegularHoraHandPattern, rules: RiichiRules): List<FuItem> {
    val melds = buildList {
        for (furo in pattern.furo) {
            val yaochu = furo.tile.isYaochu
            val factor = if (yaochu) 2 else 1
            when (furo.type) {
                FuroType.Chi -> null
                FuroType.Pon -> (if (yaochu) FuKind.YAOCHU_OPEN_TRIPLET else FuKind.SIMPLE_OPEN_TRIPLET) to 2
                FuroType.Kan -> (if (yaochu) FuKind.YAOCHU_OPEN_QUAD else FuKind.SIMPLE_OPEN_QUAD) to 8
                FuroType.Ankan -> (if (yaochu) FuKind.YAOCHU_CLOSED_QUAD else FuKind.SIMPLE_CLOSED_QUAD) to 16
            }?.let { (type, fu) -> add(FuItem(type, fu * factor)) }
        }
        pattern.menzenMentsu.forEachIndexed { index, mentsu ->
            if (mentsu.type != MentsuType.Kotsu) return@forEachIndexed
            val yaochu = mentsu.tile.isYaochu
            val factor = if (yaochu) 2 else 1
            // The library appends the winning group last; a triplet completed by a discard counts as open.
            val open = !pattern.tsumo && pattern.agariTatsu?.type == TatsuType.Toitsu && index == pattern.menzenMentsu.lastIndex
            add(if (open) FuItem(if (yaochu) FuKind.YAOCHU_RON_TRIPLET else FuKind.SIMPLE_RON_TRIPLET, 2 * factor)
                else FuItem(if (yaochu) FuKind.YAOCHU_CLOSED_TRIPLET else FuKind.SIMPLE_CLOSED_TRIPLET, 4 * factor))
        }
    }
    val pair = pattern.jyantou
    val selfPair = pattern.selfWind?.tile == pair
    val roundPair = pattern.roundWind?.tile == pair
    val windPairs = (if (selfPair) 1 else 0) + (if (roundPair) 1 else 0)
    val pairFu = 2 * (if (rules.doubleWindPairFu()) windPairs else windPairs.coerceAtMost(1)) + if (pair.isSangen) 2 else 0
    val pairKind = when {
        pair.isSangen -> FuKind.DRAGON_PAIR
        selfPair && roundPair -> FuKind.DOUBLE_WIND_PAIR
        selfPair -> FuKind.SEAT_WIND_PAIR
        roundPair -> FuKind.ROUND_WIND_PAIR
        else -> null
    }
    val wait = when (pattern.agariTatsu?.type) {
        null -> FuKind.PAIR_WAIT
        TatsuType.Penchan -> FuKind.EDGE_WAIT
        TatsuType.Kanchan -> FuKind.CLOSED_WAIT
        else -> null
    }
    val pinfuShape = melds.isEmpty() && pairFu == 0 && wait == null
    return buildList {
        add(FuItem(FuKind.BASE, 20))
        if (pattern.menzen && !pattern.tsumo) add(FuItem(FuKind.CLOSED_RON, 10))
        // A closed pinfu-shaped self-draw keeps 20 fu; an open one takes the self-draw fu and rounds up to 30.
        if (pattern.tsumo) {
            add(if (pattern.menzen && pinfuShape) FuItem(FuKind.PINFU_SELF_DRAW, 0) else FuItem(FuKind.SELF_DRAW, 2))
        }
        addAll(melds)
        if (pairFu > 0 && pairKind != null) add(FuItem(pairKind, pairFu))
        if (wait != null) add(FuItem(wait, 2))
        if (!pattern.menzen && sumOf(FuItem::fu) == 20) add(FuItem(FuKind.OPEN_PINFU, 10))
    }
}

internal fun roundFuUp(raw: Int): Int = ((raw + 9) / 10) * 10
