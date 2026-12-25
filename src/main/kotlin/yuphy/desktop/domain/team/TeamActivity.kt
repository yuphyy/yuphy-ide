// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.RosterMember
import yuphy.engine.api.Role

/** An agent of the settings that has no task yet. */
typealias IdleAgent = RosterMember

/**
 * Who works on an answer, for a picture. The agent of the chat stands first; under it are those it
 * has given tasks to, and behind them those who check. Agents of the settings that have no task yet
 * are there too, idle.
 */
class TeamActivity(
    val lead: AgentNode,
    val members: List<AgentNode>,
    val links: List<AgentLink>,
    val spans: List<WorkSpan>,
    val busy: Boolean,
) {
    val all: List<AgentNode>
        get() = listOf(lead) + members

    /** How far an agent stands from the one of the chat. */
    fun depth(node: AgentNode): Int {
        var n = 0
        var parent = node.parent
        while (parent != null && n < MAX_DEPTH) {
            n++
            parent = members.firstOrNull { it.id == parent }?.parent
        }
        return n
    }

    companion object {
        internal val roles = setOf(Role.WORK, Role.REVIEW, Role.HELP)
        const val LEAD = "lead"
        private const val MAX_DEPTH = 6

        /** @param name the one who answers in the chat */
        fun of(message: Message?, name: String, idle: List<IdleAgent>): TeamActivity =
            TeamActivityReader(message, name).read(idle)
    }
}

/** Finds the agents in the steps of an answer. */
private class TeamActivityReader(private val message: Message?, name: String) {
    private val lead =
        AgentNode(TeamActivity.LEAD, name, TeamActivity.LEAD, message?.model ?: "", null)
    private val members = LinkedHashMap<String, AgentNode>()
    private val spans = ArrayList<WorkSpan>()
    /** The last one who was given work: a reviewer checks it. */
    private var worker: AgentNode? = null

    fun read(idle: List<IdleAgent>): TeamActivity {
        readSteps(message?.parts?.filter { it.type == "step" } ?: emptyList())
        addIdle(idle)
        members.values.forEach(::updateState)
        updateLead()
        return TeamActivity(
            lead,
            members.values.toList(),
            members.values.mapNotNull(::link),
            spans,
            message != null && !message.done,
        )
    }

    private fun readSteps(steps: List<AnswerPart>) {
        val byStep = HashMap<String, AgentNode>()
        for (step in steps) {
            val boss = byStep[step.parent]
            if (step.tool == "Agent") byStep[step.id] = addRun(step, boss)
            else if (step.tool != "Delegate") (boss ?: lead).steps.add(step)
        }
    }

    private fun addRun(step: AnswerPart, boss: AgentNode?): AgentNode {
        // an agent of the team is one and the same in all its tasks; a helper of bb is made for one
        // of them
        val key = if (step.role in TeamActivity.roles) step.role + ":" + step.label else step.id
        val parent = (if (step.role == Role.REVIEW) worker else boss)?.id ?: TeamActivity.LEAD
        val node =
            members.getOrPut(key) { AgentNode(key, step.label, step.role, step.model, parent) }
        node.runs.add(step)
        spans.add(WorkSpan(node, step))
        if (step.role == Role.WORK) worker = node
        return node
    }

    private fun addIdle(idle: List<IdleAgent>) {
        val firstWorker =
            idle.firstOrNull { it.role == Role.WORK }?.let { Role.WORK + ":" + it.name }
        for (agent in idle) {
            val key = agent.role + ":" + agent.name
            val parent =
                if (agent.role == Role.REVIEW) worker?.id ?: firstWorker ?: TeamActivity.LEAD
                else TeamActivity.LEAD
            members
                .getOrPut(key) { AgentNode(key, agent.name, agent.role, agent.model, parent) }
                .member = agent
        }
    }

    private fun updateState(node: AgentNode) {
        val run = node.runs.lastOrNull() ?: return
        val step = node.steps.lastOrNull { it.parent == run.id }
        node.state = if (run.state == "run" && step?.state == "wait") "wait" else run.state
        node.now =
            if (!node.busy) ""
            else
                step?.let(::describe)
                    ?: run.target.takeIf { node.role !in TeamActivity.roles }
                    ?: ""
    }

    private fun updateLead() {
        val m = message ?: return
        lead.state =
            when {
                !m.done -> if (lead.steps.lastOrNull()?.state == "wait") "wait" else "run"
                m.error != null -> "err"
                m.stopped -> "denied"
                else -> "ok"
            }
        if (m.done) return
        val working = members.values.filter { it.busy }
        lead.now =
            when {
                lead.state == "wait" -> describe(lead.steps.last())
                working.isNotEmpty() ->
                    tr("waits for ", "ждёт: ") + working.joinToString { it.name }
                else ->
                    lead.steps.lastOrNull()?.takeIf { it.state == "run" }?.let(::describe)
                        ?: m.status
                        ?: if (m.parts.lastOrNull()?.type == "text")
                            tr("writes the answer", "пишет ответ")
                        else tr("thinks", "думает")
            }
    }

    private fun link(node: AgentNode): AgentLink? {
        val parent = node.parent ?: return null
        val boss = members[parent]
        val review = node.role == Role.REVIEW
        val forward = node.busy && !(review && boss?.busy == true)
        val back = review && node.outcome == "return" && !node.busy && boss?.busy == true
        return AgentLink(
            parent,
            node.id,
            if (forward) 1 else if (back) -1 else 0,
            node.runs.isNotEmpty(),
        )
    }

    private fun describe(step: AnswerPart): String {
        val what =
            when {
                step.state != "wait" -> step.label
                step.asksForAnswer -> tr("waiting for your answer", "ждёт ответа")
                else -> tr("asks for permission", "ждёт разрешения")
            }
        return listOf(what, step.target.lineSequence().firstOrNull()?.trim() ?: "")
            .filter { it.isNotEmpty() }
            .joinToString(": ")
            .take(160)
    }
}
