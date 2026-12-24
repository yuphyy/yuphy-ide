// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import yuphy.desktop.application.chat.RequestEdit
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun requestEditorTests(bench: Bench) {
    test("request editor: open with pencil, cancel, edit and submit in both languages") {
        onUi {
            try {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    val original =
                        Message().apply {
                            role = Message.USER
                            text = "Original"
                        }
                    var edit by mutableStateOf<RequestEdit?>(null)
                    var sent = ""
                    val scene =
                        ImageComposeScene(640, 460) {
                            CompositionLocalProvider(
                                LocalPalette provides if (ru) LIGHT else DARK
                            ) {
                                UserMessage(original) {
                                    edit = RequestEdit(bench.ws.scope, original)
                                }
                                edit?.let { form ->
                                    RequestForm(form, emptyList(), false, {}, { edit = null }) {
                                        sent = form.draft.text
                                    }
                                }
                            }
                        }
                    try {
                        val pencil = if (ru) "Изменить запрос" else "Edit request"
                        scene.clickChatControl(pencil)
                        scene.changeRequest("discard")
                        scene.clickChatControl(if (ru) "Отмена" else "Cancel")
                        same("", sent)
                        scene.clickChatControl(pencil)
                        same("Original", edit!!.draft.text)
                        scene.changeRequest("New\nrequest")
                        scene.clickChatControl(if (ru) "Отправить" else "Send")
                        same("New\nrequest", sent)
                        same("Original", original.text)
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
internal fun ImageComposeScene.chatNodes(): List<SemanticsNode> {
    Snapshot.sendApplyNotifications()
    render().close()
    fun SemanticsNode.flatten(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.flatten() }
    return semanticsOwners.flatMap { it.rootSemanticsNode.flatten() }
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.clickChatControl(label: String) {
    fun SemanticsNode.matches(): Boolean =
        label in config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() ||
            config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
            children.any { it.matches() }
    val node = chatNodes().last { SemanticsActions.OnClick in it.config && it.matches() }
    yes(node.config[SemanticsActions.OnClick].action!!.invoke())
}

@OptIn(ExperimentalComposeUiApi::class)
private fun ImageComposeScene.changeRequest(text: String) {
    val node = chatNodes().single { SemanticsActions.SetText in it.config }
    yes(node.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
}
