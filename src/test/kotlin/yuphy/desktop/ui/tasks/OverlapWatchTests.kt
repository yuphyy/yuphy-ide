// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.git.*
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

private fun <T> window(work: () -> T): T {
    val result = FutureTask(Callable { work() })
    SwingUtilities.invokeLater(result)
    return result.get(10, TimeUnit.SECONDS)
}

/** Delay just the name-only scan. Keep the real git process and its output. */
private class WatchGit(private val launcher: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by launcher {
    val blocked = CountDownLatch(1)
    val resume = CountDownLatch(1)
    val reads = ConcurrentLinkedQueue<Path>()

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if ("--name-only" in command && "--no-renames" in command && "diff" in command) {
            check(!SwingUtilities.isEventDispatchThread())
            check(env["GIT_NO_LAZY_FETCH"] == "1" && env["GIT_OPTIONAL_LOCKS"] == "0")
            reads.add(workDir)
            blocked.countDown()
            check(resume.await(20, TimeUnit.SECONDS))
        }
        return launcher.startSeparate(command, env, workDir)
    }
}

internal fun overlapWatchTests() {
    test("Board keeps actions available, refreshes only changed tasks and drops closed scans") {
        val processes = WatchGit()
        val b = Bench(FakeProvider(0), processes)
        val repo = b.taskRepo()
        val trees = TaskTrees(b.services)
        val one = trees.create(repo, "main", "A", "A")
        val two = trees.create(repo, "main", "B", "B")
        val app = App(b.services, b.engine)
        val board = app.tasks
        val watch = board.overlaps
        try {
            Files.writeString(two.dir.resolve("Example.kt"), "second")
            window {
                app.openProject(one.dir, task = one)
                board.show(app.workspace!!)
            }
            yes(processes.blocked.await(20, TimeUnit.SECONDS))
            window {
                yes(!board.busy && watch.report == null)
                board.close()
                yes(!board.shown)
            }
            processes.resume.countDown()
            window { board.show(app.workspace!!) }
            waitFor("first scan") { window { watch.report?.status(one) == OverlapStatus.NONE } }
            val reads = processes.reads.count { it == two.dir }
            yes(reads > 0)
            Files.writeString(one.dir.resolve("Example.kt"), "first")
            window { app.workspace!!.filesChanged() }
            waitFor("file overlap") {
                window { watch.report?.status(one) == OverlapStatus.CONFIRMED }
            }
            same(reads, processes.reads.count { it == two.dir })
            Files.writeString(one.dir.resolve("Example.kt"), "base\n")
            window { app.workspace!!.filesChanged() }
            waitFor("undo") { window { watch.report?.status(one) == OverlapStatus.NONE } }
            window {
                board.close()
                same(null, watch.report)
            }
            same("second", Files.readString(two.dir.resolve("Example.kt")))
            same(two.branch, trees.branch(two.dir))
        } finally {
            processes.resume.countDown()
            window {
                watch.stop()
                app.projects.forEach { it.dispose() }
            }
            b.close()
            b.provider.close()
        }
    }
}
