// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import yuphy.desktop.application.git.*
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class)
internal fun bbFolderPanelTests() {
    test("The bb workspace check is explicit in both languages and themes without an agent run") {
        val b = Bench(FakeProvider(0))
        try {
            val task = TaskTrees(b.services).create(b.taskRepo(), "main", "A", "private goal")
            b.settings.update {
                it.copy(
                    bb =
                        listOf(
                            BbServer(
                                id = "one",
                                ssh = false,
                                machine = "host",
                                machineName = "Notebook".repeat(25),
                            )
                        )
                )
            }
            val app = App(b.services, b.engine)
            onUi {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    for (theme in listOf(LIGHT, DARK)) {
                        val scene =
                            ImageComposeScene(330, 690) {
                                CompositionLocalProvider(LocalPalette provides theme) {
                                    BbFolderPanel(app, task)
                                }
                            }
                        try {
                            scene.render().close()
                            fun SemanticsNode.labels(): List<String> =
                                config.getOrNull(SemanticsProperties.Text).orEmpty().map {
                                    it.text
                                } + children.flatMap { it.labels() }
                            val words =
                                scene.semanticsOwners.flatMap { it.rootSemanticsNode.labels() }
                            yes(words.any { it.endsWith(" · host") })
                            yes((if (ru) "Требует проверки" else "Check required") in words)
                            yes((if (ru) "Проверить папку" else "Check folder") in words)
                        } finally {
                            scene.close()
                        }
                    }
                }
            }
            yes(b.provider.requests.isEmpty())
        } finally {
            Lang.set("en")
            b.close()
        }
    }
}
