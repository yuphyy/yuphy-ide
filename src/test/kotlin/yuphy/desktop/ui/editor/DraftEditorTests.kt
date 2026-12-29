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
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.MAC
import yuphy.desktop.testing.*
import yuphy.desktop.ui.chat.chatNodes
import yuphy.desktop.ui.chat.clickChatControl
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun draftEditorTests() {
    test("Ctrl+Tab cycles in strip order, keeps drafts and previews, and respects dialogs") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val notes = Files.writeString(bench.dir.resolve("notes.txt"), "original")
        val image = Files.copy(Path.of("icons/icon.png"), bench.dir.resolve("preview.png"))
        val workspace = window {
            app.openProject(bench.dir)
            app.workspace!!
        }
        val editor = workspace.editor
        fun press(shift: Boolean = false, ctrl: Boolean = true, alt: Boolean = false) =
            globalKey(
                app,
                KeyEvent(
                    Key.Tab,
                    KeyEventType.KeyDown,
                    isCtrlPressed = ctrl,
                    isShiftPressed = shift,
                    isAltPressed = alt,
                ),
            )
        try {
            val first = window {
                yes(!press())
                editor.open(notes)
                yes(!press())
                editor.current as Tab.OpenFile
            }
            waitFor("editable tab") { window { editor.content(first) != null } }
            window {
                editor.edit(first)
                first.draft!!.change("unsaved")
                editor.open(image)
                val preview = editor.current as Tab.OpenFile
                preview.zoom = 150
                val last = Tab.Versions("change.txt", "", "before", "after")
                editor.show(last)
                yes(!press(ctrl = false) && !press(alt = true))
                yes(!globalKey(app, KeyEvent(Key.Tab, KeyEventType.KeyUp, isCtrlPressed = true)))
                app.searchShown = true
                yes(!press())
                app.searchShown = false
                same(last, editor.current)
                yes(press())
                same(first, editor.current)
                same("unsaved", first.draft!!.text)
                yes(press(shift = true))
                same(last, editor.current)
                yes(press(shift = true))
                same(preview, editor.current)
                same(150, preview.zoom)
                yes(press())
                same(last, editor.current)
                editor.toggle()
                yes(!press() && !editor.visible)
                same(last, editor.current)
                app.closing.tabs(workspace)
                app.closing.discard()
            }
            same("original", Files.readString(notes))
        } finally {
            window { app.closeProject(workspace) }
            bench.close()
            bench.provider.close()
        }
    }

    test("tabs: toolbar and right click close a tab, all others or all, including preview") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val image = Files.copy(Path.of("icons/icon.png"), bench.dir.resolve("example.png"))
        val notes = Files.writeString(bench.dir.resolve("notes.txt"), "Read me")
        val workspace = window {
            app.openProject(bench.dir)
            app.workspace!!
        }
        val editor = workspace.editor
        try {
            val preview = window {
                editor.open(image)
                (editor.current as Tab.OpenFile).also { it.zoom = 150 }
            }
            waitFor("preview in a tab") { window { editor.content(preview) != null } }
            val scene = window {
                editor.open(notes)
                val comparison = Tab.Versions("other.txt", "before", "a", "b")
                editor.show(comparison)
                ImageComposeScene(860, 440) { EditorPanel(app, workspace, Modifier) }
            }
            try {
                window {
                    scene.clickChatControl("Tab actions")
                    scene.clickChatControl("Close tab")
                    yes(editor.tabs.none { it is Tab.Versions })
                    same(2, editor.tabs.size)
                }
                fun visible(label: String) = window {
                    scene.chatNodes().any { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                            it.text == label
                        }
                    }
                }
                waitFor("show notes after closing comparison") { !visible("other.txt") }
                window {
                    val point =
                        scene
                            .chatNodes()
                            .first { node ->
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                                    it.text == "example.png"
                                }
                            }
                            .boundsInRoot
                            .center
                    for (type in listOf(PointerEventType.Press, PointerEventType.Release)) {
                        scene.sendPointerEvent(
                            type,
                            point,
                            type = PointerType.Mouse,
                            buttons =
                                PointerButtons(isSecondaryPressed = type == PointerEventType.Press),
                            button = PointerButton.Secondary,
                        )
                    }
                    scene.clickChatControl("Close other tabs")
                    same(preview, editor.tabs.single())
                    same(preview, editor.current)
                    same(150, preview.zoom)
                }
                waitFor("preview toolbar") { visible("Preview") && !visible("notes.txt") }
                window {
                    scene.clickChatControl("Tab actions")
                    scene.clickChatControl("Close all tabs")
                    yes(editor.tabs.isEmpty() && !editor.visible && editor.current == null)
                }
            } finally {
                window { scene.close() }
            }
        } finally {
            window { app.closeProject(workspace) }
            bench.close()
            bench.provider.close()
        }
    }

    test("tabs: keep a dirty tab, cancel a group discard, then save and discard separately") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val w = window {
            app.openProject(bench.dir)
            app.workspace!!
        }
        val editor = w.editor
        fun draft(name: String): Tab.OpenFile {
            val file = Files.writeString(bench.dir.resolve(name), "original")
            val tab = window {
                editor.open(file)
                editor.current as Tab.OpenFile
            }
            waitFor("read $name") { window { editor.content(tab) != null } }
            window {
                editor.edit(tab)
                tab.draft!!.change("edit $name")
            }
            return tab
        }
        try {
            val keep = draft("keep.txt")
            val first = draft("first.txt")
            val second = draft("second.txt")
            window {
                app.closing.tabs(w, keep)
                same(first, app.closing.pending?.tab)
                app.closing.discard()
                same(second, app.closing.pending?.tab)
                app.closing.cancel()
                same(3, editor.tabs.size)
                same("edit first.txt", first.draft!!.text)
                app.closing.tabs(w, keep)
                app.closing.discard()
                app.closing.save()
            }
            waitFor("saved the second file") { window { editor.tabs.size == 1 } }
            same("original", Files.readString(first.file))
            same("edit second.txt", Files.readString(second.file))
            window {
                same(keep, editor.current)
                yes(keep.draft!!.dirty)
                app.closing.tabs(w)
                same(keep, app.closing.pending?.tab)
                app.closing.discard()
                yes(editor.tabs.isEmpty())
            }
            same("original", Files.readString(keep.file))
        } finally {
            window { app.closeProject(w) }
            bench.close()
            bench.provider.close()
        }
    }

    test("tabs: a failed save stops closing, and a draft comparison can be kept on its own") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val file = Files.writeString(bench.dir.resolve("plan.md"), "original")
        val workspace = window {
            app.openProject(bench.dir)
            app.workspace!!
        }
        val editor = workspace.editor
        try {
            val fileTab = window {
                editor.open(file)
                editor.current as Tab.OpenFile
            }
            waitFor("plan") { window { editor.content(fileTab) != null } }
            Files.writeString(file, "on disk")
            window {
                editor.edit(fileTab)
                fileTab.draft!!.change("mine")
                editor.show(Tab.Versions("earlier.md", "old", "a", "b"))
                app.closing.tabs(workspace)
                app.closing.save()
            }
            waitFor("conflict") { window { fileTab.draft!!.conflict != null } }
            window {
                same(fileTab, editor.current)
                same(2, editor.tabs.size)
                editor.compareDraft(fileTab)
                val comparison = editor.current as Tab.Versions
                app.closing.tabs(workspace, comparison)
                same(fileTab, app.closing.pending?.tab)
                app.closing.discard()
                same(comparison, editor.tabs.single())
                same(comparison, editor.current)
                same("mine", comparison.after)
                same("on disk", comparison.before)
            }
            same("on disk", Files.readString(file))
        } finally {
            window { app.closeProject(workspace) }
            bench.close()
            bench.provider.close()
        }
    }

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
            fun saved(text: String) =
                waitFor("saved text in editor") {
                    window {
                        // Compose removes SetText while the field is read-only during the save.
                        val field = fields().singleOrNull() ?: return@window false
                        field[SemanticsProperties.EditableText].text == text && !tab.draft!!.dirty
                    }
                }
            saved("new text\n")
            same("new text\n", Files.readString(file))
            window { editor.save(tab, undo = true) }
            saved("new text")
            same("new text", Files.readString(file))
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
