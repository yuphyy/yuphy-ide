// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.project.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun <T> reviewUi(action: () -> T): T {
    val future = FutureTask(Callable { action() })
    SwingUtilities.invokeLater(future)
    return future.get(10, TimeUnit.SECONDS)
}

internal fun reviewerPanelTests() {
    test(
        "Reviewer preview needs an explicit send and a different action to append one quoted source draft"
    ) {
        TrialFixture().use { f ->
            val built = f.contract()
            val app = App(f.app, f.bench.engine)
            val board = app.tasks
            val trial = board.trials
            val panel = trial.agent
            fun run(action: () -> Unit) {
                // TrialDetails hides review actions during Git checks. Dispatch once in the same UI
                // turn.
                waitFor("review actions", 60) {
                    reviewUi {
                        if (trial.checking(built)) false
                        else {
                            action()
                            true
                        }
                    }
                }
                waitFor("review", 120) { reviewUi { !board.busy } }
                same(null, reviewUi { board.error })
            }
            try {
                run {
                    app.openProject(f.b.dir, task = f.b)
                    app.workspace!!.draft.replace("Keep my draft")
                    app.openProject(f.repo)
                    board.show(app.workspace!!)
                }
                waitFor("review sources", 60) {
                    reviewUi { trial.eligible(built.plan.sources, board.dependencyReport()) }
                }
                run { trial.open() }
                run {
                    panel.choose(panel.choices.first())
                    panel.prepare()
                }
                reviewUi {
                    yes(panel.preview != null)
                    panel.choose(null)
                    panel.send()
                    yes(panel.preview == null)
                }
                yes(f.bench.provider.requests.isEmpty())
                run {
                    panel.choose(panel.choices.first())
                    panel.prepare()
                }
                f.bench.provider.then(FakeProvider.text(reviewUi { panel.preview!!.mismatch() }))
                run { panel.send() }
                val saved = reviewUi { panel.report!! }
                same(ReviewState.COMPLETE, saved.state)
                same("Keep my draft", reviewUi { board.live(f.b)!!.draft.text })
                run { trial.open() }
                reviewUi {
                    same(saved, panel.report)
                    yes(
                        !trial.gate.reviewed && !trial.gate.confirmingMerge && panel.preview == null
                    )
                    panel.send()
                    board.overlaps.start()
                    yes(trial.checking(built))
                    panel.draft(saved.notes.single(), f.b)
                    yes(!board.busy)
                    same("Keep my draft", board.live(f.b)!!.draft.text)
                }
                run {
                    panel.draft(saved.notes.single(), f.b)
                    yes(board.busy, "The draft action did not start")
                }
                reviewUi {
                    same(f.b.id, app.workspace!!.chat!!.id)
                    val draft = app.workspace!!.draft.text
                    yes(draft.startsWith("Keep my draft\n\n> ") && "Мой клиент.kt:1" in draft)
                    yes(app.workspace!!.chat!!.messages.isEmpty())
                    yes(!board.shown)
                }
                same(1, f.bench.provider.requests.size)
                same(f.main.head, f.git.head(f.repo))
            } finally {
                reviewUi {
                    board.overlaps.stop()
                    app.projects.forEach { it.dispose() }
                }
            }
        }
    }
}
