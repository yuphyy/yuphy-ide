// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.AgentEngine
import yuphy.engine.common.Cancel
import yuphy.engine.llm.CodexCatalog
import yuphy.engine.llm.EndpointFactory
import yuphy.engine.llm.LlmClient
import yuphy.engine.llm.LlmException
import yuphy.engine.llm.Provider
import yuphy.engine.process.ProcessLauncher

internal fun codexModelTests() {
    val settings = Settings(baseUrl = Provider.CODEX, model = "manual", extraModels = "old")
    test("Codex CLI: listing is a bounded read in an empty folder without a prompt or key") {
        val cli = CatalogCli()
        val endpoint = EndpointFactory.create(settings.config(), "private", "manual", "")
        same(listOf("default", "visible"), LlmClient(null, cli).models(endpoint, Cancel()))
        same(2, cli.commands.size)
        yes(cli.commands.all { "exec" !in it && "private" !in it })
        yes(cli.folders.all { !Files.exists(it) })
        yes(cli.processes.all { it.input.size() == 0 })
    }

    test("Codex CLI: missing install, sign-in, unsupported command, oversized output and timeout") {
        for ((mode, message) in
            listOf(
                "missing" to "codex --version",
                "signed-out" to "codex login",
                "unsupported" to "@openai/codex",
                "oversized" to "@openai/codex",
                "timeout" to "Codex CLI",
                "malformed" to "@openai/codex",
            )) {
            val cli = CatalogCli(mode)
            val error = runCatching { CodexCatalog.load(cli, Cancel()) }.exceptionOrNull()
            yes(error is LlmException, mode)
            val text = error?.message.orEmpty()
            yes("private" !in text && message in text, text)
            same(if (mode == "missing" || mode == "signed-out") 1 else 2, cli.commands.size)
            yes(cli.folders.all { !Files.exists(it) })
            yes(cli.processes.none { it.isAlive })
        }
    }

    test(
        "Codex CLI: the settings draft ignores late reads and permits a retry after cancellation"
    ) {
        val cli = CatalogCli("wait")
        val services = DesktopServices(Files.createTempDirectory("codex catalog "), cli)
        val engine = AgentEngine(services)
        val app = App(services, engine)
        var connection = settings.connection(null)
        val check =
            ProviderCheck(
                app,
                { ConnectionCheckInput(settings.config(connection), "private", connection) },
                { connection = it },
            )
        try {
            yes(cli.commands.isEmpty())
            window {
                check.loadCodex()
                check.loadCodex()
                yes(check.busy && check.loadingCodex && check.verdict?.good == null)
            }
            val waiting = cli.waiting.get(10, TimeUnit.SECONDS)
            window { check.cancelCodex() }
            waitFor("cancelled Codex listing") { window { !waiting.isAlive && !check.busy } }
            same(2, cli.commands.size)
            cli.mode = "ok"
            window {
                check.loadCodex()
                connection = connection.copy(model = "my-change")
            }
            waitFor("late Codex listing") { window { !check.busy } }
            yes(!check.pickingCodex && connection.codexModels.isEmpty())
            window {
                check.loadCodex()
                connection = connection.copy(extraModels = "new")
            }
            waitFor("loaded Codex models") { window { !check.busy } }
            yes(check.pickingCodex)
            same("my-change", connection.model)
            same("new", connection.extraModels)
            same("Visible", connection.codexModels.single().label())
            same("visible", connection.pickCodex("visible").model)
            val loaded = connection
            cli.mode = "malformed"
            window {
                check.pickingCodex = false
                check.loadCodex()
            }
            waitFor("failed Codex refresh") { window { !check.busy } }
            yes(check.verdict?.good == false && !check.pickingCodex)
            same(loaded, connection)
        } finally {
            window { check.cancelCodex() }
            engine.close()
        }
    }
}

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}

private class CatalogCli(@Volatile var mode: String = "ok") : ProcessLauncher by UserProcesses() {
    val commands = mutableListOf<List<String>>()
    val folders = mutableListOf<Path>()
    val processes = mutableListOf<CatalogProcess>()
    val waiting = CompletableFuture<CatalogProcess>()

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        yes(env.isEmpty() && Files.list(workDir).use { it.findAny().isEmpty })
        folders.add(workDir)
        commands.add(command)
        val process =
            when (command) {
                listOf("codex", "login", "status") -> {
                    if (mode == "missing") throw IOException("private path")
                    CatalogProcess("private", if (mode == "signed-out") 1 else 0)
                }
                listOf(
                    "codex",
                    "debug",
                    "models",
                    "-c",
                    "analytics.enabled=false",
                    "-c",
                    "check_for_update_on_startup=false",
                ) ->
                    when (mode) {
                        "unsupported" -> CatalogProcess("private", 2)
                        "malformed" -> CatalogProcess("private")
                        "oversized" -> CatalogProcess(" ".repeat(8 shl 20) + CATALOG)
                        "timeout" -> CatalogProcess("", hang = true, timeout = true)
                        "wait" -> CatalogProcess("", hang = true).also { waiting.complete(it) }
                        else -> CatalogProcess(CATALOG)
                    }
                else -> error("unexpected CLI command")
            }
        processes.add(process)
        return process
    }

    private companion object {
        const val CATALOG =
            """{"models":[{"slug":"visible","visibility":"list","display_name":"Visible","description":"private"}]}"""
    }
}

private class CatalogProcess(
    private val output: String,
    private val code: Int = 0,
    hang: Boolean = false,
    private val timeout: Boolean = false,
) : Process() {
    private val stopped = CountDownLatch(if (hang) 1 else 0)
    val input = ByteArrayOutputStream()

    override fun getInputStream() = output.byteInputStream()

    override fun getErrorStream() = "private sign-in details".byteInputStream()

    override fun getOutputStream() = input

    override fun waitFor(): Int {
        stopped.await()
        return code
    }

    override fun waitFor(time: Long, unit: TimeUnit): Boolean =
        !timeout && stopped.await(time, unit)

    override fun exitValue(): Int =
        if (stopped.count == 0L) code else throw IllegalThreadStateException()

    override fun destroy() = stopped.countDown()
}
