// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import java.nio.file.Files
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.Root
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun projectFileDragTests() {
    test("file-first start, hidden project panel and chat visibility preserve drafts") {
        val b = Bench(FakeProvider(0))
        val dir = Files.createDirectory(b.dir.resolve("Проект Java"))
        val app = App(b.services, b.engine)
        val scene = window {
            app.update { it.copy(animations = false, language = "en", model = "", baseUrl = "") }
            app.openProject(dir)
            app.side = null
            app.bottom = null
            ImageComposeScene(940, 656) { Root(app) {} }
        }
        val w = app.workspace!!
        try {
            waitFor("file-first start") {
                window { scene.row("Start with your first file") != null }
            }
            window {
                val button = requireNotNull(scene.row("Create file"))
                scene.mouse(PointerEventType.Press, button)
                scene.mouse(PointerEventType.Release, button)
            }
            waitFor("name field") {
                window { scene.row("New file") != null && app.side == Side.FILES }
            }
            window {
                yes(scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
                w.draft.replace("my draft")
                w.editor.open(Files.writeString(dir.resolve("Main.java"), "class Main {}"))
            }
            waitFor("draft stays open") { window { scene.row("Hide chat") != null } }
            for (label in listOf("Hide chat", "Show chat")) {
                window {
                    val button = requireNotNull(scene.row(label))
                    scene.mouse(PointerEventType.Press, button)
                    scene.mouse(PointerEventType.Release, button)
                }
                waitFor("chat visibility") {
                    window {
                        scene.row(if (label == "Hide chat") "Show chat" else "Hide chat") != null
                    }
                }
                same("my draft", w.draft.text)
            }
            yes(!w.scope.gitEnabled && b.provider.requests.isEmpty())
        } finally {
            window {
                scene.close()
                app.closeProject(w)
            }
            b.close()
            b.provider.close()
        }
    }
    for (action in listOf("tree", "line", "pulls")) test("editor navigation from $action") {
        val b = Bench(FakeProvider(0))
        val a =
            Files.writeString(b.dir.resolve("First.java"), (1..20).joinToString("\n") { "row $it" })
        val other = Files.writeString(b.dir.resolve("Other.java"), "untouched")
        val app = App(b.services, b.engine)
        val scene = window {
            app.update { it.copy(animations = false) }
            app.openProject(b.dir)
            app.side = Side.FILES
            app.bottom = null
            ImageComposeScene(1100, 740) { Root(app) {} }
        }
        val editor = app.workspace!!.editor
        try {
            waitFor("tree ready") { window { scene.row("First.java") != null } }
            for (file in listOf(a, other)) {
                window { editor.open(file) }
                waitFor("draft ready") {
                    window {
                        val tab = editor.current as Tab.OpenFile
                        editor.edit(tab)
                        scene.render().close()
                        tab.draft != null
                    }
                }
            }
            if (action == "line") {
                for (number in listOf(8, 11, 9, 10, 10)) {
                    val draft = window {
                        val draft = (editor.tabs.first() as Tab.OpenFile).draft!!
                        draft.caret = 3
                        editor.open(a, number)
                        draft
                    }
                    waitFor("explicit jump to $number", 5) {
                        window {
                            scene.render().close()
                            draft.caret == draft.text.indexOf("row $number")
                        }
                    }
                }
            } else
                window {
                    when (action) {
                        "tree" ->
                            repeat(10) { i ->
                                val name = if (i % 2 == 0) "First.java" else "Other.java"
                                val pos = requireNotNull(scene.row(name))
                                scene.mouse(PointerEventType.Press, pos)
                                scene.mouse(PointerEventType.Release, pos)
                                repeat(i % 3) { scene.render().close() }
                                yes(editor.treeFocus)
                                same(name, editor.current?.title)
                                yes(scene.sendKeyEvent(KeyEvent(Key.F2, KeyEventType.KeyDown)))
                                yes(
                                    scene.row(yuphy.desktop.common.tr("Rename", "Переименовать")) !=
                                        null
                                )
                                yes(scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
                                scene.render().close()
                                yes(
                                    editor.tabs.filterIsInstance<Tab.OpenFile>().all {
                                        it.draft?.dirty == false
                                    }
                                )
                            }
                        else -> {
                            editor.show(Tab.Pulls())
                            scene.render().close()
                            same(null, app.side)
                            app.side = Side.FILES
                            same(Side.FILES, app.side)
                            yes(editor.current !is Tab.Pulls)
                            yes(editor.tabs.any { it is Tab.Pulls })
                        }
                    }
                }
            if (action == "pulls")
                waitFor("file tree returned") {
                    window { scene.row("First.java") != null && scene.row("Other.java") != null }
                }
        } finally {
            window {
                scene.close()
                app.closeProject(app.workspace!!)
            }
            b.close()
            b.provider.close()
        }
    }
    test("tree: mouse drag to chat, cancel, repeat, keep draft and click to open") {
        val bench = Bench(FakeProvider(0))
        val name = "Задачи на май.md"
        val file = Files.writeString(bench.dir.resolve(name), "original")
        val app = App(bench.services, bench.engine)
        val scene = window {
            app.update { it.copy(animations = false) }
            app.openProject(bench.dir)
            app.side = Side.FILES
            app.bottom = null
            app.workspace!!.draft.replace("keep me")
            ImageComposeScene(1100, 740) { Root(app) {} }
        }
        try {
            waitFor("project file in tree") { window { scene.row(name) != null } }
            window {
                val start = requireNotNull(scene.row(name))
                val target = app.fileDrag.chatBounds.center
                yes(target.x > start.x)
                val workspace = app.workspace!!
                val draft = workspace.draft
                fun startDrag() {
                    scene.mouse(PointerEventType.Press, start)
                    scene.mouse(PointerEventType.Move, start + Offset(40f, 0f))
                    scene.mouse(PointerEventType.Move, target)
                    same(file, app.fileDrag.file)
                    yes(app.fileDrag.overChat)
                }
                startDrag()
                scene.mouse(PointerEventType.Release, start)
                yes(draft.files.isEmpty() && app.fileDrag.file == null)
                startDrag()
                yes(globalKey(app, KeyEvent(Key.Escape, KeyEventType.KeyDown)))
                scene.mouse(PointerEventType.Release, target)
                yes(draft.files.isEmpty())
                repeat(2) {
                    startDrag()
                    scene.mouse(PointerEventType.Release, target)
                    same(file, draft.files.single().path)
                    same(name, draft.files.single().shown)
                    yes(!app.fileDrag.overChat)
                }
                same("keep me", draft.text)
                yes(workspace.editor.current == null && workspace.answers.queue.isEmpty())
                scene.mouse(PointerEventType.Press, start)
                scene.mouse(PointerEventType.Release, start)
                same(file, (workspace.editor.current as Tab.OpenFile).file)
                yes(scene.sendKeyEvent(KeyEvent(Key.F2, KeyEventType.KeyDown)))
                yes(scene.row(yuphy.desktop.common.tr("Rename", "Переименовать")) != null)
                yes(scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
                same("keep me", draft.text)
            }
            waitFor("editable file") {
                window {
                    val editor = app.workspace!!.editor
                    val tab = editor.current as Tab.OpenFile
                    editor.edit(tab)
                    tab.draft != null
                }
            }
            window {
                val row = requireNotNull(scene.row(name))
                scene.mouse(PointerEventType.Press, row)
                scene.mouse(PointerEventType.Release, row)
                scene.render().close()
                yes(scene.sendKeyEvent(KeyEvent(Key.F2, KeyEventType.KeyDown)))
                yes(scene.row(yuphy.desktop.common.tr("Rename", "Переименовать")) != null)
            }
            same("original", Files.readString(file))
            yes(bench.provider.requests.isEmpty())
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

@OptIn(ExperimentalComposeUiApi::class)
private fun ImageComposeScene.mouse(type: PointerEventType, position: Offset) {
    sendPointerEvent(
        type,
        position,
        type = PointerType.Mouse,
        buttons = PointerButtons(isPrimaryPressed = type != PointerEventType.Release),
        button = if (type == PointerEventType.Move) null else PointerButton.Primary,
    )
    Snapshot.sendApplyNotifications()
    render().close()
}

@OptIn(ExperimentalComposeUiApi::class)
private fun ImageComposeScene.row(name: String): Offset? {
    Snapshot.sendApplyNotifications()
    render().close()
    fun find(node: SemanticsNode): Offset? {
        if (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == name })
            return node.boundsInRoot.center
        return node.children.firstNotNullOfOrNull(::find)
    }
    return semanticsOwners.firstNotNullOfOrNull { find(it.rootSemanticsNode) }
}

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}
