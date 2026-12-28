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
