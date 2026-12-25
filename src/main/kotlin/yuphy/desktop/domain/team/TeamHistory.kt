// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.RosterMember

/** A previous answer and today's team are separate views once the roster changes. */
internal class TeamHistory(
    val answer: Message?,
    val current: List<RosterMember>,
    private val lead: (Message?) -> String,
) {
    val changed = answer != null && answer.done && !matches(answer)

    private fun matches(reply: Message): Boolean {
        if (reply.roster.isNotEmpty())
            return reply.roster.size == current.size &&
                current.indices.all {
                    val saved = reply.roster[it]
                    saved.copy(avatar = current[it].avatar) == current[it]
                }
        // Older replies recorded only agents who actually received a task. Native bb helpers
        // have no settings entry and are not evidence that the team changed.
        return reply.parts.none { step ->
            step.tool == "Agent" &&
                step.role in TeamActivity.roles &&
                current.none { it.name == step.label && it.role == step.role }
        }
    }

    fun activity(previous: Boolean = false): TeamActivity {
        val reply = if (changed && !previous) null else answer
        val members =
            when {
                reply == null -> current
                reply.done && !changed -> current
                reply.roster.isNotEmpty() -> reply.roster
                else -> emptyList()
            }
        return TeamActivity.of(reply, lead(reply), members)
    }
}
