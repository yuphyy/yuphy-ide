// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.domain.chat.AnswerPart
import yuphy.engine.api.Role

enum class CommandState {
    FAILED,
    TIMED_OUT,
    WAITING,
    RUNNING,
    STOPPED,
    COMPLETED,
    UNKNOWN,
}

class CommandStep(val step: AnswerPart) {
    val state: CommandState
        get() =
            when {
                step.timedOut -> CommandState.TIMED_OUT
                step.state == "denied" -> CommandState.STOPPED
                step.state == "err" || (step.exitCode ?: 0) != 0 -> CommandState.FAILED
                step.state == "wait" -> CommandState.WAITING
                step.state == "run" -> CommandState.RUNNING
                step.state == "ok" -> CommandState.COMPLETED
                else -> CommandState.UNKNOWN
            }

    val failed
        get() = state == CommandState.FAILED || state == CommandState.TIMED_OUT
}

/** The same team member can take several tasks and a reviewer can need two runs for one verdict. */
class AgentRound(node: AgentNode) {
    private val latest = node.runs.lastOrNull()
    val number = latest?.round ?: 0
    private val task = latest?.taskId.orEmpty()

    private fun matches(run: AnswerPart): Boolean =
        task.isNotEmpty() && number > 0 && run.taskId == task && run.round == number

    // Older chats have only the parent step. Never borrow a command from a previous assignment.
    private val parents =
        node.runs.filter { it === latest || matches(it) }.mapTo(HashSet()) { it.id }
    val commands =
        node.steps
            .filter {
                it.command &&
                    (if (node.id == TeamActivity.LEAD) it.parent.isEmpty()
                    else it.parent in parents)
            }
            .map(::CommandStep)

    /** A later successful command, such as git status, cannot clear a failure. */
    val highlighted =
        commands.lastOrNull { it.failed }
            ?: commands.lastOrNull { it.state != CommandState.COMPLETED }
            ?: commands.lastOrNull()

    fun reviews(crew: TeamActivity): List<AnswerPart> =
        when (latest?.role) {
            Role.REVIEW -> listOf(latest)
            Role.WORK ->
                crew.members
                    .filter { it.role == Role.REVIEW }
                    .mapNotNull { it.runs.lastOrNull(::matches) }
            else -> emptyList()
        }
}
