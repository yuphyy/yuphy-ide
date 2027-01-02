// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import java.awt.Frame
import java.nio.file.Path
import java.util.concurrent.Executors
import javax.swing.SwingUtilities
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BbModelCatalog
import yuphy.desktop.application.bb.BbUsageStore
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.port.ServiceEvents
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.application.project.inUse
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.system.askForAttention
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo
import yuphy.engine.common.Lang
import yuphy.engine.common.Product

/** State of the whole program. Lives on the thread of the window. */
class App(val services: AppServices, private val engine: AgentEngine) {
    private val pool =
        Executors.newCachedThreadPool {
            Thread(it, "${Product.ID} window").apply { isDaemon = true }
        }
    private val redraw = Redraw()

    /** Null until it is on the screen. */
    var window: Frame? = null

    // ------------------------------------------------------------- threads --

    /**
     * Reads the counter of changes: the place that calls it is drawn again when a chat or files
     * change.
     */
    fun live(): Int = redraw.live()

    private fun changed() = redraw.soon()

    /** Comes back to the thread of the window. */
    fun ui(work: () -> Unit) = SwingUtilities.invokeLater(work)

    fun background(work: () -> Unit) {
        pool.execute {
            try {
                work()
            } catch (e: Exception) {
                services.log("Background work failed", e)
                ui { flash(e.message ?: e.toString()) }
            }
        }
    }

    // ------------------------------------------------------------- settings --

    internal val codexChecks = CodexChecks()
    internal val codexModels = CodexDiscovery(this)

    var settings by mutableStateOf(services.settings.value)
        private set

    fun update(change: (Settings) -> Settings) {
        services.settings.update(change)
        if (settings.access != services.settings.value.access) engine.revokeMcp()
        settings = services.settings.value
        Lang.set(settings.language)
        open.values.forEach { it.selection.settingsChanged() }
        changed()
    }

    /** New chats begin with this one from now on. */
    fun makeMain(model: ModelRef) = update { it.withMain(model) }

    // ------------------------------------------------------------- projects --

    /** Everything that works now: projects and ordinary conversations. */
    private val open = LinkedHashMap<String, Workspace>()
    val projects: List<Workspace>
        get() = open.values.filter { !it.talk }

    /** The project on the screen, if any is open. */
    var project by mutableStateOf<Workspace?>(null)
        private set

    private var talk: Workspace? = null

    /** An ordinary chat is on the screen, not a project. */
    val talking: Boolean
        get() = settings.mode == "chat"

    val workspace: Workspace?
        get() = if (talking) talk else project

    fun showTalk(on: Boolean) {
        branchesShown = false
        if (talking != on) {
            sharing.close()
            workspace?.taskPages?.close()
            workspace?.console?.forgetOutput()
        }
        if (talking != on) workspace?.selection?.takeGrant()
        if (talking != on) update { it.copy(mode = if (on) "chat" else "code") }
        focusComposer()
    }

    internal val tasks = TaskBoard(this)
    internal val sharing = ContextPanel(this)

    internal fun workspaceOf(
        project: ProjectInfo,
        task: WorkTask? = null,
        history: ChatState? = null,
    ): Workspace =
        open[project.key()]
            ?: Workspace(services, engine, project, ::ui, ::changed).also {
                open[project.key()] = it
                it.load(task, history)
                it.countMcpServers()
            }

    /** @param show false leaves an ordinary chat on the screen */
    fun openProject(
        dir: Path,
        show: Boolean = true,
        task: WorkTask? = null,
        history: ChatState? = null,
    ) {
        if (!services.projects.exists(dir))
            return update { it.copy(recent = it.recent - dir.toString()) }
        if (
            dir.toAbsolutePath().normalize().startsWith(services.taskRoot) &&
                task == null &&
                projects.none { it.base == dir }
        ) {
            flash(
                tr(
                    "Open this folder from Tasks in the original project.",
                    "Откройте эту папку через «Задачи» исходного проекта.",
                )
            )
            return
        }
        val info = services.projects.open(dir)
        val path = info.base().toString()
        if (workspace?.project?.key() != info.key()) {
            workspace?.selection?.takeGrant()
            workspace?.console?.forgetOutput()
        }
        sharing.close()
        workspace?.taskPages?.close()
        project = workspaceOf(info, task, history)
        update {
            it.copy(
                mode = if (show) "code" else it.mode,
                recent =
                    if (services.taskWorkspace(info)) it.recent
                    else (listOf(path) + (it.recent - path)).take(RECENT),
            )
        }
        focusComposer()
    }

    fun chooseProject() {
        FileDialogs(window).folder(project?.base?.parent)?.let { openProject(it) }
    }

    internal val closing = CloseEdits(this)

    internal fun requestExit(finish: () -> Unit) =
        closing.request(open.values.toList(), finish = finish)

    fun closeProject(workspace: Workspace, closed: () -> Unit = {}) {
        if (workspace.scope.taskId != null && workspace.inUse)
            return flash(
                tr(
                    "Stop the task and save edits first",
                    "Сначала остановите задачу и сохраните правки",
                )
            )

        closing.request(listOf(workspace)) {
            chatVisibility.remove(workspace)
            workspace.dispose()
            if (sharing.owner === workspace) sharing.close()
            open.values.remove(workspace)
            if (project === workspace) project = projects.lastOrNull()
            closed()
        }
    }

