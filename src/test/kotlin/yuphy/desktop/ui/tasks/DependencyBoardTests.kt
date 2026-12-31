// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.nio.file.Files
import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.*
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.PlanPage
import yuphy.engine.testing.FakeProvider

private fun <T> boardUi(fn: () -> T): T {
    val future = FutureTask(Callable { fn() })
    SwingUtilities.invokeLater(future)
    return future.get(10, TimeUnit.SECONDS)
}

internal fun dependencyBoardTests() {
    test("Planning in a plain folder keeps each specification and its dependencies on reopening") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val board = app.tasks
        val desk = board.planning
        fun run(action: () -> Unit) {
            boardUi(action)
            waitFor("plan update", 60) { boardUi { !board.busy } }
            same(null, boardUi { board.error })
        }
        try {
            run {
                app.openProject(bench.dir)
                board.show(app.workspace!!)
            }
            repeat(11) {
                run {
                    desk.edit(PlanPage.SCHEDULE)
                    desk.schedule("Duplicate", "15%", PlanPriority.NORMAL, "")
                }
            }
            same(1, boardUi { desk.page })
            val (a, b) = boardUi { board.dependencies.plans.values.toList() }
            val last = boardUi { board.dependencies.plans.values.last() }
            run {
                desk.edit(PlanPage.SCHEDULE, plan = last)
                desk.schedule(last.title, last.goal, PlanPriority.HIGH, "")
            }
            same(0, boardUi { desk.page })
            same(last.id, boardUi { desk.rows().first().first })
            run { desk.link(b.ref, a.ref) }
            run { board.specs.open(null, plan = a) }
            run {
                with(board.specs.editor!!) { edit(doc.copy(goal = "20%")) }
                board.specs.back()
            }
            run {
                board.close()
                board.show(app.workspace!!)
            }
            yes(boardUi { !board.canStart && b.id in board.dependencyReport().blocked })
            for ((item, expected) in listOf(a to "20%", b to "15%")) {
                run { board.specs.open(null, plan = board.dependencies.plans.getValue(item.id)) }
                same(expected, boardUi { board.specs.editor!!.doc.goal })
                run { board.specs.back() }
            }
            yes(bench.provider.requests.isEmpty())
            yes(Files.notExists(bench.dir.resolve(".git")))
        } finally {
            boardUi {
                board.overlaps.stop()
                app.projects.forEach { it.dispose() }
            }
            bench.close()
            bench.provider.close()
        }
    }

    test(
        "Board links, reviews, rejects, archives, restores and opens a predecessor without sending a prompt"
    ) {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val board = app.tasks
        val repo = bench.taskRepo()
        val trees = TaskTrees(bench.services)
        val first = trees.create(repo, "main", "A", "goal A")
        val second = trees.create(repo, "main", "B", "goal B")
        fun run(action: () -> Unit) {
            boardUi(action)
            waitFor("dependency update", 60) { boardUi { !board.busy } }
            same(null, boardUi { board.error })
        }
        fun result(outcome: TaskOutcome) {
            waitFor(outcome.name, 60) {
                boardUi { board.dependencyReport().outcome(first.id) == outcome }
            }
            same(
                outcome != TaskOutcome.ACCEPTED,
                boardUi { second.id in board.dependencyReport().blocked },
            )
        }
        try {
            Files.writeString(first.dir.resolve("Example.kt"), "change")
            sh(first.dir, "git", "commit", "-qam", "task")
            run {
                app.openProject(repo)
                board.show(app.workspace!!)
            }
            run { board.link(second, first) }
            result(TaskOutcome.NEW)
            run { board.inspect(first) }
            run { board.decide(board.review!!, false) }
            result(TaskOutcome.REJECTED)
            run { board.inspect(first) }
            run { board.decide(board.review!!, true) }
            result(TaskOutcome.ACCEPTED)
            same(first.base, trees.head(repo))
            run { board.archive(first, true) }
            result(TaskOutcome.ARCHIVED)
            run {
                board.close()
                board.show(app.workspace!!)
            }
            result(TaskOutcome.ARCHIVED)
            run { board.archive(first, false) }
            result(TaskOutcome.ACCEPTED)
            run { board.open(first) }
            boardUi {
                same(first.id, app.workspace!!.chat!!.id)
                same("goal A", app.workspace!!.draft.text)
                yes(!board.shown)
            }
            run { board.show(app.workspace!!) }
            result(TaskOutcome.ACCEPTED)
            val reply =
                Message().apply {
                    role = Message.ASSISTANT
                    done = true
                    started = 123
                }
            boardUi { app.workspace!!.chat!!.messages.add(reply) }
            result(TaskOutcome.CHANGED)
            boardUi { reply.stopped = true }
            result(TaskOutcome.STOPPED)
            boardUi {
                reply.stopped = false
                reply.error = "error"
            }
            result(TaskOutcome.FAILED)
            boardUi { reply.error = null }
            run { board.inspect(first) }
            run {
                board.confirming = true
                board.accept(board.review!!)
            }
            result(TaskOutcome.ACCEPTED)
            same(trees.head(first.dir), trees.head(repo))
            boardUi { board.review = null }
            Files.writeString(first.dir.resolve("Example.kt"), "uncommitted")
            boardUi { app.workspace!!.filesChanged() }
            result(TaskOutcome.CHANGED)
            run { board.unlink(second, board.dependencies.links.single()) }
            yes(boardUi { board.dependencyReport().blocked.isEmpty() })
            same("base\n", Files.readString(second.dir.resolve("Example.kt")))
            yes(bench.provider.requests.isEmpty())
        } finally {
            boardUi {
                board.overlaps.stop()
                app.projects.forEach { it.dispose() }
            }
            bench.close()
            bench.provider.close()
        }
    }
}
