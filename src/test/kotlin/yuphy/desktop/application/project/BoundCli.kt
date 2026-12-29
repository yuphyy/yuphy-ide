// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.*
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.domain.bb.*

/** A CLI boundary for the worktree tests. Writes only to the real checkout selected by ID. */
internal class BoundCli(val job: WorkTask, val name: String) {
    val server =
        BbServer(
            id = "connection-$name",
            ssh = false,
            agent = "codex",
            model = "model-$name",
            machine = "host-$name",
            project = "p",
        )
    val calls = CopyOnWriteArrayList<List<String>>()
    val prompts = CopyOnWriteArrayList<String>()
    val spawn
        get() = calls.count { it.take(2) == listOf("thread", "spawn") }

    @Volatile var issue = ""
    @Volatile var running = false
    @Volatile var stopped = false
    @Volatile var shown = false
    val dropLog = AtomicBoolean(false)
    private val path
        get() = Gson().toJson(job.path)

    private var mode = "accept-edits"

    private fun environment() =
        """{"id":"env-$name","hostId":"host-$name","projectId":"p","path":$path,
        "lifecycle":{"phase":"active"},"hostLifecycle":"active",
        "branchName":"${job.branch}","status":"ready","additionalPaths":[],"isGitRepo":true,"isWorktree":true}"""

    private fun thread() =
        """{"id":"thread-$name","status":"${if(running && !stopped) "running" else "idle"}",
        "projectId":"p","providerId":"codex","environmentId":"env-$name"}"""

    private fun execute(args: List<String>, input: String?): String {
        calls.add(args)
        val command = args.take(2).joinToString(" ")
        if (command != "thread spawn") check(input == null)
        return when (command) {
            "--version" -> if (name == "A") "0.51.0" else "0.52.1"
            "status --json" -> """{"serverId":"server-$name"}"""
            "settings version" -> """{"currentVersion":"0.52.1"}"""
            "machine list" -> """[{"id":"host-$name","type":"persistent","status":"connected"}]"""
            "environment list" -> {
                val entry = JsonParser.parseString(environment()).asJsonObject
                if (issue == "before-removal") entry.addProperty("hostLifecycle", "removing")
                if (issue == "before-teardown")
                    entry.getAsJsonObject("lifecycle").addProperty("phase", "teardown")
                "[$entry]"
            }
            "project folder" -> "[]"
            "environment repos" ->
                """{"repos":[{"source":"main","path":$path,"rootPath":$path}],"truncated":false}"""
            "thread spawn" -> {
                prompts.add(checkNotNull(input))
                check(
                    args.last() == "--json" &&
                        args.takeLast(3).take(2) == listOf("--prompt-file", "-")
                )
                check("--machine" !in args && "--host" !in args && "--new-environment" !in args)
                check(args[args.indexOf("--environment") + 1] == "env-$name")
                check(args[args.indexOf("--model") + 1] == server.model)
                mode = args[args.indexOf("--permission-mode") + 1]
                Files.writeString(job.dir.resolve("Example.kt"), "result-$name")
                if (issue == "unknown") throw BbException("unknown option", "unknown_option")
                if (issue == "foreign-spawn") thread().replace("env-$name", "another") else thread()
            }
            "thread show" -> {
                check(args[2] == "thread-$name")
                shown = true
                val response =
                    JsonParser.parseString(
                            """{"thread":${thread()},"workEnvironments":[],
                    "environment":${environment()},"executionOptions":{"permissionMode":"$mode","model":"${server.model}"}}"""
                        )
                        .asJsonObject
                val details = response.getAsJsonObject("thread")
                for (key in listOf("queuedMessageCount", "activeBackgroundAgentCount")) {
                    when (issue) {
                        key -> details.addProperty(key, 1)
                        "text-$key" -> details.addProperty(key, "0")
                        "absent-$key" -> details.remove(key)
                        else -> details.addProperty(key, 0)
                    }
                }
                if (issue in listOf("archivedAt", "deletedAt")) details.addProperty(issue, 123L)
                val folder = response.getAsJsonObject("environment")
                when (issue) {
                    "hostId",
                    "branchName",
                    "path",
                    "id" -> folder.addProperty(issue, "other")
                    "missing" -> folder.remove("hostId")
                    "host-removal" -> folder.addProperty("hostLifecycle", "removing")
                    "teardown" ->
                        folder.getAsJsonObject("lifecycle").addProperty("phase", "teardown")
                    "isGitRepo",
                    "isWorktree" -> folder.addProperty(issue, false)
                    "absent-isGitRepo",
                    "absent-isWorktree" -> folder.remove(issue.substringAfter('-'))
                    "text-isGitRepo",
                    "text-isWorktree" -> folder.addProperty(issue.substringAfter('-'), "true")
                    "permissions" ->
                        response
                            .getAsJsonObject("executionOptions")
                            .addProperty("permissionMode", "full")
                    "other-model" ->
                        response.getAsJsonObject("executionOptions").addProperty("model", "another")
                    "extra" ->
                        response
                            .getAsJsonArray("workEnvironments")
                            .add(JsonObject().apply { addProperty("id", "another") })
                    "missing-mode" -> response.remove("executionOptions")
                    "threadId" -> response.getAsJsonObject("thread").addProperty("id", "other")
                }
                response.toString()
            }
            "thread log" -> {
                check(shown && args[2] == "thread-$name")
                if (dropLog.compareAndSet(true, false)) throw ConnectionLostException("lost")
                val after = args[args.indexOf("--after-seq") + 1].toInt()
                if (after > 0 && issue == "disconnect") throw BbException("private output")
                fun row(n: Int, type: String, body: String) =
                    """{"threadId":"thread-$name","id":"e$n","seq":$n,"type":"$type","data":{$body}}"""
                val records =
                    mutableListOf(
                        row(1, "turn/started", ""),
                        row(
                            2,
                            "item/agentMessage/delta",
                            """"itemId":"msg","delta":"reply-$name"""",
                        ),
                    )
                if (issue == "foreign-event")
                    records[1] = records[1].replace("thread-$name", "thread-other")
                if (issue == "repeated") records.add(records.last())
                if (!running || stopped)
                    records.add(
                        row(
                            3,
                            "turn/completed",
                            """"status":"${if(stopped)"interrupted" else "completed"}"""",
                        )
                    )
                records.drop(after).joinToString(",", "[", "]")
            }
            "thread stop" -> {
                check(args[2] == "thread-$name")
                stopped = true
                """{"ok":true,"threadId":"thread-$name","progress":"in-progress"}"""
            }
            else -> error(args)
        }
    }

    fun client() =
        object : BbClient(server, emptySet()) {
            override val bb = listOf("bb")

            override fun run(
                words: List<String>,
                input: String?,
                env: Map<String, String>,
                dir: String?,
                seconds: Int,
            ): Output {
                check(env.isEmpty() && dir == null)
                return Output(0, execute(words.drop(1), input).toByteArray(), "")
            }

            override fun close() = Unit

            override fun script(text: String, task: BbTask?) = error("no scripts")

            override fun put(bytes: ByteArray, folder: String) = error("no upload")

            override fun hand(file: Path) = error("no transfer")

            override fun source(task: BbTask) = error("no fetch")

            override fun call(plugin: String, method: String, input: JsonObject, seconds: Int) =
                error("no plugin")
        }
}
