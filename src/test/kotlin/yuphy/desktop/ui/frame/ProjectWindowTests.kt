// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import java.nio.file.Files
import yuphy.desktop.application.git.taskRepo
import yuphy.desktop.testing.*
import yuphy.desktop.ui.settings.GeneralPage
import yuphy.desktop.ui.settings.SettingsDraft
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Appearance
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class)
internal fun projectWindowTests() {
    fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
    fun ImageComposeScene.label(text: String): SemanticsNode {
        render().close()
        return semanticsOwners
            .flatMap { it.rootSemanticsNode.all() }
            .first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
            }
    }
    test("theme preview can be discarded or saved") {
        val b = Bench(FakeProvider(0))
        try {
            onUi {
                b.settings.update { it.copy(theme = "paper") }
                val app = App(b.services, b.engine)
                fun preview(): SettingsDraft {
                    val draft = SettingsDraft(app)
                    val scene = ImageComposeScene(744, 1200) { Column { GeneralPage(app, draft) } }
                    try {
                        yes(
                            scene
                                .label(Appearance.Dark.title)
                                .config[SemanticsActions.OnClick]
                                .action!!
                                .invoke()
                        )
                        same("paper", app.settings.theme)
                        same("dark", draft.settings.theme)
                    } finally {
                        scene.close()
                    }
                    return draft
                }
                preview()
                same("paper", SettingsDraft(app).settings.theme)
                preview().save()
                same("dark", b.settings.value.theme)
            }
        } finally {
            b.close()
        }
    }
    test("branch name and Tasks stay visible at 940 and 1624 with a long project name") {
        val b = Bench(FakeProvider(0))
        try {
            val repo =
                Files.move(
                    b.taskRepo(),
                    b.dir.resolve("ide-test-project длинное имя проекта для проверки"),
                )
            val w = b.workspace(repo)
            b.settings.update { it.copy(gitProjects = it.gitProjects + w.project.key()) }
            onUi { w.load() }
            waitFor("branch loaded", 8) { w.commits.tree?.branch == "main" }
            onUi {
                b.settings.update { it.copy(mode = "code") }
                val app = App(b.services, b.engine)
                for (width in listOf(940, 1624)) {
                    val scene = ImageComposeScene(width, 60) { Header(app, w) }
                    try {
                        val branch = scene.label("main").boundsInRoot
                        val tasks = scene.label("Tasks").boundsInRoot
                        yes(branch.width >= 30 && tasks.width >= 28 && branch.right < tasks.left)
                    } finally {
                        scene.close()
                    }
                }
                w.dispose()
            }
        } finally {
            b.close()
        }
    }
}
