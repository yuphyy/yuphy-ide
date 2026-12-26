// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.project.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App

private fun <T> gateUi(fn: () -> T): T {
    val future = FutureTask(Callable { fn() })
    SwingUtilities.invokeLater(future)
    return future.get(10, TimeUnit.SECONDS)
}

internal fun gatePanelTests() {
    test(
        "Board reopens a report without commands or merge approval; review, cancellation and confirmation are distinct"
    ) {
        TrialFixture().use { f ->
            f.enableChecks()
            f.independent()
            val built = f.build()
            val app = App(f.app, f.bench.engine)
            val board = app.tasks
            val panel = board.trials
            val gate = panel.gate
            fun run(action: () -> Unit) {
                gateUi(action)
                waitFor("gate", 100) { gateUi { !board.busy } }
                same(null, gateUi { board.error })
            }
            fun testRun() {
                run {
                    gate.edit("git rev-parse HEAD", "15")
                    gate.run()
                    yes(!board.busy)
                    gate.prepare()
                    yes(gate.confirmingRun)
                    gate.run()
                }
                gateUi {
                    yes(gate.ready)
                    same(
                        built.candidate!!.commit,
                        panel.result!!.checks!!.commands.single().output.trim(),
                    )
                    gate.prepareMerge()
                    yes(!gate.confirmingMerge)
                    gate.review()
                    gate.prepareMerge()
                    yes(gate.confirmingMerge)
                }
            }
            try {
                run {
                    app.openProject(f.repo)
                    board.show(app.workspace!!)
                }
                waitFor("two tasks", 60) {
                    gateUi {
                        board.jobs.all {
                            board.dependencyReport().outcome(it.task.id) == TaskOutcome.ACCEPTED
                        }
                    }
                }
                run { panel.open() }
                testRun()
                run {
                    gate.cancelConfirmation()
                    gate.accept()
                }
                same(f.main.head, f.git.head(f.repo))
                run {
                    gate.prepareMerge()
                    panel.close()
                    panel.open()
                }
                gateUi {
                    yes(!gate.ready && !gate.reviewed && !gate.confirmingMerge)
                    same("", gate.commands)
                    yes(panel.result!!.checks!!.passed)
                    gate.accept()
                }
                same(f.main.head, f.git.head(f.repo))
                testRun()
                run { gate.accept() }
                same(TrialState.ACCEPTED, gateUi { panel.result!!.state })
                same(built.candidate!!.commit, f.git.head(f.repo))
                yes(f.bench.provider.requests.isEmpty())
            } finally {
                gateUi {
                    board.overlaps.stop()
                    app.projects.forEach { it.dispose() }
                }
            }
        }
    }
}
