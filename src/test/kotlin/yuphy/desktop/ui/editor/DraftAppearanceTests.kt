@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package yuphy.desktop.ui.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.nio.file.Files
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.MAC
import yuphy.desktop.testing.*
import yuphy.desktop.ui.chat.chatNodes
import yuphy.desktop.ui.chat.cursor
import yuphy.desktop.ui.chat.mouse
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*
import yuphy.engine.testing.FakeProvider

internal fun draftAppearanceTests() {
    test("viewer: copying across empty rows preserves blank lines and intentional spaces") {
        val text = "first\n\n\n \n  \nстрока\n\nlast\n"
        val clipboard =
            object : Clipboard {
                var entry: ClipEntry? = null

                override suspend fun getClipEntry() = entry

                override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                    entry = clipEntry
                }
            }
        withEditorScene(text, LIGHT, editing = false, clipboard = clipboard) {
            window {
                val start = cursor("first", 0)
                val end = cursor("last", 4) + Offset(20f, 50f)
                mouse(PointerEventType.Press, start)
                mouse(PointerEventType.Move, (start + end) / 2f)
                mouse(PointerEventType.Move, end)
                mouse(PointerEventType.Release, end)
                sendKeyEvent(
                    KeyEvent(Key.C, KeyEventType.KeyDown, isCtrlPressed = !MAC, isMetaPressed = MAC)
                )
                chatNodes()
            }
            waitFor("copy from viewer") { window { clipboard.entry != null } }
            val copied = clipboard.entry!!.nativeClipEntry as Transferable
            same(text, copied.getTransferData(DataFlavor.stringFlavor))
        }
    }

    test("editor: protected text explains why editing is unavailable") {
        withEditorScene("example", LIGHT, editing = false, name = ".env") {
            window {
                val labels =
                    chatNodes()
                        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                        .map { it.text }
                yes("Protected file" in labels, labels.toString())
                yes("Edit" !in labels)
            }
        }
    }
    test("viewer: Ctrl+End and Ctrl+Home navigate after a click without starting an edit") {
        withEditorScene("test\n".repeat(600), DARK, editing = false, name = "Guide.md") {
            window {
                chatNodes()
                val point = androidx.compose.ui.geometry.Offset(165f, 143f)
                sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, point)
                sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, point)
                chatNodes()
                jump(Key.MoveEnd)
                same(601, numbers().last())
                jump(Key.MoveHome)
                same(1, numbers().first())
                yes(chatNodes().none { SemanticsActions.SetText in it.config })
            }
        }
    }

    test("editor: Ctrl+End and Ctrl+Home reveal the caret even after scrolling away") {
        val source = "int x; // Строка\n".repeat(2002)
        editorScene(source, DARK) {
            same(1, numbers().first())
            jump(Key.MoveEnd)
            same(TextRange(source.length), field()[SemanticsProperties.TextSelectionRange])
            same(2003, numbers().last())
            val scroll =
                chatNodes().single { SemanticsProperties.VerticalScrollAxisRange in it.config }
            yes(scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, -900f))
            finishScroll()
            yes(numbers().last() < 2003)
            same(TextRange(source.length), field()[SemanticsProperties.TextSelectionRange])
            jump(Key.MoveEnd)
            same(2003, numbers().last())
            jump(Key.MoveHome)
            same(TextRange.Zero, field()[SemanticsProperties.TextSelectionRange])
            same(1, numbers().first())
            same(source, field()[SemanticsProperties.EditableText].text)
        }
    }
    test("editor: Shift extends from the original anchor to either end across wrapped lines") {
        val source = "int n;\n" + "long ".repeat(600) + "конец 🎫"
        editorScene(source, LIGHT) {
            val anchor = 4
            yes(field()[SemanticsActions.SetSelection].action!!.invoke(anchor, anchor, false))
            chatNodes()
            jump(Key.MoveEnd, shift = true)
            same(TextRange(anchor, source.length), field()[SemanticsProperties.TextSelectionRange])
            val range =
                chatNodes()
                    .mapNotNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }
                    .single()
            yes(range.maxValue() > 0)
            same(range.maxValue(), range.value())
            jump(Key.MoveHome, shift = true)
            same(TextRange(anchor, 0), field()[SemanticsProperties.TextSelectionRange])
            same(0f, range.value())
        }
    }
    test("editor: delayed highlighting cannot pull a selection back to its anchor") {
        val source = "int x; // Строка\n".repeat(2002)
        withEditorScene(source, DARK) {
            fun select(edge: Key, offset: Int, expected: TextRange) {
                window { jump(edge, shift = true) }
                waitFor("colors at offset $offset") {
                    window { layout().layoutInput.text.spanStyles.any { it.start == offset } }
                }
                window {
                    finishScroll()
                    same(expected, field()[SemanticsProperties.TextSelectionRange])
                    if (edge == Key.MoveHome) same(1, numbers().first())
                    else same(2003, numbers().last())
                }
            }
            select(Key.MoveEnd, source.lastIndexOf("int"), TextRange(0, source.length))
            window { jump(Key.MoveEnd) }
            select(Key.MoveHome, 0, TextRange(source.length, 0))
        }
    }
    test("editor: keypad jumps use the unsaved draft and Tab inserts at the new caret") {
        editorScene("int x;", LIGHT) {
            val edited = "int x;\n".repeat(90) + "return x;"
            replace(edited)
            jump(Key.NumPadMoveHome, command = MAC)
            same(1, numbers().first())
            jump(Key.NumPadMoveEnd, command = MAC)
            same(91, numbers().last())
            same(TextRange(edited.length), field()[SemanticsProperties.TextSelectionRange])
            yes(sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown)))
            same(edited + "\t", field()[SemanticsProperties.EditableText].text)
        }
    }
    test("editor: Edit keeps Java token colors and raw offsets through selection and typing") {
        val initial = "public class A {\n\t/* Привет\n\t   мир */ int n = 12;\n}"
        editorScene(initial, DARK) {
            val code = layout().layoutInput.text
            same(initial, code.text)
            same(DARK.keyword, code.colorAt("public"))
            same(DARK.comment, code.colorAt("мир"))
            same(DARK.number, code.colorAt("12"))
            val start = initial.indexOf("мир")
            yes(field()[SemanticsActions.SetSelection].action!!.invoke(start, start + 3, false))
            same(TextRange(start, start + 3), field()[SemanticsProperties.TextSelectionRange])
            val edited = "return \"Зал 🎫\";\n\t// 12"
            replace(edited)
            val current = layout().layoutInput.text
            same(edited, current.text)
            same(DARK.string, current.colorAt("Зал"))
            same(DARK.comment, current.colorAt("12"))
        }
    }
    test("editor: number logical lines once across wraps, blank lines and the final newline") {
        editorScene("long ".repeat(20) + "\n\nint n;\n", LIGHT) {
            val measured = layout()
            yes(measured.lineCount > 4)
            same(listOf(1, 2, 3, 4), numbers())
            same(LIGHT.keyword, measured.layoutInput.text.colorAt("int"))
            replace("")
            same(listOf(1), numbers())
            replace("\n\n")
            same(listOf(1, 2, 3), numbers())
        }
    }
    test("editor: only visible line numbers are laid out and a wrapped row keeps its number") {
        val source = "public ".repeat(50) + "\n" + "int x;\n".repeat(250)
        editorScene(source, DARK) {
            val result = layout()
            val lines = DraftLines(source)
            val visible = numbers()
            yes(visible.first() == 1 && visible.size in 2..15)
            val continuation = result.getLineTop(2).toInt() + 2
            same(0..0, lines.visible(result, continuation, 6))
            val row = result.getLineForOffset(lines.start(209))
            val top = result.getLineTop(row).toInt() + 2
            same(209..209, lines.visible(result, top, 5))
            same(IntRange.EMPTY, DraftLines("other").visible(result, top, 5))
        }
    }
    test("editor: long lines stay editable and highlighting resumes at the next source line") {
        val source = "x".repeat(8000) + "\n\tval title = \"Звёзды\""
        val lines = DraftLines(source)
        val input = AnnotatedString(source)
        val result = lines.tint("kt", 0..1, LIGHT).filter(input)
        same(source, result.text.text)
        same(LIGHT.keyword, result.text.colorAt("val"))
        same(LIGHT.string, result.text.colorAt("Звёзды"))
        val caret = source.indexOf("Звёзды")
        same(caret, result.offsetMapping.transformedToOriginal(caret))
    }
    test("editor: a large draft preserves multiline context above a page and ignores stale work") {
        val source = "/*\n" + "return 42;\n".repeat(3000) + "*/\n\treturn 23;\n"
        val lines = DraftLines(source)
        val page = lines.page(2999..3002)
        val input = AnnotatedString(source)
        val colors = lines.tint("java", page, LIGHT)
        val result = colors.filter(input)
        same(source, result.text.text)
        yes(result.text.spanStyles.size in 2..200)
        yes(result.text.spanStyles.all { it.start >= lines.start(page.first) })
        same(LIGHT.comment, result.text.spanStyles.first().item.color)
        same(LIGHT.number, result.text.colorAt("23;"))
        same(source.length, result.offsetMapping.originalToTransformed(source.length))
        val next = AnnotatedString("edited")
        same(next, colors.filter(next).text)
        same(input, lines.tint("java", page, LIGHT) { true }.filter(input).text)
        same(input, lines.tint("txt", page, LIGHT).filter(input).text)
    }
}