    /** MCP servers were changed in the settings. */
    fun mcpServersChanged() {
        engine.revokeMcp()
        open.values.forEach { it.countMcpServers() }
    }

    // ------------------------------------------------------------------- bb --

    /** What servers of bb have told about their limits. */
    val usage = BbUsageStore(services, ::background, ::ui, ::changed)
    /** Agents and models of the servers of bb. */
    val bbModels =
        BbModelCatalog(services, ::background, ::ui, ::changed).also { services.bbModels = it }

    /** The lists are read in the background, so the choice of a model never waits for them. */
    fun refreshModels(force: Boolean = false) = settings.bb.forEach { bbModels.refresh(it, force) }

    // ------------------------------------------------------- what is on the screen --

    internal val panels = Panels()
    internal val fileDrag = ProjectFileDrag()
    internal val chatVisibility = androidx.compose.runtime.mutableStateMapOf<Workspace, Boolean>()
    internal var createEntry by mutableStateOf<yuphy.desktop.application.editor.ProjectEntry?>(null)
    internal var panelRequest by mutableIntStateOf(0)
    private val widePulls
        get() =
            workspace?.editor?.let {
                it.visible && it.current is yuphy.desktop.application.editor.Tab.Pulls
            } == true

    var side: Side?
        get() = if (widePulls) null else panels.left
        set(value) {
            if (value != null && widePulls) {
                workspace?.editor?.leavePulls()
                panelRequest++
            }
            if (value == Side.CHATS) workspace?.let { chatVisibility[it] = true }
            panels.left = value
        }

    internal var terminalRequest by mutableStateOf<Workspace?>(null)
        private set

    internal fun focusTerminal(w: Workspace) {
        if (workspace !== w || w.talk) return
        bottom = Bottom.TERMINAL
        terminalRequest = w
    }

    internal fun terminalFocused() {
        terminalRequest = null
    }

    var bottom: Bottom?
        get() = panels.bottom
        set(value) {
            panels.bottom = value
            if (value == null) focusComposer()
        }

    fun toggleBottom(what: Bottom) {
        bottom = if (bottom == what) null else what
    }

    internal var searchMode by mutableStateOf<SearchMode?>(null)
    var searchShown: Boolean
        get() = searchMode != null
        set(value) {
            searchMode = if (value) SearchMode.QUICK else null
        }

    internal val menus = WindowMenus()
    internal var cancelSettings: (() -> Unit)? = null
    internal var teamView by mutableStateOf(TeamView.STUDIO)
    internal var teamIssue: yuphy.desktop.application.chat.TeamIssue? = null
    var settingsPage by mutableStateOf<Page?>(null)
    internal var newProjectShown by mutableStateOf(false)
    internal var cloneShown by mutableStateOf(false)
    internal var feedbackShown by mutableStateOf(false)

    val workFocus = FocusRequester()

    fun closeFind(editor: EditorTabs): Boolean {
        if (!editor.closeFind()) return false
        if (!workFocus.restoreFocusedChild()) focusComposer()
        return true
    }

    /** The server of bb whose limits are on the screen. */
    var usageShown by mutableStateOf<BbServer?>(null)
        private set

    fun showUsage(server: BbServer?) {
        usageShown = server
        searchShown = false
        branchesShown = false
    }

    /** The window with branches. */
    var branchesShown by mutableStateOf(false)
        private set

    fun showBranches(show: Boolean) {
        val w = workspace ?: return
        if (show && !w.scope.gitEnabled) {
            side = Side.COMMIT
            return
        }
        if (show && w.commits.tree?.repository != true)
            return w.scope.flash(
                tr("This folder is not a git repository.", "Эта папка не git-репозиторий.")
            )
        branchesShown = show
        searchShown = false
        if (show) w.branches.refresh() else w.branches.forget()
    }

    /** Which steps, thoughts and folders the user has opened or closed. */
    val opened = HashMap<String, Boolean>()

    fun toggle(key: String, now: Boolean) {
        opened[key] = !now
        redraw.now()
    }

    /** The composer takes the keyboard when this grows. */
    var composerFocus by mutableIntStateOf(0)
        private set

    fun focusComposer() {
        composerFocus++
    }

    /** A short message at the bottom of the chat. */
    fun flash(text: String) {
        workspace?.scope?.flash(text)
    }

    fun browse(url: String) {
        services.system.browse(url)?.let(::flash)
    }

    // ------------------------------------------------- the beginning and the end --

    fun start() {
        Lang.set(settings.language)
        services.events =
            object : ServiceEvents {
                private fun of(project: ProjectInfo, work: (Workspace) -> Unit) = ui {
                    open[project.key()]?.let(work)
                }

                override fun projectChanged(project: ProjectInfo) =
                    of(project) { it.filesChanged() }

                override fun callUser() = ui { window?.let(::askForAttention) }

                override fun output(project: ProjectInfo, text: String) =
                    of(project) { it.console.print(text) }
            }
        talk = workspaceOf(services.projects.talk())
        refreshModels()
    }

    /** The user is back: files and the branch may have changed meanwhile. */
    fun windowActivated() {
        workspace?.filesChanged()
    }

    fun stop() {
        codexModels.stop()
        sharing.close()
        tasks.workflows.close()
        tasks.development.close()
        tasks.overlaps.stop()
        for (w in open.values.toList()) w.dispose()
        engine.close()
    }

    private companion object {
        /** So many projects are remembered. */
        const val RECENT = 12
    }
}
