// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.AgentAvatar
import yuphy.desktop.domain.settings.Eyes
import yuphy.desktop.domain.settings.Helmet
import yuphy.desktop.domain.settings.Shell
import yuphy.desktop.domain.settings.SuitColor
import yuphy.desktop.domain.team.AgentNode
import yuphy.desktop.domain.team.CommandState
import yuphy.desktop.domain.team.TeamActivity
import yuphy.engine.api.Role

internal enum class Suit(val classic: AgentAvatar) {
    PILOT(AgentAvatar.pilot),
    BUILDER(AgentAvatar(SuitColor.CORAL, Helmet.EARS)),
    SCOUT(AgentAvatar(SuitColor.MINT, Helmet.SPROUT, shell = Shell.SLIM)),
    INSPECTOR(AgentAvatar(SuitColor.LILAC, Helmet.CAP, Eyes.GLASSES)),
}

internal enum class Pose {
    REST,
    WORK,
    WATCH,
    ASK,
    DONE,
    RETURN,
    ERROR,
    STOP,
}

internal data class StudioAgent(
    val id: String,
    val name: String,
    val suit: Suit,
    val pose: Pose,
    val activity: String,
    val avatar: AgentAvatar = suit.classic,
)

internal data class Exchange(val from: String, val to: String, val text: String)

internal data class StudioScene(val agents: List<StudioAgent>, val exchanges: List<Exchange>)

private fun suit(node: AgentNode) =
    when (node.role) {
        TeamActivity.LEAD -> Suit.PILOT
        Role.WORK -> Suit.BUILDER
        Role.REVIEW -> Suit.INSPECTOR
        else -> Suit.SCOUT
    }

private fun pose(node: AgentNode, waiting: Boolean) =
    when (node.state) {
        "run" -> if (waiting) Pose.WATCH else Pose.WORK
        "wait" -> Pose.ASK
        "ok" ->
            when (node.commandIssue?.state) {
                CommandState.FAILED,
                CommandState.TIMED_OUT -> Pose.ERROR
                CommandState.STOPPED -> Pose.STOP
                else -> if (node.outcome == "return") Pose.RETURN else Pose.DONE
            }
        "err" -> Pose.ERROR
        "denied" -> Pose.STOP
        else -> Pose.REST
    }

/** Only visible task labels and outcomes go into the feed. It never reconstructs a conversation. */
internal fun studioScene(crew: TeamActivity): StudioScene {
    val nodes = crew.all.associateBy { it.id }
    val byRun = crew.spans.associate { it.part.id to it.node.name }
    val agents =
        nodes.values.map { node ->
            val waiting = node === crew.lead && crew.members.any { it.busy }
            val suit = suit(node)
            val member = node.member
            val avatar =
                when {
                    member != null && member.id.isNotEmpty() ->
                        AgentAvatar.of(member.id, member.avatar)
                    node !== crew.lead && node.role !in TeamActivity.roles ->
                        AgentAvatar.of(node.id)
                    else -> suit.classic
                }
            StudioAgent(node.id, node.name, suit, pose(node, waiting), stateName(node), avatar)
        }
    val events =
        crew.spans
            .takeLast(20)
            .flatMap { span ->
                val part = span.part
                val name = span.node.name
                val parent =
                    part.parent.takeIf { it.isNotEmpty() }?.let(byRun::get)
                        ?: nodes[span.node.parent]?.name
                        ?: crew.lead.name
                val task =
                    part.target.lineSequence().first().trim().take(160).ifBlank {
                        if (span.node.role == Role.REVIEW) tr("Review requested", "Проверка работы")
                        else tr("Task assigned", "Задача передана")
                    }
                val assigned = part.at to Exchange(parent, name, task)
                if (part.state !in setOf("ok", "err", "denied")) listOf(assigned)
                else {
                    val issue = span.node.commandIssue?.takeIf { it.step.parent == part.id }
                    val status =
                        when {
                            part.state == "err" -> tr("Task failed", "Ошибка при выполнении")
                            part.state == "denied" -> tr("Task stopped", "Работа остановлена")
                            part.outcome == "return" ->
                                tr("Changes requested", "Вернул на доработку")
                            part.outcome == "accept" -> tr("Review passed", "Работа принята")
                            issue != null -> commandLabel(issue)
                            else -> tr("Report received", "Отчёт получен")
                        }
                    listOf(assigned, part.at + part.ms to Exchange(name, parent, status))
                }
            }
            .sortedBy { it.first }
            .asReversed()
            .map { it.second }
    return StudioScene(agents, events)
}

