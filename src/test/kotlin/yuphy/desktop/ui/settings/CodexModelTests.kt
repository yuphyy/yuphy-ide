// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import com.google.gson.JsonObject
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
import yuphy.engine.llm.AnswerListener
import yuphy.engine.llm.ChatMessage
import yuphy.engine.llm.CodexCatalog
import yuphy.engine.llm.ConnectionCheck
import yuphy.engine.llm.EndpointFactory
import yuphy.engine.llm.LlmClient
import yuphy.engine.llm.LlmException
import yuphy.engine.llm.Provider
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.llm.RequestBudget
import yuphy.engine.process.ProcessLauncher

internal fun codexModelTests() {
    test(
        "Responses opt-in survives a restart, never enables PDF for other models or old settings"
    ) {
        val old =
            yuphy.desktop.infrastructure.settings.SettingsFile.fromJson(
                """{"baseUrl":"http://localhost/v1","model":"chat","more":[{"id":"old","model":"first","baseUrl":"http://localhost/v1"}]}"""
            )
        yes(old.connections().all { !old.config(it).responses().enabled() })
        val new =
            old.connections().map {
                it.copy(responses = true, pdfModel = it.model, pdfGraphics = true)
            }
        val saved = old.withConnections(new)
        val reloaded =
            yuphy.desktop.infrastructure.settings.SettingsFile.fromJson(
                com.google.gson.Gson().toJson(saved)
            )
        yes(reloaded.connections() == new)
        for (one in new) {
            val config = reloaded.config(one)
            val ep = EndpointFactory.create(config, "", one.model, "")
            val profile = ProviderProfile.describe(config, ep)
            yes(profile.identity().protocol() == ProviderProfile.Protocol.RESPONSES)
            yes(profile.supports(ProviderProfile.Feature.PDF_GRAPHICS))
            yes(!profile.supports(ProviderProfile.Feature.WORD_GRAPHICS))
            val other = EndpointFactory.create(config, "", "other", "")
            yes(!ProviderProfile.describe(config, other).supports(ProviderProfile.Feature.PDF))
            yes(!profile.matches(other))
            yes(capabilityNotes(saved, one).isNotEmpty())
        }
    }
    val settings = Settings(baseUrl = Provider.CODEX, model = "manual", extraModels = "old")
    test(
        "connection capabilities are local and CLI accounting counts launches, never inferred sends"
    ) {
        val one = settings.connection(null).copy(model = "default", id = "active")
        val notes = capabilityNotes(settings, one)
        yes(notes.size >= 5 && notes.none { it.contains("active") })
        val cli = CatalogCli("text")
        val service = DesktopServices(Files.createTempDirectory("capabilities"), cli)
        val config = settings.config(one)
        val endpoint = EndpointFactory.create(config, "", "default", "")
        val snapshot = ProviderProfile.describe(config, endpoint)
        yes(snapshot.identity().delegated())
        same("active", snapshot.identity().connection())
        val budget = RequestBudget(snapshot, 1, 100000) { true }
        val client = LlmClient(service.httpClient(), cli)
        val messages = listOf(ChatMessage.of("user", "test"))
        same(0, cli.commands.size)
        client.request(endpoint, messages, null, AnswerListener.SILENT, Cancel(), budget)
        same(1, budget.launches())
        same(0, budget.httpAttempts())
        same(LlmClient.preparedBytes(endpoint, messages, null), budget.bytes())
        yes("--model" !in cli.commands.single())
        val exceeded = runCatching {
            client.request(endpoint, messages, null, AnswerListener.SILENT, Cancel(), budget)
        }
        yes(exceeded.exceptionOrNull() is LlmException)
        same(1, cli.commands.size)
    }
    test(
        "Codex CLI: a successful probe requires one exact check call, without logging the answer"
    ) {
        val cli = CatalogCli()
        val host = DesktopServices(Files.createTempDirectory("probe"), cli)
        for (case in
            listOf(
                "ok",
                "wrong",
                "extra",
                "duplicate",
                "two",
                "loose",
                "text",
                "permission",
                "tls",
                "warning",
            )) {
            cli.mode = case
            val result = ConnectionCheck.run(host.httpClient(), settings.config(), "", host)
            same(case == "ok", result.ok())
            yes("private" !in result.text())
            if (case == "permission") yes("permission" in result.text().lowercase(), result.text())
            if (case == "tls") yes("TLS" in result.text(), result.text())
            if (case == "warning") yes("network" in result.text().lowercase(), result.text())
        }
        same(10, cli.commands.size)
        yes(cli.folders.all { !Files.exists(it) })
    }

    test("Codex CLI: stopping a connection check terminates the process and ignores late output") {
        val cli = CatalogCli("wait")
        val host = DesktopServices(Files.createTempDirectory("probe-stop"), cli)
        val engine = AgentEngine(host)
        var connection = settings.connection(null)
        val check =
            ProviderCheck(
                App(host, engine),
                { ConnectionCheckInput(settings.config(connection), "", connection) },
                {},
            )
        try {
            window {
                check.run()
                check.run()
            }
            val waiting = cli.waiting.get(10, TimeUnit.SECONDS)
            window { check.cancelCodex() }
            waitFor("check stopped", 4) { window { !check.busy && !waiting.isAlive } }
            same(1, cli.commands.size)
            cli.mode = "ok"
            window {
                check.run()
                connection = connection.copy(effort = "high")
            }
            waitFor("check complete") { window { !check.busy } }
            yes(window { check.verdict?.good != true })
            window { check.run() }
            waitFor("manual check complete") { window { !check.busy } }
            yes(window { check.verdict?.good == true })
            same(3, cli.commands.size)
        } finally {
            window { check.cancelCodex() }
            cli.processes.toList().forEach { it.destroyForcibly() }
            engine.close()
        }
    }

    test("Codex CLI: refresh from chat updates only the selected connection and never runs exec") {
        val cli = CatalogCli()
        val host = DesktopServices(Files.createTempDirectory("chat-catalog"), cli)
        val other = settings.connection(null).copy(id = "second")
        host.settings.update { settings.copy(more = listOf(other)) }
        val app = App(host, AgentEngine(host))
        try {
            val before = app.settings.connection(null)
            window {
                app.codexModels.refresh(before)
                app.codexModels.refresh(before)
            }
            waitFor("catalog in chat") { window { !app.codexModels.busy } }
            val loaded = app.settings.connection(null)
            same("visible", loaded.codexModels.single().id())
            same(before.model, loaded.model)
            same(other, app.settings.connection("second"))
            cli.mode = "malformed"
            window { app.codexModels.refresh(loaded) }
            waitFor("retained after failure") { window { !app.codexModels.busy } }
            same(loaded, host.settings.value.connection(null))
            cli.mode = "wait"
            window { app.codexModels.refresh(loaded) }
            cli.waiting.get(10, TimeUnit.SECONDS)
            window { app.update { it.copy(model = "changed", codexModels = emptyList()) } }
            window { app.codexModels.stop() }
            same("changed", app.settings.model)
            yes(app.settings.codexModels.isEmpty())
            same(6, cli.commands.size)
            yes(cli.commands.none { "exec" in it })
        } finally {
            window { app.stop() }
            cli.processes.toList().forEach { it.destroyForcibly() }
        }
    }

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
            cli.mode = "forbidden"
            window { check.loadCodex() }
            waitFor("refused catalog") { window { !check.busy } }
            val marks = window { app.codexChecks.discovery() }
            yes(
                marks.indexOf("confirmed") >= 0 &&
                    marks.indexOf("failed") > marks.indexOf("confirmed"),
                marks,
            )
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
        if (command.take(2) == listOf("codex", "exec")) {
            yes(env.isEmpty() && Files.exists(workDir.resolve("reply.json")))
            folders.add(workDir)
            commands.add(command)
            val process = probe()
            processes.add(process)
            if (mode == "wait") waiting.complete(process)
            return process
        }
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
                        "forbidden" -> CatalogProcess("", 1, errors = "status 403 private")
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

    private fun probe(): CatalogProcess {
        if (mode == "warning")
            return CatalogProcess(
                "",
                1,
                errors =
                    "WARNING: proceeding, even though we could not create PATH aliases: Access is denied. (os error 5)\nerror sending request private",
            )

        if (mode == "permission" || mode == "tls") {
            val issue = if (mode == "permission") "os error 5" else "UnknownIssuer"
            return CatalogProcess(
                """{"type":"turn.failed","error":{"message":"$issue private"}}""",
                1,
            )
        }
        val args =
            when (mode) {
                "wrong" -> """{"word":"private"}"""
                "extra" -> """{"word":"ok","more":"private"}"""
                "duplicate" -> """{"word":"private","word":"ok"}"""
                "loose" -> """{word:'ok'}"""
                else -> """{"word":"ok"}"""
            }
        val call =
            JsonObject().apply {
                addProperty("name", "check")
                addProperty("arguments", args)
            }
        val calls =
            when (mode) {
                "two" -> "$call,$call"
                "text" -> ""
                else -> call.toString()
            }
        val item =
            JsonObject().apply {
                addProperty("type", "agent_message")
                addProperty("text", """{"text":"private","calls":[$calls]}""")
            }
        return CatalogProcess(
            """{"type":"item.completed","item":$item}""" + "\n" + """{"type":"turn.completed"}""",
            hang = mode == "wait",
        )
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
    private val errors: String = "private sign-in details",
) : Process() {
    private val stopped = CountDownLatch(if (hang) 1 else 0)
    val input = ByteArrayOutputStream()

    override fun getInputStream() = output.byteInputStream()

    override fun getErrorStream() = errors.byteInputStream()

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
