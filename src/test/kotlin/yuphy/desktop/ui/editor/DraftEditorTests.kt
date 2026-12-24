// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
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
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun draftEditorTests() {
    test("editor: focus, unsaved marker, find in draft, save shortcut, cancel and save on close") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val file = Files.writeString(bench.dir.resolve("Notes.txt"), "old")
        val workspace = window {
            app.openProject(bench.dir)
            app.workspace!!.also { it.editor.open(file) }
        }
        val editor = workspace.editor
        val tab = window { editor.current as Tab.OpenFile }
        waitFor("file view") { window { editor.content(tab) != null } }
        val scene = window {
            editor.edit(tab)
            ImageComposeScene(580, 320) {
                Box(Modifier.focusRequester(app.workFocus).focusGroup()) {
                    EditorPanel(app, workspace, Modifier)
                    UnsavedFiles(app.closing)
                }
            }
        }
        fun render(): List<SemanticsConfiguration> {
            Snapshot.sendApplyNotifications()
            scene.render().close()
            return scene.semanticsOwners.flatMap { it.rootSemanticsNode.configurations() }
        }
        fun fields() = render().filter { SemanticsActions.SetText in it }
        fun type(text: String) = window {
            val field = fields().single { it[SemanticsProperties.Focused] }
            yes(field[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        }
        fun expect(text: String) =
            waitFor(text) {
                window {
                    render().any { node ->
                        node.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                    }
                }
            }
        fun shortcut(key: Key) = window {
            yes(
                globalKey(
                    app,
                    KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = !MAC, isMetaPressed = MAC),
                )
            )
        }
        fun focused() =
            waitFor("draft focus") {
                window { fields().singleOrNull()?.getOrNull(SemanticsProperties.Focused) == true }
            }
        try {
            focused()
            type("new text")
            expect("● Notes.txt")
            same("old", Files.readString(file))
            shortcut(Key.F)
            waitFor("find in draft") {
                window { fields().let { it.size == 2 && it.first()[SemanticsProperties.Focused] } }
            }
            type("new")
            expect("1 / 1")
            window { yes(globalKey(app, KeyEvent(Key.Escape, KeyEventType.KeyDown))) }
            focused()
            shortcut(Key.S)
            expect("Undo save")
            same("new text", Files.readString(file))
            type("new text\n")
            shortcut(Key.S)
            waitFor("normalized text after save") {
                window {
                    // Compose removes SetText while the field is read-only during the save.
                    val field = fields().singleOrNull() ?: return@window false
                    field[SemanticsProperties.EditableText].text == "new text" && !tab.draft!!.dirty
                }
            }
            type("second edit")
            shortcut(Key.W)
            expect("Save changes before closing?")
            window {
                yes(globalKey(app, KeyEvent(Key.Escape, KeyEventType.KeyDown)))
                same(null, app.closing.pending)
                same("second edit", tab.draft!!.text)
            }
            focused()
            shortcut(Key.W)
            window { app.closing.save() }
            waitFor("saved and closed") { window { editor.tabs.isEmpty() } }
            same("second edit", Files.readString(file))
        } finally {
            window {
                scene.close()
                app.closeProject(workspace)
            }
            bench.close()
            bench.provider.close()
        }
    }

    test(
        "editor: hidden drafts block project close and exit, conflicts return to the affected file"
    ) {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val first = Files.writeString(bench.dir.resolve("first.txt"), "one")
        val second = Files.writeString(bench.dir.resolve("second.txt"), "two")
        val workspace = window {
            app.openProject(bench.dir)
            app.workspace!!
        }
        val editor = workspace.editor
        var exited = false
        try {
            val tabs =
                listOf(first, second).map { file ->
                    val tab = window {
                        editor.open(file)
                        editor.current as Tab.OpenFile
                    }
                    waitFor("file view") { window { editor.content(tab) != null } }
                    window {
                        editor.edit(tab)
                        tab.draft!!.change("mine")
                    }
                    tab
                }
            Files.writeString(first, "disk")
            window {
                editor.toggle()
                app.closeProject(workspace)
                same(tabs.first(), app.closing.pending?.tab)
                app.closing.save()
            }
            waitFor("show conflict") {
                window { editor.visible && tabs.first().draft!!.conflict != null }
            }
            same("disk", Files.readString(first))
            window {
                same(tabs.first(), editor.current)
                app.closing.request(app.projects) { exited = true }
                app.closing.discard()
                yes(!exited)
                same(tabs.last(), app.closing.pending?.tab)
                app.closing.discard()
                yes(exited)
            }
            same("two", Files.readString(second))
        } finally {
            window { app.closeProject(workspace) }
            bench.close()
            bench.provider.close()
        }
    }
}

private fun SemanticsNode.configurations(): List<SemanticsConfiguration> =
    listOf(config) + children.flatMap { it.configurations() }

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}
