// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.BbTeamMember
import yuphy.desktop.application.bb.ProjectMirror
import yuphy.desktop.application.chat.AnswerChanges
import yuphy.desktop.application.chat.AnswerFiles
import yuphy.desktop.application.chat.Answers
import yuphy.desktop.application.chat.BbResults
import yuphy.desktop.application.chat.ChatCommands
import yuphy.desktop.application.chat.ChatExport
import yuphy.desktop.application.chat.Conversations
import yuphy.desktop.application.chat.MessageDraft
import yuphy.desktop.application.chat.ModelSelection
import yuphy.desktop.application.chat.ProjectMemory
import yuphy.desktop.application.chat.roster
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.editor.ProjectFiles
import yuphy.desktop.application.editor.ReviewLines
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.Branches
import yuphy.desktop.application.git.CommitPanel
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.domain.team.TeamHistory
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo
import yuphy.engine.mcp.McpConfig

/**
 * An open project. It puts the parts together and does what concerns several of them; everything
 * else is asked from the parts themselves. Everything is called on the thread of the interface.
 */
class Workspace(
    val services: AppServices,
    private val engine: AgentEngine,
    val project: ProjectInfo,
    interfaceThread: (() -> Unit) -> Unit,
    changed: () -> Unit,
) {
    internal var developing = false
    val scope = ProjectScope(services, project, interfaceThread, changed)
    val base: Path
        get() = scope.base

    /** Ordinary conversations: no project, no commands, no git. */
    val talk: Boolean
        get() = scope.talk

    // files
    val files = ProjectFiles(scope)
    val editor: EditorTabs = EditorTabs(scope, files, ::filesChanged) { gitFlow.refresh() }
    val console = Console(scope, ::filesChanged)

    // git
    val branches: Branches =
        Branches(scope, ::whyFilesAreBusy, { commits.refresh() }, ::branchChanged)
    internal val pulls = PullCenter(scope)
    val gitFlow = GitFlow(scope, branches)
    val commits: CommitPanel =
        CommitPanel(scope, { branches.doing != null }, ::treeRead, editor::closeUncommitted)

    // conversations
    val conversations = Conversations(scope)
    internal val chatExport = ChatExport(scope)
    internal val analysis = AttachmentAnalysis(this)
    internal val taskPages = TaskPagePanel(this)
    val selection =
        ModelSelection(scope, conversations) {
            taskPages.close()
            engine.revokeMcp(project, it.id)
        }
    val commands = ChatCommands(scope, selection)
    val draft = MessageDraft(scope)
    private val session = WorkspaceSession(scope, conversations, draft, editor)
    val answers: Answers =
        Answers(
            scope,
            conversations,
            selection,
            draft,
            commands,
            engine,
            { commits.tree?.branch ?: "" },
            ::filesChanged,
            PlanGuard(services),
        )
    internal val bbExecution = BbExecution(this)
    internal val answerFiles = AnswerFiles(scope, editor)
    val changes = AnswerChanges(scope, conversations, editor, engine, ::refreshFiles, answers::busy)
    val memory = ProjectMemory(scope, conversations, ::filesChanged)
    val bbResults = BbResults(scope, conversations, branches, editor, ::filesChanged)

    /** The open chat, null while the user writes the first message of a new one. */
    val chat: Chat?
        get() = conversations.current

    // ------------------------------------------------- the beginning and the end --

    val displayName: String
        get() = if (scope.taskId != null) chat?.title ?: project.name() else project.name()

    private fun fixedChat() =
        scope.flash(tr("This task has one dedicated chat.", "У этой задачи один постоянный чат."))

    fun load(
        task: yuphy.desktop.application.git.WorkTask? = null,
        history: yuphy.desktop.domain.chat.ChatState? = null,
    ) {
        conversations.load(history)
        selection.beginWithMain()
        scope.taskId?.let { id ->
            val linked =
                conversations.all.firstOrNull { it.id == id }
                    ?: Chat().also {
                        it.id = id
                        it.title = task?.title ?: id
                        selection.writeTo(it)
                    }
            if (linked.updated == 0L) linked.updated = System.currentTimeMillis()
            conversations.bind(linked)
            if (linked.messages.isEmpty() && task != null) draft.replace(task.goal)
        }
        session.load()
        selection.recall()
        answers.restore()
        if (scope.gitEnabled) refreshGit()
        scope.changed()
    }

    internal fun readyToClose() = conversations.readyToClose() && session.save()

    fun dispose() {
        if (scope.disposed) return
        session.save()
        pulls.stop()
        taskPages.close()
        analysis.close()
        answers.dispose()
        console.stop()
        console.clear()
        commits.cancelMessage()
        branches.stop()
        scope.dispose()
        conversations.saveAtOnce()
        engine.closeProject(project)
        services.projects.close(project)
    }

    // ---------------------------------------------------------------- files --

    /** Files of the project may be different now, whoever has changed them. */
    fun filesChanged() = refreshFiles(null)

    private fun refreshFiles(reviewed: Tab.Compare?) {
        editor.reload(reviewed)
        files.changed()
        if (scope.gitEnabled) commits.refresh()
    }

    private fun whyFilesAreBusy(): String? =
        when {
            answers.changesFiles ->
                tr(
                    "The agent is working with the files now. Wait for it or stop it.",
                    "Агент сейчас работает с файлами. Дождитесь ответа или остановите его.",
                )
            commits.doing != null ->
                tr("Wait until the commit is made.", "Дождитесь конца коммита.")
            else -> null
        }

    // ------------------------------------------------------------------ git --

    private fun branchChanged() {
        editor.closeUncommitted()
        commits.branchChanged()
        editor.reload()
        files.changed()
    }

    private fun treeRead() {
        if (editor.tabs.any { it is Tab.GitFlow }) gitFlow.refresh()
    }

    fun refreshGit() {
        if (!scope.gitEnabled) return
        commits.refresh()
        branches.refresh()
    }

    internal fun showPulls(task: yuphy.desktop.application.git.WorkTask? = null) {
        if (!scope.gitEnabled)
            return scope.flash(
                tr("Enable Git in Commit first.", "Сначала включите Git на панели «Коммит».")
            )
        if (task != null) pulls.task = task
        editor.show(editor.tabs.filterIsInstance<Tab.Pulls>().firstOrNull() ?: Tab.Pulls())
    }

    fun showGitFlow() {
        if (!scope.gitEnabled)
            return scope.flash(
                tr(
                    "Open Commit and choose Enable Git first.",
                    "Откройте «Коммит» и нажмите «Включить Git».",
                )
            )
        if (commits.tree?.repository != true)
            return scope.flash(
                tr("This folder is not a git repository.", "Эта папка не git-репозиторий.")
            )
        branches.refresh()
        editor.show(editor.tabs.firstOrNull { it is Tab.GitFlow } ?: Tab.GitFlow())
    }

    /** Shows an uncommitted change. */
    fun compare(change: Change) =
        scope.background {
            val file = (commits.tree?.root ?: base).resolve(change.path)
            val before = commits.committedText(change)
            scope.ui {
                if (before == null) editor.open(file)
                else
                    editor.show(Tab.Compare(file, files.relative(file), before, null, null, change))
            }
        }

    /** Shows a file of a commit, before and after it. */
    fun compare(commit: GitFlow.CommitDetails, change: Change) =
        gitFlow.versions(commit, change) { before, after ->
            editor.show(Tab.Versions(change.path, commit.hash, before, after))
        }

    /** Goes to a branch by its name. */
    fun goToBranch(name: String) {
        val all = branches.list ?: emptyList()
        val branch =
            all.firstOrNull { it.name == name }
                ?: all.firstOrNull { it.server.isNotEmpty() && it.short == name }
        if (branch == null)
            scope.flash(tr("There is no branch $name any more.", "Ветки $name больше нет."))
        else branches.go(branch)
    }

    // ---------------------------------------------------------------- chats --

    /** Opens a chat; null begins a new one. */
    fun openChat(chat: Chat?) {
        if (scope.taskId != null && chat !== conversations.current) return fixedChat()
        if (chat !== conversations.current && answers.editing != null) answers.cancelEdit()
        analysis.close()
        selection.takeGrant()
        draft.switchChat(conversations.current?.id, chat?.id)
        conversations.open(chat)
        if (chat == null) selection.beginWithMain()
        selection.recall()
        conversations.save()
        scope.changed()
    }

    fun draftReview(tab: Tab.Compare, lines: ReviewLines, comment: String): Boolean {
        if (comment.isBlank()) return false
        val owner = changes.reviewChat(tab) ?: return false
        if (owner !== chat) openChat(owner)
        val message = lines.request(tab.name, comment.trim())
        draft.replace(if (draft.text.isEmpty()) message else draft.text + "\n\n" + message)
        return true
    }

    fun archiveChat(chat: Chat) {
        if (scope.taskId != null) return fixedChat()
        if (answers.busy(chat)) {
            scope.flash(
                tr(
                    "Wait for the answer before archiving.",
                    "Дождитесь ответа, чтобы убрать чат в архив.",
                )
            )
            return
        }
        if (chat === conversations.current) openChat(null)
        conversations.archive(chat, true)
    }

    fun deleteChat(chat: Chat) {
        if (scope.taskId != null) return fixedChat()
        answers.forget(chat)
        val wasOpen = chat === conversations.current
        if (wasOpen) draft.switchChat(chat.id, null)
        draft.forget(chat.id)
        conversations.remove(chat)
        if (wasOpen) selection.beginWithMain()
        conversations.save()
        scope.changed()
        val tasks = chat.bbTasks.values.filter { it.mirror && it.thread.isNotEmpty() }
        scope.background {
            val all =
                tasks + BbTeamMember.leftIn(AgentEngine.chatDir(services, project.key(), chat.id))
            engine.deleteChat(project, chat.id)
            for ((server, its) in all.groupBy { it.server }) selection.server(server)?.let {
                scope.background({}) { forgetIn(it, chat, its) }
            }
        }
    }

    /** The copies of the project on a server of bb have served their time. */
    private fun forgetIn(server: BbServer, chat: Chat, tasks: List<BbTask>) {
        services.bb.connect(server).use { client ->
            if (client.here) return
            for (t in tasks) runCatching { client.ask("thread", "archive", t.thread) }
            ProjectMirror(services, project, server).forget(client, chat.id)
        }
    }

    /** Share of the context the last answer has used, in percent. */
    fun contextShare(): Int? {
        val usage = chat?.messages?.lastOrNull { it.usage != null }?.usage ?: return null
        return if (usage.window > 0 && usage.context > 0)
            maxOf(1, 100 * usage.context / usage.window)
        else null
    }

    // --------------------------------------------------------------- the team --

    /** Who works on the last answer, or on the last one that several agents have made. */
    fun teamActivity(answer: Message? = teamAnswer): TeamActivity = teamHistory(answer).activity()

    internal fun teamHistory(answer: Message? = teamAnswer): TeamHistory {
        val current =
            if (selection.alone || selection.bb?.mirror == false || scope.talk) emptyList()
            else services.roster(services.settings.value.team(selection.teamId), selection.teamId)
        return TeamHistory(answer, current, ::nameOf)
    }

    internal val teamAnswer: Message?
        get() {
            val answers = chat?.messages?.filter { it.workReply } ?: return null
            answers
                .lastOrNull()
                ?.takeIf { !it.done }
                ?.let {
                    return it
                }
            val all =
                if (selection.alone) answers.filter { it.teamId == null }
                else answers.filter { it.teamId.orEmpty() == selection.teamId }
            fun byTeam(m: Message) = m.parts.any { it.tool == "Agent" }
            val last = all.lastOrNull()
            return if (last == null || !last.done || byTeam(last)) last
            else all.lastOrNull(::byTeam) ?: last
        }

    private fun nameOf(answer: Message?): String {
        val task = answer?.bbTask
        if (task != null)
            answer.by
                .ifEmpty { selection.server(task.server)?.title }
                ?.let {
                    return it
                }
        return answer?.model?.ifEmpty { null }
            ?: selection.models().firstOrNull { it.chosen }?.label
            ?: tr("Agent", "Агент")
    }

    // ------------------------------------------------------------------ mcp --

    /** How many MCP servers are turned on; null while it is not known. */
    var mcpServers: Int? = null
        private set

    fun countMcpServers() =
        scope.background({}) {
            val n =
                if (scope.taskId != null) 0
                else
                    runCatching {
                            McpConfig.parse(services.mcpServers(), services.environment()).count {
                                it.enabled()
                            }
                        }
                        .getOrDefault(0)
            scope.ui {
                mcpServers = n
                scope.changed()
            }
        }
}
