// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application

import java.nio.file.Path
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.application.port.BbModels
import yuphy.desktop.application.port.EditorStorage
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.application.port.ProjectRegistry
import yuphy.desktop.application.port.ServiceEvents
import yuphy.desktop.application.port.SettingsStore
import yuphy.desktop.application.port.SystemShell
import yuphy.desktop.application.settings.ProviderKeys
import yuphy.engine.api.Host
import yuphy.engine.api.ModelConnection
import yuphy.engine.api.ProjectInfo

/**
 * What the program around the use cases gives them. Everything that touches the system stands
 * behind these ports.
 */
interface AppServices : Host {
    /** The folder of the program in the home folder of the user. */
    val home: Path
    val settings: SettingsStore
    val keys: KeyStore
    val providerKeys: ProviderKeys
    val system: SystemShell
    val pulls: yuphy.desktop.application.port.PullRequests
    val bb: BbConnector
    val projects: ProjectRegistry
    val editorStorage: EditorStorage
    /** Task owners on the UI thread. A local repair holds the executor until it stops. */
    val diagnosticTasks: MutableSet<String>
    /** What servers of bb can offer; null until the window is there. */
    var bbModels: BbModels?
    /** The window listens here. */
    var events: ServiceEvents

    /** The same provider with another of its models. */
    fun connection(id: String, model: String): ModelConnection

    override fun supportsUserQuestions() = true

    val taskRoot: Path

    override fun taskWorkspace(project: ProjectInfo) = project.base().startsWith(taskRoot)

    override fun gitEnabled(project: ProjectInfo) =
        !project.talk() && (taskWorkspace(project) || project.key() in settings.value.gitProjects)

    /** Something waits for the user or has ended. */
    fun callUser()
}
