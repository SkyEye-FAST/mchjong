package top.skyeyefast.mchjong.engine

import com.google.gson.annotations.JsonAdapter
import java.util.UUID

/** Completed hands only. Rule-specific records live in their own payloads. */
@JvmRecord
@JsonAdapter(ReplayJson.MatchAdapter::class)
@VariantApi
data class ReplayMatch(
    val id: UUID,
    val tableId: UUID,
    val startedAt: Long,
    val updatedAt: Long,
    val participants: List<Participant>,
    val variant: MahjongVariant,
    val complete: Boolean,
    val payload: ReplayPayload,
) {
    @JvmRecord
    data class Participant(val id: UUID, val name: String, val bot: Boolean) {
        init { require(name.isNotBlank() && name.length <= NAME_LIMIT) { "Invalid replay player name" } }
    }

    @JvmRecord
    @JsonAdapter(ReplayJson.HeaderAdapter::class)
    data class Header(
        val id: UUID,
        val startedAt: Long,
        val updatedAt: Long,
        val variant: MahjongVariant,
        val rules: Any?,
        val hands: Int,
        val complete: Boolean,
        val names: List<String>,
        val finalScores: List<Double>,
        val finalRanks: List<Int>,
        val exactScores: List<Long>,
    ) {
        init {
            val definition = VariantDefinitions.get(variant)
            val rulesType = definition.replayRulesType()
            require(startedAt > 0 && updatedAt >= startedAt && hands in 1..1024 &&
                (if (rulesType == Void::class.java) rules == null else rulesType.isInstance(rules)) &&
                definition.seatCounts().contains(names.size) && names.none { it.isBlank() || it.length > NAME_LIMIT } &&
                finalScores.size + exactScores.size == finalRanks.size &&
                finalScores.none { !it.isFinite() } && finalRanks.none { it !in 1..names.size } &&
                (if (complete) finalRanks.size == names.size else finalRanks.isEmpty())) { "Invalid replay header" }
            definition.validateReplayHeader(this)
        }

        fun <R : Any> rules(type: Class<R>): R = type.cast(rules)
        fun score(seat: Int): Number = if (exactScores.isEmpty()) finalScores[seat] else exactScores[seat]

        fun hasScoreRanks(): Boolean = if (exactScores.isEmpty()) finalScores.indices.all { seat ->
            finalRanks[seat] == 1 + finalScores.count { it > finalScores[seat] }
        } else finalRanks == ReplayPayload.ranksOf(exactScores)
    }

    enum class CompletionFilter { ALL, FINISHED, ONGOING }

    @JvmRecord
    data class Index(
        val page: Int,
        val search: String,
        val oldestFirst: Boolean,
        val matches: List<Header>,
        val more: Boolean,
        val variant: String = "",
        val completion: CompletionFilter = CompletionFilter.ALL,
    ) {
        constructor(page: Int, search: String, oldestFirst: Boolean, matches: List<Header>, more: Boolean) :
            this(page, search, oldestFirst, matches, more, "", CompletionFilter.ALL)

        init {
            require(page in 0..100_000 && search.length <= 80 && variant.length <= 64 && matches.size <= 12) {
                "Invalid replay page"
            }
        }
    }

    init {
        require(startedAt > 0 && updatedAt >= startedAt &&
            VariantDefinitions.get(variant).replayType().isInstance(payload) &&
            participants.size == payload.players() &&
            participants.map { it.id }.distinct().size == participants.size &&
            handCount() <= 1024 && (!complete || handCount() > 0)) { "Invalid replay match" }
        payload.validateCompletion(complete)
    }

    fun handCount(): Int = payload.handCount()
    fun <P : ReplayPayload> payload(type: Class<P>): P = type.cast(payload)

    fun header(): Header {
        val standings = if (complete) payload.finalStandings() else ReplayPayload.Standings(emptyList(), emptyList(), emptyList())
        return Header(id, startedAt, updatedAt, variant, payload.headerRules(), handCount(), complete,
            java.util.List.copyOf(participants.map { it.name }), java.util.List.copyOf(standings.scores()),
            java.util.List.copyOf(standings.ranks()), standings.exactScores())
    }

    fun permits(player: UUID): Boolean = participants.any { !it.bot && it.id == player }

    companion object {
        internal const val NAME_LIMIT = 128

        @JvmStatic
        fun isBlankName(name: String): Boolean = name.isBlank()

        @JvmStatic
        fun recordedName(name: String): String = boundedName(name, NAME_LIMIT)

        @JvmStatic
        fun boundedName(name: String, limit: Int): String {
            fun prefix(source: String): String {
                if (source.length <= limit) return source
                val end = if (Character.isSurrogatePair(source[limit - 1], source[limit])) limit - 1 else limit
                return source.substring(0, end)
            }
            val candidate = prefix(name)
            return if (isBlankName(candidate)) prefix(name.trimStart()) else candidate
        }
    }

    fun append(hand: ReplayPayload.Hand, ended: Boolean): ReplayMatch = copy(
        updatedAt = maxOf(updatedAt, System.currentTimeMillis()), complete = ended,
        payload = payload.append(hand),
    )
}
