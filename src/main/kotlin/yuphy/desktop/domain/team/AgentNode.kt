// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.domain.chat.AnswerPart

/**
 * One agent in the picture of a team. It may have worked several times: a developer who gets the
 * work back begins again.
 */
class AgentNode(
    val id: String,
    val name: String,
    val role: String,
    val model: String,
    val parent: String?,
) {
    /**
     * Steps that stand for a whole piece of its work, in their order. Empty for one who only waits
     * for a task.
     */
    val runs = ArrayList<AnswerPart>()
    internal var member: IdleAgent? = null
    /** What it does itself, without other agents. */
    val steps = ArrayList<AnswerPart>()

    val currentRound by lazy(LazyThreadSafetyMode.NONE) { AgentRound(this) }

    val commandIssue: CommandStep?
        get() =
            if (state == "ok")
                currentRound.highlighted?.takeIf { it.failed || it.state == CommandState.STOPPED }
            else null

    /** "idle", "run", "wait", "ok", "err" or "denied". */
    var state = "idle"
    /** What it is busy with now. */
    var now = ""

    val busy
        get() = state == "run" || state == "wait"

    val tokens
        get() = runs.sumOf { it.tokens }

    /** "accept" or "return" for one who checks. */
    val outcome
        get() = runs.lastOrNull()?.outcome ?: ""

    /** Milliseconds of work until [at]. */
    fun took(at: Long): Long =
        runs.sumOf { if (it.ms > 0) it.ms else if (it.at > 0) maxOf(0, at - it.at) else 0 }
}

/**
 * Work that goes from one to another. [flow]: 1 forward now, -1 back for corrections now, 0 nothing
 * moves.
 */
class AgentLink(val from: String, val to: String, val flow: Int, val used: Boolean)

/** One piece of work on the scale of time. */
class WorkSpan(val node: AgentNode, val part: AnswerPart)
