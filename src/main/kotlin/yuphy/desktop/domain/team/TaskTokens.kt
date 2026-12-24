// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.engine.api.Role

internal enum class TokenSource {
    PROVIDER,
    BB,
    UNKNOWN,
}

internal data class ParticipantTokens(
    val name: String,
    val model: String,
    val source: TokenSource,
    val runs: Int,
    val amount: Long?,
    val partial: Boolean,
)

/** A task is one reply to the user, including every call and handover made for that reply. */
internal data class TaskTokens(
    val lead: ParticipantTokens,
    val input: Int?,
    val output: Int?,
    val members: List<ParticipantTokens>,
    val team: Long?,
    val helpers: List<ParticipantTokens>,
    val partial: Boolean,
) {
    // The engine's team is separate from the lead. Native bb helpers can already be in its total.
    val total: Long? = listOfNotNull(lead.amount, team).takeIf { it.isNotEmpty() }?.sum()

    companion object {
        private val TEAM = setOf(Role.HELP, Role.WORK, Role.REVIEW)

        fun of(message: Message): TaskTokens {
            val usage = message.usage
            val leadAmount =
                usage?.reported
                    ?: usage?.let { (it.input.toLong() + it.output).takeIf { sum -> sum > 0 } }
            val incomplete =
                usage == null ||
                    leadAmount == null ||
                    usage.partial ||
                    (usage.reported == null && (usage.input == 0 || usage.output == 0))
            val lead =
                ParticipantTokens(
                    message.by,
                    message.model,
                    if (message.bbTask != null) TokenSource.BB else TokenSource.PROVIDER,
                    1,
                    leadAmount,
                    incomplete,
                )
            val (independent, nested) =
                message.parts
                    .filter { it.type == "step" && it.tool == "Agent" }
                    .partition { it.parent.isEmpty() && it.role in TEAM }
            val members = participants(independent, false)
            val helpers = participants(nested, true)
            val aggregate = usage?.team?.takeIf { it > 0 }?.toLong()
            val known = members.mapNotNull { it.amount }.takeIf { it.isNotEmpty() }?.sum()
            // A stop can leave an older snapshot than the final member step.
            val team = listOfNotNull(aggregate, known).maxOrNull()
            return TaskTokens(
                lead,
                usage?.input?.takeIf { it > 0 || !incomplete },
                usage?.output?.takeIf { it > 0 || !incomplete },
                members,
                team,
                helpers,
                incomplete ||
                    members.any { it.partial } ||
                    helpers.any { it.partial } ||
                    (aggregate != null && aggregate != known) ||
                    !message.done ||
                    message.stopped ||
                    message.error != null,
            )
        }

        private data class Identity(
            val name: String,
            val role: String,
            val model: String,
            val source: TokenSource,
        )

        private fun participants(
            parts: List<AnswerPart>,
            nested: Boolean,
        ): List<ParticipantTokens> =
            parts
                .groupBy {
                    val source =
                        when {
                            nested || it.outside == true || it.page.isNotEmpty() -> TokenSource.BB
                            it.outside == false -> TokenSource.PROVIDER
                            else -> TokenSource.UNKNOWN
                        }
                    Identity(it.label, it.role, it.model, source)
                }
                .map { (key, runs) ->
                    val known = runs.filter { it.tokens > 0 || it.tokensPartial != null }
                    ParticipantTokens(
                        key.name,
                        key.model,
                        key.source,
                        runs.size,
                        known.takeIf { it.isNotEmpty() }?.sumOf { it.tokens.toLong() },
                        known.size != runs.size || runs.any { it.tokensPartial == true },
                    )
                }
    }
}
