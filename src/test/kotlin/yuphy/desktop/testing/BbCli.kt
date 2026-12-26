// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.testing

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.net.URLDecoder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import kotlin.system.exitProcess

/** One JVM per command, with a private folder shared by the commands of one test. */
internal class BbCli(
    private val root: Path,
    private val scenario: String,
    private val args: List<String>,
) {
    companion object {
        @JvmStatic
        fun main(encoded: Array<String>) {
            val args = encoded.map { URLDecoder.decode(it, Charsets.UTF_8) }
            println(BbCli(Path.of(args[0]), args[1], args.drop(2)).answer())
        }
    }

    private val command = args.take(2).joinToString(" ")

    private fun answer(): String =
        when (scenario) {
            "gate" -> gate()
            "diagnostics" -> diagnostics()
            "compat" -> compatibility()
            "steer" -> steering()
            "task",
            "blind" -> task()
            "team",
            "mirror" -> remote()
            else -> error("Unknown scenario $scenario")
        }

    private fun call() {
        Files.writeString(root.resolve("calls"), args.joinToString(" ") + "\n", CREATE, APPEND)
    }

    private fun gate(): String {
        if (
            System.getenv("BB_SERVER_URL") != Files.readString(root.resolve("address")) ||
                System.getenv("BB_SERVER_HEADERS") != """{"x-bb-connect-machine":"pass-1"}"""
        )
            fail("http_401", "HTTP 401: Unauthorized")
        return when (command) {
            "project list" -> {
                val name = Path.of(System.getenv("BB_DATA_DIR")).fileName.toString()
                """[{"id":"p","name":"$name"}]"""
            }
            "terminal run" -> {
                // bb can exit with the terminal's code even when it delivered the whole answer.
                val answer = JsonParser.parseString(terminal.run(args)).asJsonObject
                check(answer["exitCode"].asInt == 0)
                answer.addProperty("exitCode", 143)
                println(answer)
                exitProcess(143)
            }
            else -> fail("unknown_command", "unexpected command")
        }
    }

    private fun diagnostics(): String {
        call()
        return when (command) {
            "--version" -> if (Files.exists(root.resolve("dirty"))) "0.52.0 private" else "0.52.0"
            "project list" ->
                if (Files.exists(root.resolve("denied")))
                    """{"ok":false,"error":{"code":"forbidden","message":"private"}}"""
                else """[{"id":"proj_private","name":"private"}]"""
            "provider list" -> """[{"id":"agent_private","displayName":"private"}]"""
            "machine list" -> """[{"id":"host_private","name":"private"}]"""
            "updates status" -> {
                val version = root.resolve("version")
                if (!Files.exists(version)) fail("unknown_command", "private")
                """{"app":{"currentVersion":${JsonPrimitive(Files.readString(version))},"latestVersion":"0.52.0"},"machines":["private"]}"""
            }
            else -> fail("unknown_command", "unexpected command")
        }
    }

    private fun compatibility(): String {
        call()
        if (Files.deleteIfExists(root.resolve("drop-" + command.replace(' ', '-'))))
            fail("error", "Cannot connect to BB server. Ensure it is running: fetch failed")
        if (command == "thread log" && Files.exists(root.resolve("stale"))) {
            if (Files.readAllLines(root.resolve("calls")).count { it.startsWith("thread log") } > 2)
                fail("error", "asked again")
            return """[{"seq":1,"type":"turn/completed","data":{"status":"completed"}}]"""
        }
        val done = Files.exists(root.resolve("done"))
        return when (command) {
            "thread log" ->
                if (!done || option("--after-seq") != "0") "[]"
                else """[{"seq":1,"type":"turn/completed","data":{"status":"completed"}}]"""
            "thread show" -> {
                if (Files.exists(root.resolve("denied"))) fail("forbidden", "Access denied")
                if (Files.exists(root.resolve("direct"))) missingFields("statusMessage", "string")
                fail("error", "Cannot read properties of undefined (reading 'map')")
            }
            "thread list" -> {
                check(option("--thread") == "thr_live")
                val other = """{"id":"thr_other","status":"error"}"""
                if (Files.exists(root.resolve("missing"))) "[$other]"
                else if (done)
                    """[$other,{"id":"thr_live","status":"idle","environmentId":"env_live"}]"""
                else """[$other,{"id":"thr_live","status":"running","projectId":"proj_live"}]"""
            }
            "environment show" -> {
                check(args[2] == "env_live")
                if (Files.exists(root.resolve("incomplete")))
                    missingFields("additionalPaths", "array")
                if (Files.exists(root.resolve("unrelated"))) missingFields("title", "string")
                val id = if (Files.exists(root.resolve("wrong"))) "env_other" else "env_live"
                val path = JsonPrimitive(root.toString())
                """{"id":"$id","path":$path,"branchName":"work","mergeBaseBranch":"main"}"""
            }
            "environment list" -> environments()
            else -> fail("unknown_command", "unexpected command")
        }
    }

    private fun missingFields(field: String, expected: String): Nothing {
        val issues =
            """[{"code":"invalid_type","path":["$field"],"expected":"$expected","message":"Invalid input: expected $expected, received undefined"}]"""
        fail("error", issues)
    }

    private fun environments(): String {
        check(option("--project") == "proj_personal")
        val limit = option("--limit").toInt()
        val offset = option("--offset").toInt()
        val other = """{"id":"env_other","projectId":"proj_personal","path":"wrong"}"""
        check(offset == 0 || offset == limit)
        if (
            Files.exists(root.resolve("repeated")) ||
                Files.exists(root.resolve("direct")) && offset == 0
        )
            return (1..limit).joinToString(",", "[", "]") { other.replace("env_other", "env_$it") }
        if (Files.exists(root.resolve("absent"))) return "[$other]"
        val project = if (Files.exists(root.resolve("foreign"))) "proj_other" else "proj_personal"
        val path = JsonPrimitive(root.resolve("work").toString())
        return """[$other,{"id":"env_live","projectId":"$project","path":$path,"branchName":"work","mergeBaseBranch":"main"}]"""
    }

    private fun steering(): String {
        call()
        val sent = root.resolve("sent")
        val suffix = if (args.getOrNull(2) == "thr_second") "-second" else ""
        val moved = root.resolve("switch-after-drop")
        if (command == "thread log" && Files.exists(moved)) {
            Files.move(
                moved,
                root.resolve("details"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            fail("error", "Cannot connect to BB server. Ensure it is running: fetch failed")
        }
        return when (command) {
            "thread interactions" -> """{"ok":true}"""
            "thread spawn" -> """{"id":"thr_live","status":"starting"}"""
            "thread show" -> {
                if (Files.exists(root.resolve("slow"))) Thread.sleep(20_000)
                val details = root.resolve("details" + suffix)
                if (Files.exists(details)) return Files.readString(details)
                val status = if (Files.exists(sent)) "idle" else "running"
                """{"thread":{"id":"thr_live","status":"$status"}}"""
            }
            "thread tell" -> {
                check(args[2] == "thr_live" && option("--mode") == "steer-if-supported")
                Files.writeString(sent, words())
                """{"ok":true,"delivery":"sent"}"""
            }
            "thread log" ->
                if (Files.exists(root.resolve("offline"))) fail("unavailable", "offline")
                else if (Files.exists(root.resolve("replay" + suffix)))
                    records(root.resolve("replay" + suffix))
                else if (!Files.exists(sent) || option("--after-seq") != "0") "[]"
                else """[{"seq":1,"type":"turn/completed","data":{"status":"completed"}}]"""
            else -> fail("unknown_command", "unexpected command")
        }
    }

    private fun option(name: String): String {
        val index = args.indexOf(name)
        check(index >= 0) { "Missing $name for $command" }
        return args[index + 1]
    }

    private fun records(file: Path): String {
        val after = option("--after-seq").toLong()
        return Files.readAllLines(file)
            .filter { JsonParser.parseString(it).asJsonObject["seq"].asLong > after }
            .joinToString(",", "[", "]")
    }

    private fun words(): String {
        val file = if (command == "thread spawn") "--prompt-file" else "--message-file"
        if (file !in args) return args.last { it != "--json" }
        if (Files.exists(root.resolve("old"))) fail("unknown_option", "unknown option")
        check(option(file) == "-")
        return System.`in`.bufferedReader().readText()
    }

    private fun fail(code: String, message: String): Nothing {
        println("""{"ok":false,"error":{"code":"$code","message":${JsonPrimitive(message)}}}""")
        exitProcess(1)
    }

    private fun task(): String {
        call()
        val blind = scenario == "blind"
        val branch = if (blind) "bb/blind" else "bb/cart"
        val work = root.resolve(if (blind) "wt2" else "wt")
        val shop = root.resolve("shop")
        val log = root.resolve("log")
        return when (command) {
            "project list" -> {
                val remote = JsonPrimitive(root.resolve("shop.git").toUri().toASCIIString())
                val folder = JsonPrimitive(shop.toString())
                """[{"id":"proj_1","kind":"standard","name":"shop","gitRemoteUrl":$remote,"sources":[{"path":$folder,"isDefault":true}]}]"""
            }
            "thread spawn" -> {
                Files.writeString(root.resolve("words"), words())
                sh(
                    shop,
                    "git",
                    "worktree",
                    "add",
                    "-q",
                    "-b",
                    branch,
                    work.toString(),
                    "origin/main",
                )
                Files.writeString(work.resolve("Cart.java"), "// one\n", APPEND)
                Files.writeString(work.resolve("New.java"), "new\n")
                Files.writeString(log, Files.readString(root.resolve("turn1")))
                """{"id":"thr_1","status":"starting"}"""
            }
            "thread tell" -> {
                Files.writeString(root.resolve("words"), words())
                Files.writeString(work.resolve("Cart.java"), "// two\n", APPEND)
                Files.writeString(log, Files.readString(root.resolve("turn2")), APPEND)
                """{"ok":true,"delivery":"sent","messageSequence":5}"""
            }
            "thread log" -> records(log)
            "thread show" -> {
                val path = JsonPrimitive(if (blind) "/nowhere/wt" else work.toString())
                """{"thread":{"id":"thr_1","status":"idle","projectId":"proj_1"},"executionOptions":{"model":"m"},"environment":{"path":$path,"branchName":"$branch","mergeBaseBranch":"origin/main"}}"""
            }
            else -> fail("unknown_command", "no such command")
        }
    }

    private val team = scenario == "team"
    private val terminal by lazy { BbTestTerminal(root) }

    private fun remote(): String {
        val projects = root.resolve("projects")
        return when (command) {
            "machine list" -> {
                val other =
                    if (team) ""
                    else
                        """{"id":"host_2","name":"pc","status":"connected","machineProviderId":"manual"},"""
                """[$other{"id":"host_1","name":"server","status":"connected","machineProviderId":null}]"""
            }
            "provider list" ->
                """[{"id":"codex","displayName":"Codex","available":true},{"id":"claude-code","displayName":"Claude Code","available":true},{"id":"pi","displayName":"Pi","available":true}]"""
            "provider models" -> models(args[2])
            "project list" -> if (Files.exists(projects)) Files.readString(projects) else "[]"
            "project create" -> {
                if (!team) call()
                Files.writeString(projects, """[{"id":"proj_9","name":"x","sources":[]}]""")
                """{"id":"proj_9"}"""
            }
            "file write" -> {
                val file = terminal.local(args[2])
                Files.createDirectories(file.parent)
                Files.write(file, System.`in`.readBytes())
                """{"outcome":"written"}"""
            }
            "file read" -> {
                val content = JsonPrimitive(Files.readString(terminal.local(args[2])))
                """{"content":$content}"""
            }
            "terminal run" -> terminal.run(args)
            "thread spawn" -> spawn()
            "thread tell" -> {
                work(root.resolve(args[2]))
                """{"ok":true,"delivery":"sent"}"""
            }
            "thread archive" -> {
                call()
                """{"ok":true}"""
            }
            "thread log" -> records(root.resolve("${args[2]}/log"))
            "thread show" -> {
                val id = args[2]
                val path = JsonPrimitive(Files.readString(root.resolve("$id/env")))
                val project = Files.readString(root.resolve("$id/project"))
                """{"thread":{"id":"$id","status":"idle","projectId":"$project"},"executionOptions":{"model":"m"},"environment":{"id":"env_$id","path":$path}}"""
            }
            else -> fail("unknown_command", "no such command")
        }
    }

    private fun models(provider: String): String =
        when (provider) {
            "codex" ->
                """[{"id":"gpt-5.5","model":"gpt-5.5","displayName":"GPT-5.5","supportedReasoningEfforts":[{"reasoningEffort":"low"},{"reasoningEffort":"high"}],"defaultReasoningEffort":"high","isDefault":true},{"id":"mini","model":"mini","displayName":"Mini","supportedReasoningEfforts":[]}]"""
            "claude-code" ->
                """[{"id":"opus","model":"opus","displayName":"Opus","supportedReasoningEfforts":[]}]"""
            else -> {
                System.err.println("Could not load models")
                "[]"
            }
        }

    private fun spawn(): String {
        val id = if (team) "thr_${next("threads")}" else "thr_7"
        val thread = Files.createDirectory(root.resolve(id))
        val env =
            if ("--new-environment" in args) {
                check(option("--new-environment") == "personal")
                Files.createDirectories(terminal.home.resolve("personal")).toString()
            } else option("--environment")
        Files.writeString(thread.resolve("project"), option("--project"))
        Files.writeString(thread.resolve("env"), env)
        work(thread)
        return """{"id":"$id","status":"starting"}"""
    }

    private fun next(name: String): Int {
        val file = root.resolve(name)
        val n = if (Files.exists(file)) Files.readString(file).toInt() + 1 else 1
        Files.writeString(file, n.toString())
        return n
    }

    private fun work(thread: Path) {
        val turn = next("turn")
        val prompt = words()
        Files.writeString(root.resolve(if (team) "words.$turn" else "words"), prompt)
        call()
        val dir = terminal.local(Files.readString(thread.resolve("env")))
        val reply =
            if (team) {
                val step = Files.readString(root.resolve("play/$turn"))
                BbPlay.valueOf(step.substringBefore('\n')).run(dir, step.substringAfter('\n'), root)
            } else {
                val step = prompt.trimEnd().substringAfterLast('\n').removePrefix("do: ")
                BbPlay.valueOf(step).run(dir, "Done ${turn * 10}.", root)
            }
        report(thread.resolve("log"), turn, reply)
    }

    private fun report(file: Path, turn: Int, reply: String) {
        var seq =
            when {
                !team -> turn * 10
                Files.exists(file) -> Files.readAllLines(file).size
                else -> 0
            }
        val records = StringBuilder()
        fun event(type: String, data: String) {
            val line =
                """{"seq":${++seq},"createdAt":${System.currentTimeMillis()},"type":"$type","data":$data}"""
            records.appendLine(line)
        }
        event("turn/started", "{}")
        if (team) {
            event(
                "item/started",
                """{"item":{"type":"fileRead","id":"r$turn","path":"a.txt","status":"pending"}}""",
            )
            event(
                "item/completed",
                """{"item":{"type":"fileRead","id":"r$turn","path":"a.txt","status":"completed"}}""",
            )
        }
        event(
            "item/completed",
            """{"item":{"type":"agentMessage","id":"m$turn","text":${JsonPrimitive(reply)}}}""",
        )
        if (team) {
            val tokens = """{"inputTokens":100,"outputTokens":20,"totalTokens":120}"""
            event(
                "thread/tokenUsage/updated",
                """{"tokenUsage":{"total":$tokens,"last":$tokens}}""",
            )
        }
        event("turn/completed", """{"status":"completed"}""")
        Files.writeString(file, records, CREATE, APPEND)
    }
}
