// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.*
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.bb.BbIdentity
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.*
import yuphy.desktop.domain.bb.*
import yuphy.desktop.infrastructure.bb.*
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

internal fun bbWorkspaceTests() {
    test("bb identity: the selected registered machine sees the exact linked checkout, no send") {
        val b = Bench(FakeProvider(0))
        try {
            val trees = TaskTrees(b.services)
            val a = trees.create(b.taskRepo(), "main", "A", "private goal")
            val server = BbServer(id = "saved", ssh = false, machine = "host-b", project = "p")
            val cli = IdentityClient(server, a)
            val root = Files.createTempDirectory("Машины bb ")
            val registration =
                Files.createDirectories(root.resolve(".bb-machines/local")).resolve("host-id")
            Files.writeString(registration, server.machine)
            val machines =
                BbConnections(b.services, BbCredentials(b.services.keys) { error("no HTTP") }, root)
            val connection =
                object : BbConnector by machines {
                    override fun connect(server: BbServer) = cli
                }
            fun service() = BbWorkspace(b.services, connection)
            fun check() = service().verify(a, server, "", Cancel())
            val first = check()
            same("host-b", first.host)
            same("server", first.server)
            same("e", first.environment)
            same(trees.head(a.dir), first.head)
            same(first, service().previous(a))
            same(null, service().previous(a.copy(id = java.util.UUID.randomUUID().toString())))
            yes(cli.calls.none { "private goal" in it || a.path in it })
            cli.version = "0.50.0"
            blocked { check() }
            cli.version = "0.51.0"
            same(first.environment, check().environment)
            val calls = cli.calls.size
            blocked { service().verify(a, server.copy(machine = ""), "", Cancel()) }
            blocked { service().verify(a, server.copy(mirror = false), "", Cancel()) }
            same(calls, cli.calls.size)
            val other =
                Files.createDirectories(root.resolve(".bb-machines/other")).resolve("host-id")
            Files.writeString(other, server.machine)
            blocked { check() }
            Files.delete(other)
            if (runCatching { Files.createSymbolicLink(other, registration) }.isSuccess) {
                Files.delete(registration)
                Files.writeString(registration, "different-host")
                val foreign = root.resolve("foreign")
                Files.writeString(foreign, server.machine)
                Files.delete(other)
                Files.createSymbolicLink(other, foreign)
                blocked { check() }
            }
            Files.delete(registration)
            blocked { check() }
            fun registrationProblem(distro: String): String {
                val failure =
                    runCatching { service().verify(a, server, distro, Cancel()) }.exceptionOrNull()
                yes(failure is IllegalStateException)
                return requireNotNull(failure?.message)
            }
            yes("WSL2" !in registrationProblem(""))
            yes("WSL2" in registrationProblem("invalid/distro"))
            Files.writeString(registration, server.machine)
            cli.extra = true
            blocked { check() }
            cli.extra = false
            cli.connected = false
            blocked { check() }
            cli.connected = true
            val decoy = root.resolve("другой диск").resolve(a.id)
            Files.createDirectories(decoy.parent)
            sh(
                root,
                "git",
                "clone",
                "--quiet",
                "--branch",
                a.branch,
                a.origin.toString(),
                decoy.toString(),
            )
            same(first.head, trees.head(decoy))
            same(a.branch, trees.branch(decoy))
            cli.folder = decoy.toString()
            blocked { check() }
            cli.folder = a.path
            cli.serverId = "other"
            blocked { check() }
            cli.serverId = "server"
            val cancel = Cancel().apply { cancel() }
            yes(runCatching { service().verify(a, server, "", cancel) }.isFailure)
            val before = service().previous(a)
            trees.run(a.dir, "commit", "--allow-empty", "-m", "head changed")
            blocked { check() }
            same(before, service().previous(a))
            val proposal = (runCatching { check() }.exceptionOrNull() as ChangedBinding).candidate
            val fresh = service().verify(a, server, "", Cancel(), proposal)
            yes(fresh.head != first.head)
            trees.run(a.dir, "switch", "-c", "other")
            blocked { check() }
        } finally {
            b.close()
        }
    }
    test("WSL2 expects the selected distribution, real mount and exact Windows paths both ways") {
        val root = "D:/Рабочая папка/Проект"
        val common = "E:/Мой проект/.git"
        val unix = "/data/drives/d/Рабочая папка/Проект"
        val fields = listOf("Ubuntu-Test", unix, root, common, "refs/heads/task", "abc")
        fun mapped(lines: List<String>) =
            WslWorkspace.mapped(lines, "Ubuntu-Test", root, common, "task", "abc")
        same(unix, mapped(fields))
        same(null, mapped(fields.dropLast(1)))
        for ((i, value) in
            listOf(
                    "other",
                    "/data/../tmp",
                    root.lowercase(),
                    common.replace("E:", "D:"),
                    "refs/heads/main",
                    "def",
                )
                .withIndex()) {
            same(null, mapped(fields.toMutableList().apply { set(i, value) }))
        }
    }
    test("bb evidence rejects lookalikes, incomplete or ambiguous environments and stale paths") {
        val path = "/нестандартный диск/d/Проект/task"
        val item = environment(path, "branch")
        fun verify(vararg rows: JsonObject) =
            BbIdentity.select(
                JsonArray().also { all -> rows.forEach { all.add(it) } },
                "host-b",
                "p",
                path,
                "branch",
            )
        same("e", verify(item).id)
        blocked { verify(item, item) }
        for (phase in listOf("retiring", "teardown", "destroyed")) {
            blocked {
                verify(
                    item.deepCopy().apply {
                        getAsJsonObject("lifecycle").addProperty("phase", phase)
                    }
                )
            }
        }
        blocked { verify(item.deepCopy().apply { addProperty("hostLifecycle", "removing") }) }
        blocked { verify(item.deepCopy().apply { remove("hostLifecycle") }) }
        blocked { verify(item.deepCopy().apply { remove("lifecycle") }) }
        for ((name, value) in
            mapOf(
                "hostId" to "host-a",
                "projectId" to "q",
                "branchName" to "main",
                "path" to "/tmp/task",
                "status" to "destroyed",
                "id" to "",
            )) {
            blocked { verify(item.deepCopy().apply { addProperty(name, value) }) }
        }
        for (name in
            listOf("hostId", "projectId", "path", "branchName", "additionalPaths", "isWorktree")) {
            blocked { verify(item.deepCopy().apply { remove(name) }) }
        }
        blocked {
            verify(item.deepCopy().apply { getAsJsonArray("additionalPaths").add("/another") })
        }
        blocked { BbIdentity.root(repo("/another/task"), path) }
        blocked { BbIdentity.root(repo(path).apply { addProperty("truncated", true) }, path) }
        for (kind in listOf("folder", "discovered", "unknown")) {
            val multiple = repo(path)
            multiple
                .getAsJsonArray("repos")
                .add(
                    JsonObject().apply {
                        addProperty("source", kind)
                        addProperty("rootPath", "/other")
                        addProperty("path", "/other")
                    }
                )
            blocked { BbIdentity.root(multiple, path) }
        }
        BbIdentity.root(repo(path), path)
    }
}