private fun AnnotatedString.colorAt(word: String) =
    spanStyles.firstOrNull { text.indexOf(word) in it.start until it.end }?.item?.color

private fun ImageComposeScene.jump(key: Key, shift: Boolean = false, command: Boolean = false) {
    fun event(type: KeyEventType) =
        KeyEvent(
            key,
            type,
            isCtrlPressed = !command,
            isMetaPressed = command,
            isShiftPressed = shift,
        )
    yes(sendKeyEvent(event(KeyEventType.KeyDown)))
    sendKeyEvent(event(KeyEventType.KeyUp))
    repeat(3) { chatNodes() }
}

private fun ImageComposeScene.finishScroll() {
    // Advance the scene clock past the automatic scroll without sleeping on the UI thread.
    chatNodes()
    val start = System.nanoTime()
    repeat(12) { render(start + it * 80_000_000L).close() }
}

private fun ImageComposeScene.field() =
    chatNodes().single { SemanticsActions.SetText in it.config }.config

private fun ImageComposeScene.layout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    yes(field()[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
    return results.single()
}

private fun ImageComposeScene.replace(text: String) {
    yes(field()[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
    chatNodes()
    same(text, field()[SemanticsProperties.EditableText].text)
}

private fun ImageComposeScene.numbers(): List<Int> {
    chatNodes()
    return chatNodes()
        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
        .mapNotNull { it.text.toIntOrNull() }
}

private fun editorScene(text: String, palette: Palette, inspect: ImageComposeScene.() -> Unit) {
    withEditorScene(text, palette) { window { inspect() } }
}

private fun withEditorScene(
    text: String,
    palette: Palette,
    editing: Boolean = true,
    name: String = "Example.java",
    clipboard: Clipboard? = null,
    inspect: ImageComposeScene.() -> Unit,
) {
    val bench = Bench(FakeProvider(0))
    val app = App(bench.services, bench.engine)
    val file = Files.writeString(bench.dir.resolve(name), text)
    val workspace = window {
        app.openProject(bench.dir)
        app.workspace!!.also { it.editor.open(file) }
    }
    val editor = workspace.editor
    try {
        val tab = window { editor.current as Tab.OpenFile }
        waitFor("Java file") { window { editor.content(tab) != null } }
        val scene = window {
            if (editing) editor.edit(tab)
            ImageComposeScene(420, 340) {
                val window =
                    object : WindowInfo by LocalWindowInfo.current {
                        override val isWindowFocused = true
                    }
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalClipboard provides (clipboard ?: LocalClipboard.current),
                    LocalWindowInfo provides window,
                ) {
                    Box(Modifier.focusRequester(app.workFocus).focusGroup()) {
                        EditorPanel(app, workspace, Modifier)
                    }
                }
            }
        }
        try {
            window {
                scene.chatNodes()
                scene.chatNodes()
            }
            scene.inspect()
        } finally {
            window { scene.close() }
        }
        same(text, Files.readString(file))
    } finally {
        window { app.closeProject(workspace) }
        bench.close()
        bench.provider.close()
    }
}

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}
