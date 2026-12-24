// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun messageQueueTests() {
    test(
        "queue: prepare before first send, reorder, edit in place, withdraw, remove, send one and resume"
    ) {
        withQueue { b ->
            val w = b.ws
            val a = w.answers
            val queue = a.outbox
            val file = Files.writeString(b.dir.resolve("Файл.txt"), "test")
            onUi {
                w.draft.attach(listOf(file), 2, 4)
                w.selection.allowOnce(true)
                a.submit("A", true)
                a.submit("B", true)
                a.submit("C", true)
                a.submit("C", true)
                a.submit("D", true)
                yes(w.chat == null && !a.busy && queue.paused)
                val (first, second, third, fourth, fifth) = a.queue.toList()
                yes(queue.remove(fourth) && !queue.remove(fourth))
                yes(third in a.queue)
                a.unqueue(fifth)
                same("D", w.draft.text)
                queue.move(first, 1)
                a.edit(first)
                val edit = a.editing!!
                same(first.files, edit.draft.files)
                edit.draft.replace("revised")
                yes(a.sendEdit(edit))
                same(listOf("B", "revised", "C"), a.queue.map { it.text })
                yes(a.queue.none { it.fullOnce != null })
                same("Файл.txt:2–4", a.queue[1].files.single().shown)
                b.provider.then(FakeProvider.text("sent C"))
                queue.sendNow(third)
                queue.sendNow(third)
                same(second, a.queue.first())
            }
            waitFor("send only the selected item") { !a.busy }
            same(1, b.provider.requests.size)
            b.provider.then(FakeProvider.text("sent B"), FakeProvider.text("sent A"))
            onUi {
                same("D", w.draft.text)
                yes(queue.paused)
                val chat = w.chat
                w.openChat(null)
                yes(a.queue.isEmpty())
                w.openChat(chat)
                same(2, a.queue.size)
                queue.resume()
            }
            waitFor("drain queue") { !a.busy }
            same(
                listOf("C", "B", "revised"),
                w.chat!!.messages.filterNot { it.byAgent }.map { it.text },
            )
            yes(a.queue.isEmpty())
            same("D", w.draft.text)
        }
    }

    test(
        "queue: finishing during an edit pauses before dispatch; cancellation restores the original"
    ) {
        withQueue { b ->
            val a = b.ws.answers
            b.provider.then(FakeProvider.text("first"), FakeProvider.text("second"))
            onUi {
                a.submit("ask")
                a.submit("wait")
                a.edit(a.queue.single())
                a.editing!!.draft.replace("don't send")
            }
            waitFor("pause for edit") { !a.busy }
            onUi {
                yes(a.outbox.paused)
                a.cancelEdit()
                same("wait", a.queue.single().text)
                a.outbox.resume()
            }
            waitFor("resume") { !a.busy }
            same("wait", b.ws.chat!!.messages[2].text)
        }
    }

    test(
        "queue: an error preserves separate messages, attachments and draft, clears one-time grants"
    ) {
        withQueue { b ->
            val w = b.ws
            val a = w.answers
            b.provider.fallback = FakeProvider.error(400, "cannot answer")
            onUi {
                a.submit("bad")
                w.selection.allowOnce(true)
                a.submit("one")
                a.submit("two")
                w.draft.replace("my draft")
                a.edit(a.queue.first())
            }
            waitFor("failed turn") { !a.busy }
            yes(b.last.error != null)
            onUi {
                a.cancelEdit()
                same("my draft", w.draft.text)
                same(listOf("one", "two"), a.queue.map { it.text })
                yes(a.outbox.paused && a.queue.none { it.fullOnce != null })
                w.deleteChat(w.chat!!)
                yes(a.queue.isEmpty())
            }
        }
    }

    test(
        "queue: steer skips unstarted tool calls, keeps the same turn, then runs the chosen message"
    ) {
        withQueue(::steerDuringAnswer)
    }

    test(
        "queue: unsent guidance is recoverable, commands, attachments and one-time access stay separate"
    ) {
        withQueue { b ->
            val w = b.ws
            val a = w.answers
            b.provider.fallback = FakeProvider.error(400, "stop")
            onUi {
                a.submit("bad")
                a.submit("/plan work")
                w.draft.attach(listOf(b.dir))
                a.submit("files")
                w.selection.allowOnce(true)
                a.submit("full")
                yes(a.queue.none { a.canSteer(it) })
                w.draft.replace("adjust")
                yes(a.steer())
                yes(w.draft.text.isEmpty())
            }
            waitFor("undelivered") { !a.busy }
            yes(b.last.error != null)
            onUi {
                yes(a.outbox.paused)
                same(listOf("adjust", "/plan work", "files", "full"), a.queue.map { it.text })
                same(b.dir, a.queue[2].files.single().path)
                yes(a.queue.last().fullOnce == null)
            }
        }
    }
}

private fun steerDuringAnswer(b: Bench) {
    val entered = CountDownLatch(1)
    val allow = CountDownLatch(1)
    val w = b.ws
    val a = w.answers
    val path = b.dir.resolve("unused.txt")
    b.provider.then(
        { ex, request ->
            entered.countDown()
            allow.await(15, TimeUnit.SECONDS)
            FakeProvider.calls(
                    "Write",
                    FakeProvider.args("file_path", "unused.txt", "content", "should not run"),
                )
                .send(ex, request)
        },
        FakeProvider.text("redirected"),
        FakeProvider.text("next"),
    )
    onUi {
        w.selection.choose(access = "edit")
        a.submit("start")
    }
    try {
        yes(entered.await(10, TimeUnit.SECONDS))
        onUi {
            a.submit("later")
            a.submit("avoid writing")
            a.submit("next")
            a.outbox.pause()
            val steer = a.queue[1]
            w.selection.choose(access = "read")
            yes(!a.canSteer(steer))
            w.selection.choose(access = "edit")
            yes(a.steer(steer))
            yes(!a.steer(steer))
            same(steer, a.pendingGuidance)
            a.outbox.sendNow(a.queue.last())
            a.outbox.pause()
            yes(a.busy)
        }
    } finally {
        allow.countDown()
    }
    waitFor("same turn") { !a.busy }
    val redirected = b.provider.last().getAsJsonArray("messages")
    same("avoid writing", redirected.last().asJsonObject.get("content").asString)
    same("tool", redirected[redirected.size() - 2].asJsonObject.get("role").asString)
    yes(!Files.exists(path))
    onUi {
        same(2, w.chat!!.messages.size)
        same("avoid writing", b.last.parts.single { it.type == "guidance" }.text)
        same("redirected", b.last.plain)
        same("next", a.queue.first().text)
        a.outbox.sendNow(a.queue.first())
    }
    waitFor("chosen next") { !a.busy }
    same(3, b.provider.requests.size)
    same("later", a.queue.single().text)
}

private fun withQueue(work: (Bench) -> Unit) {
    val b = Bench(FakeProvider(0))
    try {
        work(b)
    } finally {
        b.close()
        b.provider.close()
    }
}
