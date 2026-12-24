// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import yuphy.desktop.testing.*
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.engine.common.Lang
import yuphy.engine.common.Product

@OptIn(ExperimentalComposeUiApi::class)
internal fun feedbackWindowTests() {
    test("feedback: separate drafts, preview and explicit browser action in both languages") {
        onUi {
            try {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    val opened = mutableListOf<String>()
                    val scene =
                        ImageComposeScene(720, 680) {
                            CompositionLocalProvider(
                                LocalPalette provides if (ru) LIGHT else DARK
                            ) {
                                FeedbackForm({}, false, false) { opened.add(it) }
                            }
                        }
                    try {
                        checkForm(scene, ru, opened)
                    } finally {
                        scene.close()
                    }
                }
            } finally {
                Lang.set("en")
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun checkForm(scene: ImageComposeScene, ru: Boolean, opened: List<String>) {
    fun SemanticsNode.nodes(): List<SemanticsNode> = listOf(this) + children.flatMap { it.nodes() }
    fun nodes(): List<SemanticsNode> {
        Snapshot.sendApplyNotifications()
        scene.render().close()
        return scene.semanticsOwners.flatMap { it.rootSemanticsNode.nodes() }
    }
    fun click(label: String) {
        val action =
            nodes().last { node ->
                SemanticsActions.OnClick in node.config &&
                    node.nodes().any {
                        it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { value ->
                            value.text == label
                        }
                    }
            }
        yes(action.config[SemanticsActions.OnClick].action!!.invoke())
    }
    fun fields() = nodes().filter { SemanticsActions.SetText in it.config }
    fun fill(index: Int, value: String) {
        yes(
            fields()[index].config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value))
        )
    }
    same(6, fields().size)
    fill(0, "Bug report")
    click(if (ru) "Предложить функцию" else "Suggest a feature")
    same(4, fields().size)
    listOf("New idea", "problem", "solution", "verify").forEachIndexed(::fill)
    click(if (ru) "Предпросмотр" else "Preview")
    yes(opened.isEmpty())
    click(if (ru) "Открыть GitHub" else "Open GitHub")
    yes(opened.single().startsWith(Product.SOURCES + "/issues/new?title=New+idea&body="))
    click(if (ru) "Изменить" else "Edit")
    click(if (ru) "Сообщить об ошибке" else "Report a bug")
    same("Bug report", fields()[0].config[SemanticsProperties.EditableText].text)
}
