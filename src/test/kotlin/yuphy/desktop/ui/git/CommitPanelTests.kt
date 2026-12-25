// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.nio.file.Files
import yuphy.desktop.common.tr
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun SemanticsNode.descendants(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.descendants() }

@OptIn(ExperimentalComposeUiApi::class)
internal fun commitPanelTests() {
    test("commit panel: Write it for me updates the visible field in the same window") {
        val bench = Bench(FakeProvider(0))
        val w = bench.ws
        val app = App(bench.services, bench.engine)
        sh(bench.dir, "git", "init", "-q", "-b", "feature/TASK-004")
        bench.settings.update {
            it.copy(
                gitProjects = setOf(w.project.key()),
                commitTemplate = "[{task}]: {message}",
                taskPattern = """\[([A-Z]+-\d+)\]""",
            )
        }
        Files.writeString(bench.dir.resolve("Cart.java"), "class Cart { int total; }\n")
        onUi { w.commits.refresh() }
        waitFor("working tree") { w.commits.chosen.isNotEmpty() }
        val scene = onUi { ImageComposeScene(340, 620) { Column { CommitPanelView(app, w) } } }
        fun controls(): List<SemanticsNode> {
            // The bench has no window timer. Deliver the same redraw as the desktop.
            app.toggle("tick", false)
            Snapshot.sendApplyNotifications()
            scene.render().close()
            return scene.semanticsOwners.flatMap { it.rootSemanticsNode.descendants() }
        }
        try {
            bench.provider.then(
                FakeProvider.text("""{"type":"feat","message":"track the cart total","body":""}""")
            )
            onUi {
                val button =
                    controls().single { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any {
                            it.text == tr("Write it for me", "Написать за меня")
                        } == true
                    }
                yes(button.config[SemanticsActions.OnClick].action!!.invoke())
                yes(w.commits.canCancel)
                yes(
                    controls().any { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any {
                            it.text == tr("Stop", "Остановить")
                        } == true
                    }
                )
            }
            waitFor("generated message") { w.commits.doing == null }
            onUi {
                same(null, w.commits.problem)
                same("[TASK-004]: track the cart total", w.commits.message)
                same(
                    w.commits.message,
                    controls()
                        .mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
                        .single(),
                )
            }
        } finally {
            onUi { scene.close() }
            bench.close()
            bench.provider.close()
        }
    }
}