private fun environment(path: String, branch: String) =
    JsonObject().apply {
        addProperty("id", "e")
        addProperty("hostId", "host-b")
        addProperty("projectId", "p")
        addProperty("path", path)
        addProperty("branchName", branch)
        addProperty("status", "ready")
        addProperty("hostLifecycle", "active")
        add("lifecycle", JsonObject().apply { addProperty("phase", "active") })
        addProperty("isGitRepo", true)
        addProperty("isWorktree", true)
        add("additionalPaths", JsonArray())
    }

private fun repo(path: String) =
    JsonObject().apply {
        addProperty("truncated", false)
        add(
            "repos",
            JsonArray().apply {
                add(
                    JsonObject().apply {
                        addProperty("source", "main")
                        addProperty("path", path)
                        addProperty("rootPath", path)
                    }
                )
            },
        )
    }

private class IdentityClient(server: BbServer, val task: WorkTask) : BbClient(server, emptySet()) {
    override val bb = listOf("bb")
    var folder = task.path
    var serverId = "server"
    var version = "0.52.1"
    var extra = false
    var connected = true
    val calls = mutableListOf<String>()

    override fun run(
        words: List<String>,
        input: String?,
        env: Map<String, String>,
        dir: String?,
        seconds: Int,
    ): Output {
        check(input == null && env.isEmpty() && dir == null && seconds <= 12)
        val command = words.joinToString(" ")
        calls.add(command)
        val result =
            when (command) {
                "bb --version" -> version
                "bb settings version --json" -> """{"currentVersion":"0.51.0"}"""
                "bb status --json" -> """{"serverId":"$serverId"}"""
                "bb machine list --json" ->
                    """[{"id":"host-a","name":"same","type":"persistent","status":"connected"},
                {"id":"host-b","name":"same","type":"persistent","status":"${if(connected)"connected" else "disconnected"}"}]"""
                "bb environment list --host host-b --status ready --limit 100 --json" ->
                    "[${environment(folder,task.branch)}]"
                "bb project folder list p --host host-b --json" ->
                    if (extra) """[{"path":"/other"}]""" else "[]"
                "bb environment repos e --json" -> repo(folder).toString()
                else -> error(command)
            }
        return Output(0, result.toByteArray(), "")
    }

    override fun close() {}

    override fun script(text: String, task: BbTask?) = error("unexpected script")

    override fun put(bytes: ByteArray, folder: String) = error("unexpected upload")

    override fun hand(file: Path) = error("unexpected transfer")

    override fun source(task: BbTask) = error("unexpected fetch")

    override fun call(plugin: String, method: String, input: JsonObject, seconds: Int) =
        error("unexpected plugin")
}
