// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel

internal fun bbCompatibilityTests() {
    test("bb 0.52 with a 0.51 server: follow the same task and find its files") {
        val bb = FakeBb()
        val task = BbTask().apply { thread = "thr_live" }
        val log = BbEventTranslator {}
        bb.compatibleClient().use { client ->
            val watcher =
                BbTaskWatcher(client, task, log, Cancel()) {
                    Files.createFile(bb.root.resolve("done"))
                }
            same("idle", watcher.watch())
            same("completed", log.outcome)
            same("proj_live", task.project)
            same("env_live", task.environment)
            same(bb.root.toString(), task.path)
            same(task.path, log.root)
            same("work", task.branch)
            same("main", watcher.mergeBase)
        }
        val calls = Files.readAllLines(bb.root.resolve("calls"))
        same(1, calls.count { it.startsWith("thread show") })
        same(2, calls.count { it.startsWith("thread list") })
        yes(calls.none { it.startsWith("thread spawn") || it.startsWith("thread tell") })
    }

    test("bb: reject another task or environment and preserve access errors") {
        for (problem in listOf("missing", "wrong", "denied")) {
            val bb = FakeBb()
            Files.createFile(bb.root.resolve(problem))
            Files.createFile(bb.root.resolve("done"))
            val task = BbTask().apply { thread = "thr_live" }
            bb.compatibleClient().use { client ->
                val watcher = BbTaskWatcher(client, task, BbEventTranslator {}, Cancel())
                val error = runCatching { watcher.watch() }.exceptionOrNull()
                yes(error is BbException)
                val calls = Files.readAllLines(bb.root.resolve("calls"))
                same(problem != "denied", calls.any { it.startsWith("thread list") })
                same(problem == "wrong", calls.any { it.startsWith("environment show") })
                if (problem == "denied") same("Access denied", error?.message)
                same("", task.path)
                same("", task.environment)
            }
        }
    }

    test("bb: resume a chat and collect the file when environment fields are missing") {
        for (failure in listOf("direct", "incomplete")) {
            val bb = FakeBb()
            Files.createFile(bb.root.resolve(failure))
            Files.createFile(bb.root.resolve("done"))
            val work = Files.createDirectory(bb.root.resolve("work"))
            Files.writeString(work.resolve("slides.txt"), "Animals")
            val chat = Files.createTempDirectory("bb-files")
            val services = DesktopServices(Files.createTempDirectory("bb-compat"), bb)
            val task = existingTask()
            val run = BbTaskRun(services, compatibleServer(), task, folder = chat)
            val events = mutableListOf<String>()
            run.run(
                null,
                LocalProjectState.unknown(talk = true),
                "Animals",
                GitAuthor("Me", "me@here"),
                { error("sent twice") },
                { events.add(it["type"].asString) },
            )
            yes(!task.open && "files" in events && "error" !in events && events.last() == "done")
            same("Animals", Files.readString(chat.resolve("slides.txt")))
            same("env_live", task.environment)
            same("work", task.branch)
            val calls = Files.readAllLines(bb.root.resolve("calls"))
            same(
                if (failure == "direct") 2 else 1,
                calls.count { it.startsWith("environment list") },
            )
            yes(calls.none { it.startsWith("thread spawn") || it.startsWith("thread tell") })
        }
    }

    test("bb: never guess a folder or hide an unrelated validation error") {
        for (problem in listOf("absent", "foreign", "repeated", "unrelated")) {
            val bb = FakeBb()
            Files.createFile(bb.root.resolve(problem))
            if (problem != "unrelated") Files.createFile(bb.root.resolve("incomplete"))
            Files.createFile(bb.root.resolve("done"))
            val task = existingTask()
            bb.compatibleClient().use { client ->
                val watcher = BbTaskWatcher(client, task, BbEventTranslator {}, Cancel())
                val failure = runCatching { watcher.watch() }.exceptionOrNull()
                yes(failure is BbException)
                val calls = Files.readAllLines(bb.root.resolve("calls"))
                same(problem != "unrelated", calls.any { it.startsWith("environment list") })
                if (problem == "repeated")
                    same(2, calls.count { it.startsWith("environment list") })
                if (problem == "unrelated") yes("title" in failure?.message.orEmpty())
                same("", task.path)
                same("", task.environment)
            }
        }
    }
}

private fun existingTask() =
    BbTask().apply {
        thread = "thr_live"
        project = BbServer.PERSONAL
        open = true
    }

private fun compatibleServer() =
    BbServer(id = "first", program = "fake-bb compat", ssh = false, mirror = false)

private fun FakeBb.compatibleClient() =
    DesktopServices(Files.createTempDirectory("bb-compat"), this).bb.connect(compatibleServer())