/** A standalone example. There is deliberately no project, chat or provider here. */
internal class StudioDemo {
    private data class Turn(val from: Suit, val to: Suit, val text: String)

    private val script =
        listOf(
            Turn(
                Suit.PILOT,
                Suit.SCOUT,
                tr("Can you reproduce the search bug?", "Проверишь, почему поиск пропускает файлы?"),
            ),
            Turn(
                Suit.SCOUT,
                Suit.PILOT,
                tr(
                    "Found it. Searching for “map” skips Map.kt.",
                    "Нашла! По запросу «карта» не видно файла Карта.kt.",
                ),
            ),
            Turn(
                Suit.PILOT,
                Suit.BUILDER,
                tr(
                    "Ignore case when matching file names.",
                    "Сделай поиск по имени без учёта регистра.",
                ),
            ),
            Turn(
                Suit.BUILDER,
                Suit.INSPECTOR,
                tr(
                    "Try the new search. Both names match now.",
                    "Проверь поиск. Теперь находятся оба варианта.",
                ),
            ),
            Turn(
                Suit.INSPECTOR,
                Suit.BUILDER,
                tr("Please add a test for Cyrillic names too.", "Добавь ещё тест с кириллицей."),
            ),
            Turn(
                Suit.BUILDER,
                Suit.INSPECTOR,
                tr(
                    "Added a test for “Карта.kt”. Check again?",
                    "Добавил тест для «Карта.kt». Проверишь ещё раз?",
                ),
            ),
            Turn(
                Suit.INSPECTOR,
                Suit.PILOT,
                tr(
                    "All checks passed. Ready for review.",
                    "Обе проверки прошли. Можно смотреть результат.",
                ),
            ),
        )

    private fun name(suit: Suit) =
        when (suit) {
            Suit.PILOT -> tr("Orbit", "Орбита")
            Suit.SCOUT -> tr("Mint", "Мята")
            Suit.BUILDER -> tr("Spark", "Искра")
            Suit.INSPECTOR -> tr("Prism", "Призма")
        }

    val last
        get() = script.lastIndex

    fun scene(index: Int): StudioScene {
        val turns = script.take(index + 1)
        val turn = turns.last()
        val agents =
            listOf(Suit.PILOT, Suit.SCOUT, Suit.BUILDER, Suit.INSPECTOR).map { suit ->
                val pose =
                    when {
                        index == last -> Pose.DONE
                        turn.to == suit -> Pose.WORK
                        suit == Suit.INSPECTOR && turn.from == suit -> Pose.RETURN
                        suit == Suit.PILOT -> Pose.WATCH
                        turns.any { it.from == suit } -> Pose.DONE
                        else -> Pose.REST
                    }
                val info =
                    when (pose) {
                        Pose.WATCH -> tr("Coordinating", "Координирует")
                        Pose.WORK ->
                            when (suit) {
                                Suit.PILOT -> tr("Planning", "Планирует")
                                Suit.SCOUT -> tr("Investigating", "Ищет причину")
                                Suit.BUILDER ->
                                    if (turn.from == Suit.INSPECTOR)
                                        tr("Adding a test", "Пишет тест")
                                    else tr("Coding", "Пишет код")
                                Suit.INSPECTOR -> tr("Reviewing", "Проверяет")
                            }
                        Pose.RETURN -> tr("Changes requested", "На доработку")
                        Pose.DONE -> tr("Done", "Готово")
                        else -> tr("Ready", "Ждёт задачу")
                    }
                StudioAgent(suit.name, name(suit), suit, pose, info)
            }
        return StudioScene(
            agents,
            turns.asReversed().map { Exchange(name(it.from), name(it.to), it.text) },
        )
    }
}
