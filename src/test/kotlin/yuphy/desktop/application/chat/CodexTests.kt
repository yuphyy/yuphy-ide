// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.application.project.requestText
import yuphy.desktop.application.project.reviewersForTrial
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.engine.AgentEngine
import yuphy.engine.api.CodexModel
import yuphy.engine.common.Cancel
import yuphy.engine.llm.*
import yuphy.engine.process.ProcessLauncher

internal fun codexTests() {
    val settings = Settings(baseUrl = Provider.CODEX, model = Provider.CODEX_DEFAULT)
    test("Codex CLI: a local preset with no HTTP credentials, safe arguments and token counts") {
        val fake = FakeCodex("reply")
        val host = DesktopServices(Files.createTempDirectory("codex-check"), fake)
        val connection = settings.connection(null)
        yes(connection.ready && connection.codex)
        same("codex", Provider.byUrl(connection.baseUrl).id())
        same(null, Provider.normalize(connection.baseUrl))
        same("", host.providerKeys.keyFor(connection, listOf(connection)))
        val endpoint = EndpointFactory.create(settings.config(), "private", "gpt-5.4", "high")
        same("", endpoint.key())
        val result =
            LlmClient(host.httpClient(), host)
                .chat(
                    endpoint,
                    listOf(ChatMessage.of("user", "Проверка\nsk-" + "a".repeat(32))),
                    null,
                    AnswerListener.SILENT,
                    Cancel(),
                )
        same("Готово", result.text)
        same(12, result.promptTokens)
        same(4, result.completionTokens)
        same(16, result.totalTokens)
        val args = fake.commands.single()
        yes("gpt-5.4" in args && "model_reasoning_effort=high" in args)
        yes(!Files.exists(fake.folders.single()))
        for (name in listOf("--help", "foo&bar", "%COMSPEC%")) {
            val error =
                runCatching {
                        LlmClient(host.httpClient(), host)
                            .chat(
                                endpoint.copyModel(name),
                                emptyList(),
                                null,
                                AnswerListener.SILENT,
                                Cancel(),
                            )
                    }
                    .exceptionOrNull()
            yes(error is LlmException)
        }
        same(1, fake.commands.size)
    }

    test("Codex CLI: save the catalog and send the chosen ID and xhigh level from chat") {
        val fake = FakeCodex("reply")
        val home = Files.createTempDirectory("codex модели ")
        val host = DesktopServices(home, fake)
        val connection =
            settings.connection(null).copy(model = "manual", extraModels = "mine | My model")
        val catalog =
            listOf(
                CodexModel("new-id", "Display Name", listOf("high", "xhigh"), "high"),
                CodexModel("other-id", "Other", listOf("low"), "low"),
            )
        val loaded = connection.withCodexModels(catalog)
        same(connection.model, loaded.model)
        same(connection.extraModels, loaded.extraModels)
        val chosen = loaded.pickCodex("other-id")
        same(
            listOf("other-id", "mine", "manual", "default", "new-id"),
            chosen.models().map { it.id() },
        )
        same("My model", chosen.models()[1].label())
        val duplicate = loaded.copy(extraModels = "new-id\nother-id | Personal")
        same(
            listOf("manual", "Display Name", "Personal", "Codex CLI"),
            duplicate.models().map { it.label() },
        )
        same("other-id", chosen.withCodexModels(catalog.take(1)).model)
        host.settings.update { settings.withConnections(listOf(chosen)) }
        same(chosen, SettingsFile(home).value.connection(null))
        val legacy =
            SettingsFile.fromJson(
                """{"model":"default","baseUrl":"codex://local","more":[{"id":"old","model":"a","baseUrl":"codex://local"}]}"""
            )
        yes(legacy.connections().all { it.codexModels.isEmpty() })
        val engine = AgentEngine(host)
        val w = Workspace(host, engine, host.projects.talk(), ::runOnUi, {})
        try {
            onUi {
                w.load()
                val item = w.selection.models().single { it.label == "Display Name" }
                same("new-id", item.model)
                w.selection.use(item)
                same(listOf("", "high", "xhigh"), w.selection.efforts().map { it.value() })
                w.selection.choose(effort = "xhigh")
                same("xhigh", w.selection.effort)
                w.answers.submit("Проверка")
            }
            waitFor("a saved Codex model") { !w.answers.busy }
            same(null, w.chat!!.messages.last().error)
            val args = fake.commands.single()
            same("new-id", args[args.indexOf("--model") + 1])
            yes("model_reasoning_effort=xhigh" in args && "Display Name" !in args)
            onUi {
                w.selection.use(w.selection.models().first())
                same("", w.selection.effort)
                same(listOf("", "low"), w.selection.efforts().map { it.value() })
            }
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("Codex CLI: typed spelling uses one catalog ID and xhigh all the way to exec") {
        val alias = "GPT-6.3-Astra"
        val id = "gpt-6.3-astra"
        val entry = CodexModel(id, alias, listOf("low", "xhigh", "ultra"), "low")
        val connection =
            settings
                .connection(null)
                .copy(model = alias, effort = "low")
                .withCodexModels(listOf(entry))
        same(listOf("", "low", "xhigh", "ultra"), connection.efforts().map { it.value() })
        same(listOf(""), connection.efforts("default").map { it.value() })
        val fake = FakeCodex("reply")
        val host = DesktopServices(Files.createTempDirectory("alias"), fake)
        val engine = AgentEngine(host)
        val w = Workspace(host, engine, host.projects.talk(), ::runOnUi, {})
        try {
            host.settings.update { settings.withConnections(listOf(connection)) }
            onUi {
                w.load()
                w.selection.choose(effort = "xhigh")
                w.answers.submit("Проверка")
            }
            waitFor("Codex alias") { !w.answers.busy }
            same(null, w.chat!!.messages.last().error)
            val args = fake.commands.single()
            same(id, args[args.indexOf("--model") + 1])
            yes("model_reasoning_effort=xhigh" in args)
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("Codex CLI: refresh cannot redirect a saved model to default when the slug disappears") {
        val fake = FakeCodex("reply")
        val host = DesktopServices(Files.createTempDirectory("saved"), fake)
        val old =
            settings.copy(
                mainId = "main",
                mainModel = "named",
                mainEffort = "xhigh",
                codexModels = listOf(CodexModel("named", "Named", listOf("xhigh"), "xhigh")),
            )
        host.settings.update { old }
        val engine = AgentEngine(host)
        val w = Workspace(host, engine, host.projects.talk(), ::runOnUi, {})
        try {
            onUi {
                w.load()
                w.selection.use(w.selection.models().single { it.model == "named" })
                w.selection.choose(effort = "xhigh")
                host.settings.update { old.copy(codexModels = emptyList()) }
                w.selection.settingsChanged()
                same("named", host.settings.value.main().model)
                same("named", w.selection.modelId)
                same("named", w.selection.models().single { it.chosen }.model)
                w.answers.submit("Проверка")
            }
            waitFor("manual Codex selection") { !w.answers.busy }
            val args = fake.commands.single()
            same("named", args[args.indexOf("--model") + 1])
            yes("model_reasoning_effort=xhigh" in args)
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test(
        "Codex CLI: reviewer keeps its own verified slug and level without inheriting chat reasoning"
    ) {
        val fake = FakeCodex("review")
        val host = DesktopServices(Files.createTempDirectory("reviewer"), fake)
        val entry = CodexModel("model-id", "Sample", listOf("low", "xhigh", "max"), "low")
        host.settings.update {
            settings.copy(model = "MODEL-ID", effort = "xhigh", codexModels = listOf(entry))
        }
        val target =
            host.settings.value.reviewersForTrial().single {
                it.team == null && it.model == "MODEL-ID"
            }
        val problem =
            runCatching { target.requestText(host, "Inspect", "Data", Cancel(), effort = "medium") }
                .exceptionOrNull()
        yes(problem is LlmException && fake.commands.isEmpty())
        target.requestText(host, "Inspect", "Data", Cancel(), effort = "max")
        val args = fake.commands.single()
        same("model-id", args[args.indexOf("--model") + 1])
        yes("model_reasoning_effort=max" in args && "model_reasoning_effort=xhigh" !in args)
    }

    test("Codex CLI: a corrupt catalog cannot hide any saved connections or manual models") {
        for (bad in
            listOf(
                "null",
                "[]",
                "[null]",
                "{}",
                """[{"id":"private"}]""",
                """[{"id":"x","efforts":123}]""",
            )) {
            val saved =
                SettingsFile.fromJson(
                    """{"model":"manual","extraModels":"other","baseUrl":"codex://local","codexModels":$bad,
                "more":[{"id":"second","model":"manual-b","baseUrl":"codex://local","codexModels":$bad}]}"""
                )
            same(listOf("manual", "manual-b"), saved.connections().map { it.model })
            yes(saved.connections().all { it.codexModels.isEmpty() })
            same(
                listOf("manual", "other", "default"),
                saved.connections().first().models().map { it.id() },
            )
        }
    }

    test("Codex CLI: errors stay private and partial or unavailable calls cannot run") {
        for (scenario in listOf("denied", "missing-model", "incomplete", "foreign", "empty")) {
            val fake = FakeCodex(scenario)
            val host = DesktopServices(Files.createTempDirectory("codex-error"), fake)
            val outcome = ConnectionCheck.run(host.httpClient(), settings.config(), "", host)
            yes(!outcome.ok() && "private" !in outcome.text(), outcome.text())
            if (scenario == "denied") yes("codex login" in outcome.text())
            if (scenario == "missing-model")
                yes("default" in outcome.text() && outcome.baseUrl() == null)
            same(1, fake.commands.size)
        }
    }

    test("Codex CLI: stopping an answer stops its process") {
        val fake = FakeCodex("wait")
        val host = DesktopServices(Files.createTempDirectory("codex-stop"), fake)
        val cancel = Cancel()
        val result =
            CompletableFuture.supplyAsync {
                runCatching {
                        LlmClient(host.httpClient(), host)
                            .chat(
                                EndpointFactory.create(settings.config(), "", "default", ""),
                                listOf(ChatMessage.of("user", "Stop")),
                                null,
                                AnswerListener.SILENT,
                                cancel,
                            )
                    }
                    .exceptionOrNull()
            }
        val process = fake.started.get(10, TimeUnit.SECONDS)
        cancel.cancel()
        yes(result.get(10, TimeUnit.SECONDS) is Cancel.Cancelled)
        yes(!process.isAlive)
    }

    test("Codex CLI: the IDE controls edits, history, undo and read-only access") {
        val fake = FakeCodex("write", "follow", "write")
        val host = DesktopServices(Files.createTempDirectory("codex-project"), fake)
        host.settings.update { settings }
        val engine = AgentEngine(host)
        val dir = Files.createTempDirectory("проверка cli ")
        val w = Workspace(host, engine, host.projects.open(dir), ::runOnUi, {})
        val file = dir.resolve("notes.txt")
        try {
            onUi {
                w.load()
                w.selection.choose(access = "edit")
                w.answers.submit("Проверка")
            }
            waitFor("a Codex answer") { !w.answers.busy }
            val answer = w.chat!!.messages.last()
            same(null, answer.error)
            same("Готово", answer.plain.trim())
            same("notes", Files.readString(file))
            yes(fake.commands.all { "--model" !in it })
            onUi { w.changes.revert(w.chat!!, answer.edited) }
            waitFor("undo") { !Files.exists(file) }
            onUi {
                w.selection.choose(access = "read")
                w.answers.submit("Again")
            }
            waitFor("read only") { !w.answers.busy }
            yes(w.chat!!.messages.last().error != null && !Files.exists(file))
            same(3, fake.commands.size)
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }
}

private fun Endpoint.copyModel(name: String) =
    Endpoint(baseUrl(), key(), name, effort(), maxTokens(), extraHeaders(), extraParams())

private class FakeCodex(
    vararg val replies: String,
    private val delegate: ProcessLauncher = UserProcesses(),
) : ProcessLauncher by delegate {
    val commands = mutableListOf<List<String>>()
    val folders = mutableListOf<Path>()
    val started = CompletableFuture<Process>()

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if (command.first() != "codex") return delegate.startSeparate(command, env, workDir)
        val scenario = replies[commands.size]
        commands.add(command)
        folders.add(workDir)
        yes(command.take(2) == listOf("codex", "exec") && command.last() == "-")
        yes(
            listOf(
                    "--ignore-user-config",
                    "--ephemeral",
                    "--json",
                    "read-only",
                    "features.shell_tool=false",
                    "features.hooks=false",
                    "features.apps=false",
                    "web_search=disabled",
                )
                .all { it in command }
        )
        yes(command.none { "private" in it || "Проверка" in it })
        yes(env.isEmpty())
        val schema =
            Files.readString(workDir.resolve(command[command.indexOf("--output-schema") + 1]))
        yes(JsonParser.parseString(schema).asJsonObject.has("required"))
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val path =
            listOf(CodexStub::class.java, Unit::class.java, JsonParser::class.java).joinToString(
                File.pathSeparator
            ) {
                Path.of(it.protectionDomain.codeSource.location.toURI()).toString()
            }
        return delegate
            .startSeparate(
                listOf(
                    java,
                    "-Dstdout.encoding=UTF-8",
                    "-cp",
                    path,
                    CodexStub::class.java.name,
                    scenario,
                ),
                env,
                workDir,
            )
            .also { started.complete(it) }
    }
}

internal object CodexStub {
    @JvmStatic
    fun main(args: Array<String>) {
        val input = System.`in`.readAllBytes().toString(Charsets.UTF_8)
        check("a".repeat(32) !in input)
        val scenario = args.single()
        when (scenario) {
            "wait" -> Thread.sleep(30000)
            "missing-model" -> {
                println("""{"type":"turn.failed","error":{"message":"model_not_found private"}}""")
                kotlin.system.exitProcess(1)
            }
            "denied" -> {
                System.err.println("401 private")
                kotlin.system.exitProcess(1)
            }
            "follow" -> check("Проверка" in input && "tool_call_id" in input)
            "reply" -> check("Проверка" in input)
            "empty" -> return
        }
        val result =
            when (scenario) {
                "write",
                "foreign" ->
                    """{"text":"","calls":[{"name":"Write","arguments":"{\"file_path\":\"notes.txt\",\"content\":\"notes\"}"}]}"""
                else -> """{"text":"Готово","calls":[]}"""
            }
        val item =
            JsonObject().apply {
                addProperty("type", "agent_message")
                addProperty("text", result)
            }
        println("""{"type":"item.completed","item":$item}""")
        if (scenario != "incomplete")
            println("""{"type":"turn.completed","usage":{"input_tokens":12,"output_tokens":4}}""")
    }
}
