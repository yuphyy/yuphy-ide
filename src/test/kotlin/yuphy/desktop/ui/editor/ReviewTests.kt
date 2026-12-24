// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import java.nio.file.Files
import yuphy.desktop.application.editor.ReviewLines
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun SemanticsNode.tree(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.tree() }

@OptIn(ExperimentalComposeUiApi::class)
internal fun reviewTests() {
    test("review a deleted line in the original chat without sending or losing either draft") {
        val bench = Bench(FakeProvider(0))
        val w = bench.ws
        val app = App(bench.services, bench.engine)
        val path = Files.writeString(bench.dir.resolve("Cart file.kt"), "first\nlast")
        val change =
            EditedFile().apply {
                run = "test1"
                abs = path.toString()
                this.path = path.fileName.toString()
            }
        val owner =
            Chat().apply {
                id = "original"
                access = "read"
            }
        val other = Chat().apply { id = "other" }
        val tab = Tab.Compare(path, change.path, "first\nremoved\nlast", owner.id, change, null)
        try {
            onUi {
                w.conversations.add(owner, Message(), Message().apply { edited.add(change) })
                w.conversations.add(other, Message(), Message())
                w.openChat(owner)
                w.draft.replace("Previous note")
                w.draft.attach(listOf(path), 1, 1)
                w.editor.show(tab)
                w.openChat(other)
                w.draft.replace("Private draft")
                w.draft.attach(listOf(path), 2, 2)
                w.selection.allowOnce(true)
                yes(w.selection.fullOnce)
            }
            waitFor("comparison") { w.editor.content(tab) != null }
            onUi {
                val scene = ImageComposeScene(360, 440) { EditorPanel(app, w, Modifier) }
                try {
                    fun controls(): List<SemanticsNode> {
                        Snapshot.sendApplyNotifications()
                        scene.render().close()
                        return scene.semanticsOwners.flatMap { it.rootSemanticsNode.tree() }
                    }
                    fun click(label: String) {
                        val node =
                            controls().first { item ->
                                item.config.getOrNull(SemanticsProperties.Text)?.any {
                                    it.text == label
                                } == true
                            }
                        yes(node.config[SemanticsActions.OnClick].action!!.invoke())
                    }
                    click("2")
                    click("Request changes")
                    val field =
                        controls().single { it.config.getOrNull(SemanticsActions.SetText) != null }
                    yes(
                        field.config[SemanticsActions.SetText]
                            .action!!
                            .invoke(AnnotatedString("Keep this line."))
                    )
                    click("Add to draft")
                } finally {
                    scene.close()
                }
                same(owner, w.chat)
                same(
                    "Previous note\n\nPlease revise `Cart file.kt` (Before · line 2)\nKeep this line.",
                    w.draft.text,
                )
                same(1, w.draft.files.single().from)
                same("read", owner.access)
                yes(!w.selection.fullOnce && !w.answers.busy && w.answers.queue.isEmpty())
                same(2, owner.messages.size)
                same(listOf(change), owner.pendingChanges)
                val lines = ReviewLines.selected(w.editor.content(tab)!!.rows, 2..2)!!
                val previous = w.draft.text
                yes(!w.draftReview(tab, lines, "   "))
                change.accepted = true
                yes(!w.draftReview(tab, lines, "Late note"))
                same(previous, w.draft.text)
                w.openChat(other)
                same("Private draft", w.draft.text)
                same(2, w.draft.files.single().from)
                yes(!w.selection.fullOnce)
                w.openChat(owner)
                same(previous, w.draft.text)
                val different =
                    Tab.Compare(path, change.path, "original", other.id, EditedFile(), null)
                w.editor.show(different)
                same(null, w.editor.content(different))
                w.openChat(null)
                same("", w.draft.text)
                yes(w.draft.files.isEmpty())
                w.draft.replace("New question")
                w.openChat(other)
                w.deleteChat(other)
                same("New question", w.draft.text)
                yes(!w.draftReview(different, lines, "Deleted chat"))
                same(null, w.chat)
                same("New question", w.draft.text)
            }
            same("first\nlast", Files.readString(path))
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}
