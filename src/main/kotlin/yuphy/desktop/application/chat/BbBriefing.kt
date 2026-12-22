package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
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
    fun leadership(task: BbTask, alone: Boolean): String {
        if (!task.mirror || alone) return ""
        val team =
            TeamRules.forOutsideLead(app.team(), Access.of(task.access) ?: Access.READ, scope.base)
        return if (team.isEmpty()) "" else DelegationProtocol.rules(team)
    }

    /** @param first nothing was said to this agent yet */
    fun write(task: BbTask, first: Boolean, takenBack: List<String>, leadership: String): String {
        val all = ArrayList<String>()
        // the team is told once, and again when it has become another one
        val team =
            if (leadership.isEmpty()) ""
            else
                (task.access +
                        app.team().roles().joinToString { it.name() + it.kind() + it.purpose() })
                    .hashCode()
                    .toString()
        if (team != task.team) all.add(leadership.ifEmpty { ALONE })
        task.team = team
        if (first && task.mirror) all.add(aboutCopy())
        if (first) all.add(app.settings.value.extraPrompt.trim())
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
            "You work with a copy of a project from the user's computer. After your answer the files you have changed go back there by themselves: do not commit or push them and do not tell the user how to copy them. The uncommitted changes are here, the history of git is not.",
            "Вы работаете с копией проекта с компьютера пользователя. После ответа изменённые вами файлы сами вернутся туда: не делайте коммит, не отправляйте его и не объясняйте, как их скопировать. Незакоммиченные правки здесь есть, истории git нет.",
        )

    /** What bb has to know about the project here. Slow. */
    fun projectState(): LocalProjectState {
        if (scope.talk) return LocalProjectState.unknown(talk = true)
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
            if (scope.talk) null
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
        val style =
            runCatching { GitStyle.of(app.gitStyle(), scope.base) }.getOrNull() ?: return plain
        val number = style.taskIn(branch)
        return if (style.commit().isBlank() || style.needsTask() && number.isEmpty()) plain
        else style.subject(number, "feat", plain)
    }

    private companion object {
        const val ALONE =
            "You work alone now: there is no team, so do everything yourself and write no delegate blocks."
    }
}
