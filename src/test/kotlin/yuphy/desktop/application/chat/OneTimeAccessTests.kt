// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.api.Access
import yuphy.engine.testing.FakeProvider

internal fun oneTimeAccessTests(b: Bench) {
    test("one queued message can run a command, the next one and a retry are read-only") {
        val w = b.workspace(Files.createTempDirectory("single-grant"))
        val requests = mutableListOf<Boolean>()
        fun answer(text: String) = FakeProvider.text(text)
        b.provider.then(
            { exchange, request ->
                requests.add("Bash" in request.get("tools").toString())
                answer("First").send(exchange, request)
            },
            { exchange, request ->
                requests.add("Bash" in request.get("tools").toString())
                FakeProvider.calls(
                        "Bash",
                        FakeProvider.args("command", "echo allowed-once", "description", "Test"),
                    )
                    .send(exchange, request)
            },
            answer("Done"),
            { exchange, request ->
                requests.add("Bash" in request.get("tools").toString())
                answer("Last").send(exchange, request)
            },
        )
        try {
            onUi {
                w.load()
                w.selection.choose(access = "read")
                w.answers.submit("First")
                w.selection.allowOnce(true)
                w.answers.submit("  ")
                yes(w.selection.fullOnce)
                w.answers.submit("One command")
                yes(!w.selection.fullOnce)
                w.answers.submit("Last")
                same(listOf(true, false), w.answers.queue.map { it.fullOnce != null })
                same("read", w.chat!!.access)
                same("read", w.selection.access)
                same(WorkPlace.COMPUTER, w.answers.activePlace)
            }
            waitFor("three messages") { !w.answers.busy }
            same(listOf(false, true, false), requests)
            yes(w.chat!!.messages[3].parts.any { it.tool == "Bash" && it.state == "ok" })
            same(null, w.answers.activePlace)
            b.provider.then(answer("once"), answer("retry"))
            onUi {
                w.selection.allowOnce(true)
                w.answers.submit("Repeat me")
                yes(w.answers.activeFullOnce)
                yes(!w.selection.fullOnce)
            }
            waitFor("one message") { !w.answers.busy }
            yes("Bash" in b.provider.last().get("tools").toString())
            onUi { w.answers.retry() }
            waitFor("retry") { !w.answers.busy }
            yes("Bash" !in b.provider.last().get("tools").toString())
            same("read", w.chat!!.access)
        } finally {
            onUi { w.dispose() }
        }
    }

    test("a withdrawn message and a different chat never inherit a grant") {
        val w = b.workspace(Files.createTempDirectory("withdraw-grant"))
        b.provider.then(FakeProvider.text("ok"))
        try {
            onUi {
                w.load()
                w.answers.submit("First")
                w.selection.allowOnce(true)
                w.answers.submit("Queued")
                w.answers.unqueue(w.answers.queue.single())
                same("Queued", w.draft.text)
                yes(!w.selection.fullOnce && w.answers.queue.isEmpty())
                w.selection.allowOnce(true)
                val chat = w.chat!!
                w.openChat(null)
                yes(!w.selection.fullOnce)
                w.openChat(chat)
                yes(!w.selection.fullOnce && w.selection.access.isEmpty())
            }
            waitFor("first message") { !w.answers.busy }
        } finally {
            onUi { w.dispose() }
        }
    }

    test("a change of team after queuing cancels the grant and an error never renews it") {
        val w = b.workspace(Files.createTempDirectory("change-target"))
        b.provider.then(FakeProvider.text("first"), FakeProvider.text("second"))
        try {
            onUi {
                w.load()
                w.selection.choose(access = "read")
                w.answers.submit("First")
                w.selection.allowOnce(true)
                w.answers.submit("Second")
                w.selection.workAlone(true)
            }
            waitFor("changed target") { !w.answers.busy }
            same(4, w.chat!!.messages.size)
            yes("Bash" !in b.provider.last().get("tools").toString())
            // An automatic retry without an optional field is still the same failed turn.
            val prior = b.provider.fallback
            b.provider.fallback = FakeProvider.error(400, "bad request")
            try {
                onUi {
                    w.selection.allowOnce(true)
                    w.answers.submit("Third")
                }
                waitFor("failed request") { !w.answers.busy }
                yes(w.chat!!.messages.last().error != null)
                yes(!w.selection.fullOnce && !w.answers.activeFullOnce)
            } finally {
                b.provider.fallback = prior
            }
            b.provider.then(FakeProvider.text("ok"))
            onUi { w.answers.retry() }
            waitFor("ordinary retry") { !w.answers.busy }
            same("ok", w.chat!!.messages.last().plain)
            yes("Bash" !in b.provider.last().get("tools").toString())
            same("read", w.chat!!.access)
        } finally {
            onUi { w.dispose() }
        }
    }

    test("bb restores chat, server and project permissions after one full turn") {
        val server = BbServer(id = "first", ssh = false, mirror = false)
        val chat =
            Chat().apply {
                access = "read"
                bbModes = mapOf(server.id to "auto")
            }
        val previous =
            BbTask().apply {
                access = "full"
                normalMode = "auto"
            }
        fun next(once: Boolean, mirror: Boolean = false, chosen: BbServer = server) =
            accessForBb(chat, chosen, mirror, previous, Access.ASK, once)
        previous.fullOnce = true
        yes(!previous.continued().fullOnce)
        same("full", next(true))
        same("auto", next(false))
        same("full", next(true, true))
        same("read", next(false, true))
        same("auto", chat.bbModes[server.id])
        chat.bbModes = emptyMap()
        same("auto", next(false))
        previous.normalMode = ""
        same("accept-edits", next(false))
        val configured = server.copy(mode = "auto")
        same("auto", configured.permissionMode(next(false, chosen = configured), false))
        same("read", chat.access)
    }

    test("the location distinguishes chat files, this PC, a copy and a project of bb") {
        val bb = BbServer(id = "one")
        same(WorkPlace.COMPUTER, WorkPlace.of(false, null))
        same(WorkPlace.CHAT_FILES, WorkPlace.of(true, null))
        same(WorkPlace.BB_COMPUTER, WorkPlace.of(false, bb, true))
        same(WorkPlace.BB_COPY, WorkPlace.of(false, bb, false))
        same(WorkPlace.BB_PROJECT, WorkPlace.of(false, bb.copy(mirror = false), true))
        same(WorkPlace.BB_CHAT, WorkPlace.of(true, bb, true))
        same(WorkPlace.BB_PROJECT, WorkPlace.of(true, bb.copy(mirror = false, project = "p")))
    }
}
