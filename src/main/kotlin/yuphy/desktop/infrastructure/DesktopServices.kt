// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure

import java.net.ProxySelector
import java.net.http.HttpClient
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BbTeamMember
import yuphy.desktop.application.bb.bbModelName
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.application.port.BbModels
import yuphy.desktop.application.port.EditorStorage
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.application.port.ProjectRegistry
import yuphy.desktop.application.port.ServiceEvents
import yuphy.desktop.application.port.SettingsStore
import yuphy.desktop.application.port.SystemShell
import yuphy.desktop.application.settings.ProviderKeys
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.infrastructure.bb.BbConnections
import yuphy.desktop.infrastructure.bb.BbCredentials
import yuphy.desktop.infrastructure.settings.ProtectedKeyStore
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.infrastructure.system.DesktopShell
import yuphy.desktop.infrastructure.system.LocalEditorStorage
import yuphy.desktop.infrastructure.system.LogFile
import yuphy.desktop.infrastructure.system.SystemTrust
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.engine.api.Access
import yuphy.engine.api.ModelConnection
import yuphy.engine.api.OutsideAgent
import yuphy.engine.api.ProjectInfo
import yuphy.engine.api.Role
import yuphy.engine.api.TeamSetup
import yuphy.engine.git.GitStyle
import yuphy.engine.llm.LlmClient
import yuphy.engine.process.ProcessLauncher

/** Everything the engine and the use cases need from the computer of the user. */
class DesktopServices(override val home: Path, processes: ProcessLauncher = UserProcesses()) :
    AppServices, ProcessLauncher by processes {
    override val taskRoot =
        java.nio.file.Files.createDirectories(home).toRealPath().resolve("worktrees")
    override val settings: SettingsStore = SettingsFile(home)
    override val keys: KeyStore = ProtectedKeyStore(home.resolve("secrets"))
    override val providerKeys = ProviderKeys(keys)
    override val system: SystemShell = DesktopShell()
    override val pulls: yuphy.desktop.application.port.PullRequests =
        yuphy.desktop.infrastructure.github.GithubPulls(processes, home)
    override val bb: BbConnector = BbConnections(this, BbCredentials(keys, ::httpClient))
    override val projects: ProjectRegistry = OpenProjects(dataDir())
    override val diagnosticTasks = mutableSetOf<String>()
    override val editorStorage: EditorStorage = LocalEditorStorage()
    private val log = LogFile(home)
    private val http: HttpClient by lazy {
        LlmClient.clientBuilder()
            .sslContext(SystemTrust.context())
            .apply { ProxySelector.getDefault()?.let { proxy(it) } }
            .build()
    }

    @Volatile override var events: ServiceEvents = object : ServiceEvents {}

    @Volatile override var bbModels: BbModels? = null

    init {
        System.setProperty("pdfbox.fontcache", home.toString())
    }

    // --------------------------------------------------------------- answers --

    override fun connection(id: String?): ModelConnection =
        connection(settings.value.connection(id))

    override fun connection(id: String, model: String): ModelConnection =
        connection(settings.value.connection(id).copy(model = model))

    private fun connection(c: Connection): ModelConnection {
        val now = settings.value
        return ModelConnection(now.config(c)) { providerKeys.keyFor(c, now.connections()) }
    }

    override fun team(): TeamSetup = settings.value.team()

    override fun outside(
        project: ProjectInfo,
        chat: Path,
        role: Role,
        access: Access,
        title: String,
        rules: String,
        memory: Path?,
    ): OutsideAgent? {
        val server =
            settings.value.bb.firstOrNull { it.id == role.connection() && it.ready } ?: return null
        val label = bbModelName(server, role.model())
        return BbTeamMember(
            this,
            project,
            server.with(role.model(), role.effort()),
            role,
            access,
            title,
            rules,
            label,
            chat.fileName.toString(),
            memory,
        )
    }

    override fun remembers(): Boolean = settings.value.memory

    override fun gitStyle(): GitStyle = settings.value.gitStyle()

    override fun mcpServers(): String = keys.get("mcp")

    // -------------------------------------------------------------- resources --

    override fun httpClient(): HttpClient = http

    override fun dataDir(): Path = home.resolve("chats")

    override fun skillsDir(): Path = home.resolve("skills")

    // ----------------------------------------------------------------- events --

    override fun projectChanged(project: ProjectInfo) = events.projectChanged(project)

    override fun attention(project: ProjectInfo, text: String) = callUser()

    override fun callUser() = events.callUser()

    override fun commandOutput(project: ProjectInfo, text: String) = events.output(project, text)

    override fun log(message: String, error: Throwable?) = log.write(message, error)
}
