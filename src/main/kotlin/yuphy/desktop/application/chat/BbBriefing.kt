// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.BbQuestionCard
import yuphy.desktop.application.bb.GitAuthor
import yuphy.desktop.application.git.WorkingTreeReader
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.DelegationProtocol
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.agent.TeamRules
import yuphy.engine.api.Access
import yuphy.engine.api.TeamSetup
import yuphy.engine.git.Git
import yuphy.engine.git.GitStyle

/**
 * What an agent of bb has to know besides the question: about the project, the team and the wishes
 * of the user.
 */
internal class BbBriefing(private val scope: ProjectScope) {
    private val app = scope.services
    private val git = Git(app)

    /**
     * What the agent must know to lead the team; empty when it works alone: with its own project it
     * cannot see what the others do.
     */
    fun leadership(task: BbTask, roster: TeamSetup): String {
        if (!task.mirror || roster.roles().isEmpty()) return ""
        val team =
            TeamRules.forOutsideLead(roster, Access.of(task.access) ?: Access.READ, scope.base)
        return if (team.isEmpty()) "" else DelegationProtocol.rules(team)
    }

    /**
     * @param first nothing was said to this agent yet
     * @param here the agent works right in the folder of the user
     */
    fun write(
        task: BbTask,
        first: Boolean,
        here: Boolean,
        takenBack: List<String>,
        leadership: String,
        teamId: String,
    ): String {
        val all = ArrayList<String>()
        // the team is told once, and again when it has become another one
        val team =
            if (leadership.isEmpty()) "" else teamId + ":" + (task.access + leadership).hashCode()
        if (team != task.team) all.add(leadership.ifEmpty { ALONE })
        else if (team.isNotEmpty()) all.add(DelegationProtocol.REMINDER)
        task.team = team
        if (task.filesOnly)
            all.add(
                (if (here) ""
                else "You work with a copy of the project. File edits return automatically. ") +
                    FILES_ONLY
            )
        else if (first && task.mirror) all.add(if (here) ABOUT_FOLDER else aboutCopy())
        if (first) {
            if (task.mirror) all.add(BbQuestionCard.GUIDANCE)
            all.add(app.settings.value.extraPrompt.trim())
        }
        if (task.mirror && task.access == Access.READ.id())
            all.add(
                tr(
                    "Only look and answer this time: do not change files.",
                    "В этот раз только смотрите и отвечайте: файлы не меняйте.",
                )
            )
        if (takenBack.isNotEmpty())
            all.add(
                tr(
                    "The user has taken back your changes of: ",
                    "Пользователь откатил ваши правки: ",
                ) + takenBack.joinToString(", ")
            )
        val said = all.filter { it.isNotEmpty() }
        return if (said.isEmpty()) "" else "(" + said.joinToString("\n") + ")\n\n"
    }

    private fun aboutCopy() =
        tr(
            "You work with a copy of a project from the user's computer. After your answer the program repeats there what you have done: the changed files, and also a branch you have begun and commits you have made. So make a branch or a commit only when the user asks for it, here and with plain git; do not push, and do not tell the user how to copy anything. The uncommitted changes are here, the older history of git is not. The branch “chat-…/name” is the branch “name” of the user. The user reads your answer outside bb: no ui blocks.",
            "Вы работаете с копией проекта с компьютера пользователя. После ответа программа повторит там всё, что вы сделали: изменённые файлы, а также начатую вами ветку и ваши коммиты. Поэтому делайте ветку или коммит, только когда об этом просят, прямо здесь и обычным git; ничего не отправляйте на сервер и не объясняйте, как это скопировать. Незакоммиченные правки здесь есть, прежней истории git нет. Ветка «chat-…/имя» – это ветка «имя» пользователя. Ответ читают вне bb: не пишите блоки ui.",
        )

    /** What bb has to know about the project here. Slow. */
    fun projectState(): LocalProjectState {
        if (scope.talk) return LocalProjectState.unknown(talk = true)
        if (!scope.gitEnabled) return LocalProjectState.unknown(talk = false)
        val now = WorkingTreeReader(app, scope.base).read()
        val addresses =
            if (!now.repository) emptyList()
            else
                git.run(scope.base, "remote", "-v")
                    .text()
                    .lines()
                    .mapNotNull { it.split(Regex("\\s+")).getOrNull(1) }
                    .distinct()
        return LocalProjectState(
            false,
            addresses,
            now.upstream,
            now.branch,
            now.ahead,
            now.changes.size,
        )
    }

    /** Who signs the commit with the work of the agent. */
    fun author(): GitAuthor {
        fun configured(key: String) =
            if (!scope.gitEnabled) null
            else
                git.run(scope.base, "config", "--get", key)
                    .takeIf { it.ok() }
                    ?.text()
                    ?.trim()
                    ?.ifEmpty { null }
        return GitAuthor(
            configured("user.name") ?: GitAuthor.PROGRAM.name,
            configured("user.email") ?: GitAuthor.PROGRAM.email,
        )
    }

    /** What the commit with the uncommitted files of bb is called. */
    fun commitTitle(chat: Chat, branch: String): String {
        val plain = chat.title.ifBlank { tr("Work of bb", "Работа bb") }.take(72)
        if (!scope.gitEnabled) return plain
        val style =
            runCatching { GitStyle.of(app.gitStyle(), scope.base) }.getOrNull() ?: return plain
        val number = style.taskInBranch(branch)
        return if (style.commit().isBlank() || style.needsTask() && number.isEmpty()) plain
        else style.subject(number, "feat", plain)
    }

    private companion object {
        const val FILES_ONLY =
            "Use the open project files directly. Git is disabled for this project. Never run Git, including init, status or diff. For Git actions ask the user to enable Git in the Commit panel first. The user reads your answer outside bb: no ui blocks."
        const val ABOUT_FOLDER =
            "You work right in the project folder on the user's computer. Make a branch or a commit only when the user asks for it. The user reads your answer outside bb: no ui blocks."
        const val ALONE =
            "You work alone now: there is no team, so do everything yourself and write no delegate blocks."
    }
}
