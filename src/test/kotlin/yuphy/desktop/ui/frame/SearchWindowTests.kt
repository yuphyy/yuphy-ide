// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.desktop.ui.editor.EditorPanel
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.SearchMode
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun searchWindowTests() {
    test("project search: stopping a search and delivering old results after the newest") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val folder = Files.createTempDirectory("search")
        Files.writeString(folder.resolve("Settings.kt"), "first\nsecond")
        val callbacks = LinkedBlockingQueue<() -> Unit>()
        val project = onUi {
            Workspace(
                bench.services,
                bench.engine,
                bench.services.projects.open(folder),
                { callbacks.add(it) },
                {},
            )
        }
        val state = SearchState(app, project)
        fun next() = requireNotNull(callbacks.poll(5, TimeUnit.SECONDS))
        fun submit(query: String): () -> Unit {
            onUi { state.find(query, SearchMode.CONTENT) }
            onUi(next()) // timer
            return next() // hold the worker's result until the test releases it
        }
        try {
            val late = submit("first")
            val current = submit("second")
            onUi(current)
            onUi(late)
            onUi {
                same(2, state.hits.single().match!!.line)
                yes(!state.busy)
            }
            val stopped = submit("first")
            onUi { state.stop() }
            onUi(stopped)
            onUi {
                yes(state.hits.isEmpty() && state.retry && !state.busy)
                project.conversations.add(
                    Chat().apply { title = "Settings guide" },
                    Message(),
                    Message(),
                )
                state.find("Settings", SearchMode.QUICK)
            }
            onUi(next())
            onUi {
                same(
                    listOf("Settings.kt", "Settings guide", "Settings"),
                    state.hits.map { it.title },
                )
            }
            yes(bench.provider.requests.isEmpty())
        } finally {
            onUi { project.dispose() }
            bench.close()
            bench.provider.close()
        }
    }

    test("project search: shortcut, keyboard selection, jump to a later match and Escape") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        val file =
            Files.writeString(
                bench.dir.resolve("Мои заметки.txt"),
                "первый пример\n" + "строка\n".repeat(80) + "конец " + "x".repeat(100) + "Пример",
            )
        val find =
            KeyEvent(
                Key.F,
                KeyEventType.KeyDown,
                isCtrlPressed = !MAC,
                isMetaPressed = MAC,
                isShiftPressed = true,
            )
        val scene = window {
            app.openProject(bench.dir)
            yes(globalKey(app, find))
            same(SearchMode.CONTENT, app.searchMode)
            ImageComposeScene(680, 420) {
                Box {
                    EditorPanel(
                        app,
                        app.workspace!!,
                        Modifier.focusRequester(app.workFocus).focusGroup(),
                    )
                    if (app.searchShown) SearchWindow(app, app.workspace!!)
                }
            }
        }
        fun render(): List<SemanticsNode> {
            Snapshot.sendApplyNotifications()
            scene.render().close()
            return scene.semanticsOwners.flatMap { it.rootSemanticsNode.descendants() }
        }
        fun labels() =
            render().flatMap { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            }
        try {
            waitFor("project search field") {
                window { render().any { it.config.getOrNull(SemanticsProperties.Focused) == true } }
            }
            window {
                val field = render().single { SemanticsActions.SetText in it.config }
                yes(
                    field.config[SemanticsActions.SetText]
                        .action!!
                        .invoke(AnnotatedString("пример"))
                )
            }
            waitFor("matching lines") {
                window { labels().containsAll(listOf("Мои заметки.txt", ":82", "первый пример")) }
            }
            window {
                yes(scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown)))
                yes(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)))
                val tab = app.workspace!!.editor.current as Tab.OpenFile
                same(file, tab.file)
                same(82, tab.line)
                yes(!tab.selectLine)
                yes(!app.searchShown)
            }
            waitFor("second match visible") {
                window {
                    val text = labels()
                    "2 / 2" in text &&
                        text.any { it.startsWith("конец ") } &&
                        render().any {
                            val scroll =
                                it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
                            scroll != null && scroll.value() > 0
                        }
                }
            }
            window {
                val escape = KeyEvent(Key.Escape, KeyEventType.KeyDown)
                yes(globalKey(app, escape))
                yes(globalKey(app, find))
                yes(globalKey(app, escape))
                yes(!app.searchShown)
                app.showTalk(true)
                yes(!globalKey(app, find))
            }
            yes(bench.provider.requests.isEmpty())
        } finally {
            window {
                scene.close()
                app.project?.let { app.closeProject(it) }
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
