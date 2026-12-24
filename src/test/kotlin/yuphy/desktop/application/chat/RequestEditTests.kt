package yuphy.desktop.application.chat

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.*
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun requestEditTests(bench: Bench) {
    test("edit: an independent transcript up to the question, files and no grant or bb thread") {
        val dir = Files.createTempDirectory("edited request ").toRealPath()
        val file = Files.writeString(dir.resolve("Май.txt"), "one\ntwo")
        val w = onUi { bench.workspace(dir).apply { load() } }
        try {
            val chat =
                Chat().apply {
                    id = "original"
                    connection = "main"
                    access = "full"
                }
            val original = onUi { checkCancel(w, chat, file) }
            bench.provider.then(FakeProvider.text("new-answer"))
            onUi {
                w.answers.edit(original)
                val edit = w.answers.editing!!
                edit.draft.replace("  revised-question  ")
                yes(w.answers.sendEdit(edit))
                yes(!w.answers.sendEdit(edit))
                yes(!w.selection.fullOnce && !w.answers.activeFullOnce)
                same("", w.chat!!.access)
                yes(w.draft.files.isEmpty() && w.draft.text.isEmpty())
            }
            waitFor("edited answer") { !w.answers.busy }
            val sent = bench.provider.last().toString()
            yes("first-question" in sent && "first-answer" in sent && "revised-question" in sent)
            yes("original-question" !in sent && "later-answer" !in sent)
            yes("Май.txt" in sent && "lines 1–2" in sent)
            onUi {
                val fork = w.chat!!
                yes(fork.id != chat.id && fork.messages[0] !== chat.messages[0])
                same("revised-question", fork.title)
                same(4, fork.messages.size)
                same("new-answer", fork.messages.last().plain)
                yes(fork.messages[1].edited.isEmpty() && fork.bbTasks.isEmpty())
                same(2, w.conversations.all.size)
                w.openChat(chat)
                same("in progress", w.draft.text)
                same(file, w.draft.files.single().path)
                same("original-question", original.text)
                same("later-answer", chat.messages.last().plain)
                same("original-thread", chat.messages.last().bbTask!!.thread)
                checkReload(w, chat)
                w.answers.edit(original)
                w.openChat(fork)
                same(null, w.answers.editing)
            }
        } finally {
            onUi { w.dispose() }
        }
    }
}

private fun checkCancel(w: Workspace, chat: Chat, file: Path): Message {
    val first =
        Message().apply {
            role = Message.USER
            text = "first-question"
        }
    val answer =
        Message().apply {
            role = Message.ASSISTANT
            parts.add(
                AnswerPart().apply {
                    type = "text"
                    text = "first-answer"
                }
            )
            edited.add(EditedFile().apply { run = "original-change" })
            finish()
        }
    w.conversations.add(chat, first, answer)
    w.openChat(chat)
    w.draft.attach(listOf(file), 1, 2)
    val source = w.draft.take("original-question").toMessage()
    val later =
        Message().apply {
            role = Message.ASSISTANT
            parts.add(
                AnswerPart().apply {
                    type = "text"
                    text = "later-answer"
                }
            )
            bbTask = BbTask().apply { thread = "original-thread" }
            finish()
        }
    w.conversations.add(chat, source, later)
    w.draft.replace("in progress")
    w.draft.attach(listOf(file))
    w.selection.allowOnce(true)
    w.answers.edit(answer)
    same(null, w.answers.editing)
    w.answers.edit(source)
    val edit = w.answers.editing!!
    same(source.text, edit.draft.text)
    same("Май.txt:1–2", edit.draft.files.single().shown)
    edit.draft.detach(edit.draft.files.single())
    edit.draft.replace("   ")
    yes(!w.answers.sendEdit(edit))
    w.answers.cancelEdit()
    yes(w.selection.fullOnce)
    same("in progress", w.draft.text)
    yes(!w.answers.sendEdit(edit))
    return source
}

private fun checkReload(w: Workspace, chat: Chat) {
    val state = ChatState().apply { chats.add(chat) }
    val saved = ChatJson.write(state)
    yes("attachments" !in saved && "edited request " !in saved)
    val reloaded = ChatJson.read(saved).chats.single()
    val past = RequestEdit(w.scope, reloaded.messages[2])
    same(listOf("Май.txt:1–2"), past.missing)
    yes(past.draft.files.isEmpty())
}
