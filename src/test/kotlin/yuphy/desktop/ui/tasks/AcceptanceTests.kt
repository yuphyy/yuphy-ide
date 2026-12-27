// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.project.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang

private fun <T> uiTrial(fn: () -> T): T {
    val future = FutureTask(Callable { fn() })
    SwingUtilities.invokeLater(future)
    return future.get(25, TimeUnit.SECONDS)
}

private fun TrialFixture.boardTest(action: (App, (() -> Unit) -> Unit) -> Unit) {
    val view = App(app, bench.engine)
    val board = view.tasks
    fun run(step: () -> Unit) {
        // A Git refresh can disable actions between two event dispatches.
        waitFor("task actions", 90) {
            uiTrial {
                val report = board.dependencyReport()
                if (board.jobs.any { report.outcome(it.task.id) == TaskOutcome.CHECKING }) false
                else {
                    step()
                    true
                }
            }
        }
        waitFor("acceptance", 120) { uiTrial { !board.busy } }
        same(null, uiTrial { board.error })
    }
    try {
        run {
            view.openProject(b.dir, task = b)
            view.workspace!!.draft.replace("Existing draft")
            view.openProject(repo)
            board.show(view.workspace!!)
        }
        waitFor("tasks", 90) {
            uiTrial {
                board.jobs.size == 2 &&
                    board.jobs.all {
                        board.dependencyReport().outcome(it.task.id) == TaskOutcome.ACCEPTED
                    }
            }
        }
        run { board.trials.open() }
        waitFor("verified candidate", 60) {
            uiTrial { !board.trials.checking(board.trials.result!!) }
        }
        action(view, ::run)
    } finally {
        uiTrial {
            Lang.set("en")
            board.overlaps.stop()
            view.projects.forEach { it.dispose() }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun checkSummary(board: TaskBoard, run: TrialResult) {
    for (ru in listOf(false, true)) {
        Lang.set(if (ru) "ru" else "en")
        val scene =
            ImageComposeScene(800, 1100) {
                CompositionLocalProvider(LocalPalette provides if (ru) DARK else LIGHT) {
                    AcceptanceWindow(board, run, board.trials.state(run), board.dependencyReport())
                }
            }
        try {
            scene.render().close()
            fun SemanticsNode.texts(): List<String> =
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    children.flatMap { it.texts() }
            val text =
                scene.semanticsOwners.flatMap { it.rootSemanticsNode.texts() }.joinToString("\n")
            val words =
                if (ru)
                    listOf(
                        "Уточнить",
                        "Файлы конфликтуют",
                        "Ревью агента",
                        "Не запускались",
                        "Ваше решение",
                        "Общие пути",
                    )
                else
                    listOf(
                        "Draft question",
                        "Files conflict",
                        "Agent review",
                        "Not run",
                        "Your decision",
                        "Common paths",
                    )
            for (word in words + listOf("agent/a", "agent/b", "Example.kt")) yes(word in text, word)
        } finally {
            scene.close()
        }
    }
}

internal fun acceptanceTests() {
    test(
        "Conflict summary in both languages and themes opens only the chosen task draft, preserving the previous text"
    ) {
        TrialFixture().use { f ->
            f.enableChecks()
            f.change(f.a, "Example.kt" to "A")
            f.change(f.b, "Example.kt" to "B")
            val conflict = f.build()
            f.boardTest { view, run ->
                val board = view.tasks
                val panel = board.trials
                uiTrial {
                    val pending =
                        board.dependencies.evaluate(
                            board.jobs.associate { it.task.id to board.progress(it) },
                            mapOf(f.a.id to true),
                        )
                    yes(panel.checking(conflict, pending))
                    same(TrialState.CONFLICT, panel.state(conflict, pending))
                    checkSummary(board, conflict)
                    panel.acceptance.askToReturn()
                    yes(!panel.acceptance.returning)
                    panel.gate.prepareMerge()
                    yes(!panel.gate.confirmingMerge)
                }
                waitFor("verified conflict", 60) { uiTrial { !panel.checking(conflict) } }
                run {
                    same(conflict, panel.result)
                    yes(panel.acceptance.available)
                    same(TrialState.CONFLICT, panel.state(conflict))
                    yes(board.jobs.any { it.task == f.b })
                    panel.acceptance.draft(f.b)
                    yes(board.busy)
                }
                uiTrial {
                    val chat = view.workspace!!
                    same(f.b.id, chat.chat!!.id)
                    yes(chat.draft.text.startsWith("Existing draft\n\n> "))
                    yes("Example.kt" in chat.draft.text && chat.chat!!.messages.isEmpty())
                    yes(!board.shown)
                }
                same(f.main.head, f.git.head(f.repo))
                same(conflict, f.trial.latest())
                yes(f.bench.provider.requests.isEmpty())
            }
        }
    }

    test(
        "Review, return, cancellation, fresh commands and an observed stale target cannot substitute for approval"
    ) {
        TrialFixture().use { f ->
            val built = f.contract()
            f.boardTest { view, run ->
                val board = view.tasks
                val panel = board.trials
                val decision = panel.acceptance
                val gate = panel.gate
                run { decision.toggleDiff() }
                yes("Мой клиент.kt" in uiTrial { decision.diff!!.diff })
                run {
                    gate.edit("git rev-parse HEAD", "12")
                    gate.prepare()
                    gate.run()
                }
                val checked = uiTrial { panel.result!! }
                run {
                    yes(checked.id == built.id && gate.ready && decision.diff == null)
                    decision.askToReturn()
                    yes(decision.returning)
                    gate.review()
                    yes(!gate.reviewed)
                    decision.cancel()
                    decision.confirmReturn()
                    gate.review()
                    gate.prepareMerge()
                    yes(gate.confirmingMerge)
                    decision.observe(checked, TargetCheck(blocker = "dirty"))
                    yes(!gate.confirmingMerge)
                    gate.prepareMerge()
                    yes(!gate.confirmingMerge)
                    decision.observe(checked, TargetCheck())
                    gate.prepareMerge()
                    yes(gate.confirmingMerge)
                }
                sh(f.repo, "git", "commit", "--allow-empty", "-qm", "external")
                val latest = f.trial.availability(checked)
                run {
                    decision.observe(checked, latest)
                    same(TrialState.STALE, panel.result!!.state)
                    yes(!gate.ready && !gate.reviewed && !gate.confirmingMerge)
                    gate.accept()
                }
                yes(f.git.head(f.repo) != checked.candidate!!.commit)
                yes(f.bench.provider.requests.isEmpty())
            }
        }
    }

    test(
        "An explicit return survives reopening, removal keeps history, and the next trial starts with no ticket"
    ) {
        TrialFixture().use { f ->
            f.contract()
            f.boardTest { view, run ->
                val panel = view.tasks.trials
                val gate = panel.gate
                val decision = panel.acceptance
                run {
                    gate.edit("git rev-parse HEAD", "12")
                    gate.prepare()
                    gate.run()
                }
                uiTrial {
                    yes(gate.ready)
                    view.tasks.overlaps.start()
                    yes(panel.checking(panel.result!!) && !decision.available)
                    decision.askToReturn()
                    yes(!decision.returning)
                }
                run {
                    gate.review()
                    yes(gate.reviewed)
                    decision.askToReturn()
                    yes(decision.returning)
                    decision.confirmReturn()
                    yes(view.tasks.busy)
                }
                run {
                    same(TrialState.RETURNED, panel.result!!.state)
                    panel.open()
                }
                uiTrial {
                    same(TrialState.RETURNED, panel.result!!.state)
                    yes(!gate.ready && !gate.reviewed)
                    gate.prepareMerge()
                    yes(!gate.confirmingMerge)
                }
                run {
                    panel.removing = true
                    panel.discard()
                }
                run { decision.toggleHistory() }
                run {
                    same(TrialState.RETURNED, decision.history!!.single().state)
                    panel.choose(f.main)
                    view.tasks.jobs.forEach { panel.toggle(it) }
                    panel.build()
                }
                uiTrial {
                    same(TrialState.READY, panel.result!!.state)
                    same(null, panel.result!!.checks)
                    yes(!gate.ready && gate.commands.isEmpty())
                }
                same(f.main.head, f.git.head(f.repo))
            }
        }
    }
}
