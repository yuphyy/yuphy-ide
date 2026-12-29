// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import java.nio.file.Files
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.MAC
import yuphy.desktop.domain.text.FileMatches
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.engine.file.Diff
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun fileFindTests() {
    test("find uses physical source lines in drafts and both sides of a comparison") {
        val text = (1..700).joinToString("\n") { "// Строка $it" }
        same("305:4", DraftLines(text).position(text.indexOf("Строка 305")))
        same("-3:1", matchPosition(Diff.Row('-', 3, 0, "OLD3"), 0))
        same("2:1", matchPosition(Diff.Row('+', 0, 2, "NEW2"), 0))
        same("3:1", matchPosition(Diff.Row(' ', 5, 3, "last"), 0))
    }

    test("find in file: current highlight, wrap in both directions and very long lines") {
        val line = "bar bar " + "x".repeat(6000) + "BAR"
        val rows = listOf(Diff.Row(' ', 1, 1, line))
        val first = FindSelection(FileMatches(rows, "bar"))
        val last = first.move(-1)
        same(2, last.index)
        same(0, last.move(1).index)
        val code = AnnotatedString(line)
        for (palette in listOf(LIGHT, DARK)) {
            val hits = first.highlight(code, 0, palette).spanStyles
            same(listOf(palette.accent, palette.soft), hits.map { it.item.background })
            val deep = last.highlight(code, 0, palette)
            val active = deep.spanStyles.single()
            same(palette.accent, active.item.background)
            same("BAR", deep.text.substring(active.start, active.end))
        }
        val none = FindSelection(FileMatches(rows, "missing"))
        same(null, none.move(1).row)
        same(code, none.highlight(code, 0, DARK))
    }

    test("find in file: Ctrl+F, Enter, Shift+Enter, no results, Escape and tab changes") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val text = "first needle\n" + "filler\n".repeat(80) + "last " + "a".repeat(90) + "needle"
        val file = Files.writeString(bench.dir.resolve("Notes.txt"), text)
        val editor = window {
            app.openProject(bench.dir)
            app.workspace!!.editor.also { it.open(file) }
        }
        waitFor("text file") { window { editor.content(editor.current!!) != null } }
        val scene = window {
            ImageComposeScene(280, 300) {
                Column(Modifier.focusRequester(app.workFocus).focusGroup()) {
                    BasicTextField("draft", {})
                    EditorPanel(app, app.workspace!!, Modifier)
                }
            }
        }
        fun render(): List<SemanticsNode> {
            Snapshot.sendApplyNotifications()
            scene.render().close()
            return scene.semanticsOwners.flatMap { it.rootSemanticsNode.descendants() }
        }
        fun fields() = render().filter { SemanticsActions.SetText in it.config }
        fun scrolledRight() =
            render().any {
                val range = it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
                range != null && range.value() > 0f
            }
        fun search(input: String) = window {
            val field = fields().last()
            yes(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(input)))
        }
        fun expect(label: String, line: String = "") =
            waitFor(label) {
                window {
                    val texts =
                        render().flatMap {
                            it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                        }
                    label in texts && (line.isEmpty() || texts.any { it.startsWith(line) })
                }
            }
        val find = KeyEvent(Key.F, KeyEventType.KeyDown, isCtrlPressed = !MAC, isMetaPressed = MAC)
        val escape = KeyEvent(Key.Escape, KeyEventType.KeyDown)
        try {
            window {
                yes(fields().single().config[SemanticsActions.RequestFocus].action!!.invoke())
                app.searchShown = true
                yes(!globalKey(app, find))
                app.searchShown = false
                yes(globalKey(app, find))
            }
            waitFor("find focus") {
                window {
                    fields().let { it.size == 2 && it.last().config[SemanticsProperties.Focused] }
                }
            }
            search("needle")
            expect("1 / 2", "first needle")
            window {
                yes(fields().first().config[SemanticsActions.RequestFocus].action!!.invoke())
                yes(globalKey(app, find))
            }
            waitFor("find again") { window { fields().last().config[SemanticsProperties.Focused] } }
            window { yes(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))) }
            expect("2 / 2", "last ")
            waitFor("long line") { window { scrolledRight() } }
            window {
                val number =
                    render().first {
                        it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == "82"
                    }
                yes(number.boundsInRoot.width > 0f && number.boundsInRoot.left >= 0f)
                yes(
                    render().any {
                        it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text ==
                            "82:96"
                    }
                )
            }

            window {
                yes(
                    scene.sendKeyEvent(
                        KeyEvent(Key.Enter, KeyEventType.KeyDown, isShiftPressed = true)
                    )
                )
            }
            expect("1 / 2", "first needle")
            waitFor("line start") { window { !scrolledRight() } }
            search("filler")
            search("absent")
            expect("No matches")
            window {
                yes(globalKey(app, escape))
                yes(!globalKey(app, escape))
            }
            waitFor("restored focus") {
                window {
                    fields().singleOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true
                }
            }
            window {
                yes(globalKey(app, find))
                val original = editor.current!!
                editor.show(Tab.GitFlow())
                same(0, editor.findRequest)
                yes(!globalKey(app, find))
                editor.activate(original)
                same(0, editor.findRequest)
                editor.toggle()
                yes(!globalKey(app, find))
            }
            same(text, Files.readString(file))
        } finally {
            window {
                scene.close()
                app.closeProject(app.workspace!!)
            }
            bench.close()
            bench.provider.close()
        }
    }
}

private fun SemanticsNode.descendants(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.descendants() }

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}
