// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.project.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App

private fun <T> trialUi(fn: () -> T): T {
    val future = FutureTask(Callable { fn() })
    SwingUtilities.invokeLater(future)
    return future.get(10, TimeUnit.SECONDS)
}

internal fun trialPanelTests() {
    test("Empty board, single task and candidate offer different next steps in both languages") {
        val language = if (yuphy.engine.common.Lang.russian()) "ru" else "en"
        try {
            for (lang in listOf("ru", "en")) {
                yuphy.engine.common.Lang.set(lang)
                yes((if (lang == "ru") "первую" else "first") in taskStep(0))
                yes((if (lang == "ru") "вторую" else "second") in taskStep(1))
                yes((if (lang == "ru") "ветку" else "branch") in taskStep(2))
            }
        } finally {
            yuphy.engine.common.Lang.set(language)
        }
    }

    test(
        "Trial panel requires an explicit local target and order, restores without replay and asks before cleanup"
    ) {
        TrialFixture().use { f ->
            f.independent()
            val app = App(f.app, f.bench.engine)
            val board = app.tasks
            val panel = board.trials
            fun run(action: () -> Unit) {
                trialUi(action)
                waitFor("trial panel", 90) { trialUi { !board.busy } }
                same(null, trialUi { board.error })
            }
            try {
                run {
                    app.openProject(f.repo)
                    board.show(app.workspace!!)
                }
                waitFor("accepted sources", 60) {
                    trialUi {
                        board.jobs.all {
                            board.dependencyReport().outcome(it.task.id) == TaskOutcome.ACCEPTED
                        }
                    }
                }
                run { panel.open() }
                trialUi {
                    same(null, panel.target)
                    board.jobs.forEach { panel.toggle(it) }
                    panel.move(1, 0)
                    panel.build()
                    yes(!board.busy)
                    same(null, panel.result)
                    panel.choose(panel.targets.single { it.branch == "main" })
                }
                run { panel.build() }
                val ready = trialUi { panel.result!! }
                same(TrialState.READY, ready.state)
                same(f.sources.reversed(), ready.plan.sources)
                val folder = Path.of(ready.folder!!)
                run {
                    panel.close()
                    panel.open()
                }
                trialUi {
                    same(ready, panel.result)
                    panel.discard()
                    yes(!board.busy)
                }
                yes(Files.exists(folder))
                run {
                    panel.removing = true
                    panel.discard()
                }
                yes(Files.notExists(folder))
                same(null, f.trial.latest())
                same(f.main.head, f.git.head(f.repo))
                yes(f.bench.provider.requests.isEmpty())
            } finally {
                trialUi {
                    board.overlaps.stop()
                    app.projects.forEach { it.dispose() }
                }
            }
        }
    }
}
