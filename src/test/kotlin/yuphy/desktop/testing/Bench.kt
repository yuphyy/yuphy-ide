// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.testing

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.bb.BbModelCatalog
import yuphy.desktop.application.port.ServiceEvents
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

private val interfaceThread =
    Executors.newSingleThreadExecutor { Thread(it, "ui").apply { isDaemon = true } }

/** Runs something on the thread that stands for the one of the interface. */
fun <T> onUi(work: () -> T): T = interfaceThread.submit(Callable { work() }).get()

/** What something that is asked in the background gives. */
fun <T> inBackground(ask: ((T) -> Unit) -> Unit): T {
    val answer = CompletableFuture<T>()
    onUi { ask { answer.complete(it) } }
    return answer.get(20, TimeUnit.SECONDS)
}

/** The same, but nobody waits for the end. */
fun runOnUi(work: () -> Unit) = interfaceThread.execute(work)

/**
 * The program without its window: a project in a new folder and a provider that answers as the test
 * says.
 */
class Bench(val provider: FakeProvider, processes: ProcessLauncher = UserProcesses()) {
    val home: Path = Files.createTempDirectory("agent-home")
    val dir: Path = Files.createTempDirectory("agent-project").toRealPath()
    val services = DesktopServices(home, processes)
    val settings
        get() = services.settings

    val engine = AgentEngine(services)
    val ws: Workspace

    init {
        settings.update { it.copy(baseUrl = provider.url(), model = "glm-5.4", access = "ask") }
        services.providerKeys.setKey(settings.value.connection(null), "test-key")
        ws = workspace(services.projects.open(dir))
        services.events =
            object : ServiceEvents {
                override fun output(project: ProjectInfo, text: String) =
                    interfaceThread.execute { ws.console.print(text) }
            }
        onUi { ws.load() }
    }

    fun workspace(project: ProjectInfo) =
        Workspace(services, engine, project, { interfaceThread.execute(it) }, {})

    fun workspace(folder: Path) = workspace(services.projects.open(folder))

    /** An ordinary conversation. */
    fun talk() = workspace(services.projects.talk())

    /** The list of models of the servers of bb, as the window has it. */
    fun bbModels() =
        BbModelCatalog(
            services,
            { work -> Thread(work).apply { isDaemon = true }.start() },
            { interfaceThread.execute(it) },
            {},
        )

    /** Sends a message and waits for the end of the answer. */
    fun ask(text: String, seconds: Int = 20) {
        onUi { ws.answers.submit(text) }
        waitFor("answer to $text", seconds) { !ws.answers.busy }
    }

    val last: Message
        get() = ws.chat!!.messages.last()

    fun close() {
        onUi { ws.dispose() }
        engine.close()
    }
}
