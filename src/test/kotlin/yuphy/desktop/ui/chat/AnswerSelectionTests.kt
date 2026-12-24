// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package yuphy.desktop.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import yuphy.desktop.common.MAC
import yuphy.desktop.testing.*
import yuphy.desktop.ui.text.MarkdownText
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.engine.common.Lang

internal fun answerSelectionTests() {
    test("answer: select rendered text across blocks both ways, dismiss, quote and open a link") {
        onUi {
            try {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    checkSelection(ru)
                }
            } finally {
                Lang.set("en")
            }
        }
    }
}

private fun checkSelection(ru: Boolean) {
    val ask = if (ru) "Спросить об этом" else "Ask about this"
    val code = "val a = 42\n  return a"
    val markdown = "Before **важно** [read](Notes.md)\n\nAfter `code` here\n\n```kotlin\n$code\n```"
    val quotes = mutableListOf<String>()
    val opened = mutableListOf<String>()
    val clipboard =
        object : Clipboard {
            var entry: ClipEntry? = null

            override suspend fun getClipEntry() = entry

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                entry = clipEntry
            }
        }
    val scene =
        ImageComposeScene(460, 240) {
            CompositionLocalProvider(
                LocalPalette provides if (ru) LIGHT else DARK,
                LocalClipboard provides clipboard,
            ) {
                AnswerSelection({ quotes.add(it) }) {
                    MarkdownText(markdown, { opened.add(it) }, { error(it) }, { error(it) })
                }
            }
        }
    try {
        val start = scene.cursor("Before важно read", "Before ".length)
        val end = scene.cursor("After code here", "After code".length)
        fun shown() =
            scene.chatNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == ask }
            }
        fun drag(from: Offset, to: Offset) {
            scene.mouse(PointerEventType.Press, from)
            scene.mouse(PointerEventType.Move, (from + to) / 2f)
            scene.mouse(PointerEventType.Move, to)
            yes(!shown())
            scene.mouse(PointerEventType.Release, to)
            yes(shown())
        }
        scene.mouse(PointerEventType.Press, start)
        scene.mouse(PointerEventType.Release, start)
        yes(!shown())
        drag(end, start)
        scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
        yes(!shown() && quotes.isEmpty())
        if (ru) drag(end, start) else drag(start, end)
        scene.clickChatControl(ask)
        same(listOf("важно read\nAfter code"), quotes)
        yes(!shown() && opened.isEmpty())
        val link = scene.cursor("Before важно read", "Before важно re".length)
        scene.mouse(PointerEventType.Press, link)
        scene.mouse(PointerEventType.Release, link)
        same(listOf("Notes.md"), opened)
        yes(!shown())
        same(null, clipboard.entry)
        drag(scene.cursor(code, 4), scene.cursor(code, code.length))
        scene.sendKeyEvent(
            KeyEvent(Key.C, KeyEventType.KeyDown, isCtrlPressed = !MAC, isMetaPressed = MAC)
        )
        scene.chatNodes()
        val copied = checkNotNull(clipboard.entry)
        scene.clickChatControl(ask)
        same("a = 42\n  return a", quotes.last())
        yes(clipboard.entry === copied)
    } finally {
        scene.close()
    }
}

internal fun ImageComposeScene.cursor(line: String, index: Int): Offset {
    val node =
        chatNodes().single {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text ->
                text.text == line
            }
        }
    val layouts = mutableListOf<TextLayoutResult>()
    yes(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
    // The semantics bounds of a code block include its padding.
    return node.layoutInfo.coordinates.positionInRoot() +
        layouts.single().getCursorRect(index).center
}

internal fun ImageComposeScene.mouse(type: PointerEventType, at: Offset) {
    sendPointerEvent(
        type,
        at,
        type = PointerType.Mouse,
        buttons = PointerButtons(isPrimaryPressed = type != PointerEventType.Release),
        button = if (type == PointerEventType.Move) null else PointerButton.Primary,
    )
    chatNodes()
}
