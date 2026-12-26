// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.chat.ContextPreference
import yuphy.desktop.application.git.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun <T> panelUi(fn: () -> T): T {
    val future = FutureTask(Callable { fn() })
    SwingUtilities.invokeLater(future)
    return future.get(10, TimeUnit.SECONDS)
}

internal fun contextPanelTests() {
    test(
        "Shared context requires an explicit send, forgets the preview on navigation and remembers only project consent"
    ) {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val panel = app.sharing
        val repo = bench.taskRepo()
        val trees = TaskTrees(bench.services)
        val a = trees.create(repo, "main", "A", "Compare the tasks")
        val b = trees.create(repo, "main", "B", "Neighbor")
        fun update(action: () -> Unit) {
            panelUi(action)
            waitFor("context panel", 60) { panelUi { !panel.busy } }
            same(null, panelUi { panel.problem })
        }
        try {
            update {
                app.openProject(a.dir, task = a)
                panel.show(app.workspace!!)
            }
            same(false, panelUi { panel.enabled })
            update { panel.refresh() }
            same(null, panelUi { panel.preview })
            update { panel.preference(true) }
            update { panel.refresh() }
            panelUi {
                yes(b.id in panel.preview!!.snapshot.json)
                app.openProject(b.dir, task = b)
                same(null, panel.owner)
                same(null, panel.preview)
            }
            update { panel.show(app.workspace!!) }
            same(true, panelUi { panel.enabled })
            update { panel.preference(false) }
            same(null, ContextPreference(bench.services, a).read())
            update { panel.preference(true) }
            yes(bench.provider.requests.isEmpty())
            val restarted = App(bench.services, bench.engine)
            try {
                val fresh = restarted.sharing
                panelUi {
                    restarted.openProject(a.dir, task = a)
                    fresh.show(restarted.workspace!!)
                }
                waitFor("reload preference", 60) { panelUi { !fresh.busy } }
                panelUi {
                    same(true, fresh.enabled)
                    same(null, fresh.preview)
                    fresh.refresh()
                }
                waitFor("fresh context", 60) { panelUi { !fresh.busy } }
                yes(bench.provider.requests.isEmpty())
                bench.provider.then(FakeProvider.text("ok"))
                panelUi {
                    yes(b.id in fresh.preview!!.snapshot.json)
                    fresh.send()
                    fresh.send()
                    same(null, fresh.owner)
                }
                waitFor("panel answer", 60) { panelUi { !restarted.workspace!!.answers.anyBusy } }
                same(1, bench.provider.requests.size)
                yes(b.id in bench.provider.last().toString())
            } finally {
                panelUi { restarted.projects.forEach { it.dispose() } }
            }
        } finally {
            panelUi { app.projects.forEach { it.dispose() } }
            bench.close()
            bench.provider.close()
        }
    }
}
