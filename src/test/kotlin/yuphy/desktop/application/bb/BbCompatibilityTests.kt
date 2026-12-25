// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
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
}

private fun FakeBb.compatibleClient() =
    DesktopServices(Files.createTempDirectory("bb-compat"), this)
        .bb
        .connect(BbServer(id = "first", program = "fake-bb compat", ssh = false, mirror = false))
