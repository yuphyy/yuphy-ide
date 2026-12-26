// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.application.chat.AnswerBuilder
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.event
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.engine.AgentEngine

internal fun bbGuidanceTests() {
    test("bb: two restored chats keep independent task IDs, notes and command results") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-pair"), bb)
        val server = BbServer(id = "first", program = "fake-bb steer", ssh = false, mirror = false)
        services.settings.update { it.copy(bb = listOf(server)) }
        val engine = AgentEngine(services)
        val w = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        try {
            val state = ChatState()
            for ((i, name) in listOf("live", "second").withIndex()) {
                val suffix = if (i == 0) "" else "-second"
                val thread = "thr_$name"
                val env = "env_$name"
                val chat =
                    Chat().apply {
                        id = "chat-$name"
                        connection = server.id
                        title = "Same"
                    }
                val task =
                    BbTask().also {
                        it.server = server.id
                        it.thread = thread
                        it.open = true
                        it.environment = env
                        it.path = "/work/$name"
                        it.project = "proj"
                        it.access = "auto"
                    }
                chat.messages.add(
                    Message().apply {
                        role = Message.USER
                        text = name
                    }
                )
                chat.messages.add(
                    Message().apply {
                        role = Message.ASSISTANT
                        bbTask = task
                        parts.add(
                            AnswerPart().apply {
                                type = "guidance"
                                text = "note-$name"
                                bbAfter = 0
                            }
                        )
                    }
                )
                state.chats.add(chat)
                Files.writeString(
                    bb.root.resolve("details" + suffix),
                    """{"thread":{"id":"$thread","projectId":"proj","status":"idle"},"environment":{"id":"$env","path":"/work/$name"}}""",
                )
                val records =
                    listOf(
                        bbRecord(
                            1,
                            "item/completed",
                            """{"item":{"id":"command","type":"commandExecution","status":"completed","command":"test $name","exitCode":$i}}""",
                        ),
                        bbRecord(
                            2,
                            "item/agentMessage/delta",
                            """{"itemId":"m","delta":"answer-$name"}""",
                        ),
                        bbRecord(3, "turn/completed", """{"status":"completed"}"""),
                    )
                Files.write(
                    bb.root.resolve("replay" + suffix),
                    records.map { it.replace("thr_1", thread) },
                )
            }
            Files.createDirectories(w.scope.dataDir)
            Files.writeString(w.scope.dataDir.resolve("state.json"), ChatJson.write(state))
            onUi {
                w.load()
                yes(w.conversations.all.all { w.answers.busy(it) })
                w.openChat(w.conversations.all.last())
            }
            waitFor("both bb tasks", 45) { !w.answers.anyBusy }
            onUi {
                same("chat-second", w.chat!!.id)
                for ((i, chat) in w.conversations.all.withIndex()) {
                    w.openChat(chat)
                    val name = chat.messages.first().text
                    val reply = w.chat!!.messages.last()
                    same("thr_$name", reply.bbTask!!.thread)
                    same("env_$name", reply.bbTask!!.environment)
                    same("answer-$name", reply.plain)
                    same("note-$name", reply.parts.single { it.type == "guidance" }.text)
                    same(i, reply.parts.single { it.type == "step" }.exitCode)
                    yes(reply.done && !reply.bbTask!!.open && reply.error == null)
                }
            }
            yes(Files.readAllLines(bb.root.resolve("calls")).none { "spawn" in it || "tell" in it })
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("bb: steer the active thread once via standard input and keep one answer") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-steer"), bb)
        services.settings.update {
            it.copy(
                bb =
                    listOf(
                        BbServer(
                            id = "first",
                            program = "fake-bb steer",
                            ssh = false,
                            mirror = false,
                        )
                    )
            )
        }
        val engine = AgentEngine(services)
        val w = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        val words = "Добавь проверку\nвместо выкладки"
        try {
            onUi {
                w.load()
                w.answers.submit("plan")
                w.draft.replace(words)
                yes(w.answers.steer())
            }
            waitFor("clarification in bb") { !w.answers.busy }
            same(null, w.chat!!.messages.last().error)
            same(words, Files.readString(bb.root.resolve("sent")).trim())
            val calls = Files.readAllLines(bb.root.resolve("calls"))
            val sent = calls.single { it.startsWith("thread tell") }
            yes("--mode steer-if-supported --message-file -" in sent && "Добавь" !in sent)
            same(2, w.chat!!.messages.size)
            same(words, w.chat!!.messages.last().parts.single { it.type == "guidance" }.text)
            same(0L, w.chat!!.messages.last().parts.single { it.type == "guidance" }.bbAfter)
            yes(w.answers.queue.isEmpty())
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("bb: removing a server never sends Continue to a different connection") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-missing"), bb)
        val engine = AgentEngine(services)
        val w = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        try {
            onUi {
                w.load()
                val original = interruptedReply()
                val chat =
                    Chat().apply {
                        id = "missing"
                        connection = "first"
                    }
                w.conversations.add(
                    chat,
                    Message().apply {
                        role = Message.USER
                        text = "plan"
                    },
                    original,
                )
                w.conversations.open(chat)
                yes(w.answers.willContinue(original))
                w.answers.retry()
                yes(!w.answers.busy && chat.messages.size == 2 && chat.messages.last() === original)
                yes(original.error.orEmpty().contains("bb") && original.bbTask!!.open)
            }
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("bb: three clarifications survive retry, another failure and automatic recovery") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-resume"), bb)
        val server = BbServer(id = "first", program = "fake-bb steer", ssh = false, mirror = false)
        services.settings.update { it.copy(bb = listOf(server)) }
        val engine = AgentEngine(services)
        fun workspace() = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        var w = workspace()
        val chat =
            Chat().apply {
                id = "interrupted"
                connection = server.id
                messages.add(
                    Message().apply {
                        role = Message.USER
                        text = "plan"
                    }
                )
                messages.add(interruptedReply())
            }
        val state =
            ChatState().apply {
                chats.add(chat)
                current = chat.id
            }
        val file = w.scope.dataDir.resolve("state.json")
        Files.createDirectories(file.parent)
        Files.writeString(file, ChatJson.write(state))
        val offline = Files.createFile(bb.root.resolve("offline"))
        val expected = listOf("first", "second", "second")
        fun answer() = w.chat!!.messages.last()
        fun notes() = answer().parts.filter { it.type == "guidance" }.map { it.text }
        try {
            onUi {
                w.load()
                w.answers.retry()
                yes(w.answers.busy)
                same(expected, notes())
            }
            waitFor("second interruption") { !w.answers.busy }
            onUi {
                yes(answer().error != null && answer().bbTask!!.open)
                same(
                    listOf("earlier", "A", "B"),
                    answer().parts.filter { it.type == "text" }.map { it.text },
                )
                same(expected, notes())
                w.answers.retry()
                w.dispose()
            }
            Files.delete(offline)
            Files.writeString(bb.root.resolve("sent"), "already sent")
            val log =
                listOf("A", "B", "C").mapIndexed { i, delta ->
                    bbRecord(
                        i + 1,
                        "item/agentMessage/delta",
                        """{"itemId":"response","delta":"$delta"}""",
                    )
                } + bbRecord(4, "turn/completed", """{"status":"completed"}""")
            Files.write(bb.root.resolve("replay"), log.map { it.replace("thr_1", "thr_live") })
            w = workspace()
            onUi { w.load() }
            waitFor("replayed answer after reopen") { !w.answers.busy }
            onUi {
                same(null, answer().error)
                yes(answer().done && !answer().bbTask!!.open)
                same(2, w.chat!!.messages.size)
                same(expected, notes())
                same(
                    listOf("earlier", "A", "first", "B", "second", "second", "C"),
                    answer().parts.map { it.text },
                )
                yes(w.answers.queue.isEmpty())
            }
            yes(
                Files.readAllLines(bb.root.resolve("calls")).none {
                    it.startsWith("thread tell") || it.startsWith("thread spawn")
                }
            )
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("bb: recover old chats by position, including the prefix from a previous turn") {
        val answer = interruptedReply()
        answer.parts.forEach { it.bbAfter = null }
        val builder = AnswerBuilder(answer)
        builder.replayBb(1)
        for ((index, words) in listOf("A", "B", "C").withIndex()) {
            builder.beforeBbRecord(index + 1L)
            builder.take(event("turn"))
            builder.take(event("text") { addProperty("text", words) })
        }
        same(
            listOf("earlier", "A", "first", "B", "second", "second", "C"),
            answer.parts.map { it.text },
        )
    }

    test("rewinding a turn keeps the user's clarifications") {
        val answer = interruptedReply()
        val builder = AnswerBuilder(answer)
        builder.take(event("turn"))
        builder.take(event("text") { addProperty("text", "discard this answer") })
        answer.parts.add(
            AnswerPart().apply {
                type = "guidance"
                text = "keep this"
            }
        )
        builder.take(event("rewind"))
        same("keep this", answer.parts.last().text)
        same("B", answer.parts.last { it.type == "text" }.text)
    }
}

private fun interruptedReply() =
    Message().apply {
        role = Message.ASSISTANT
        done = true
        error = "offline"
        bbTask =
            BbTask().apply {
                server = "first"
                thread = "thr_live"
                open = true
                kept = 1
            }
        fun add(words: String, sequence: Long? = null) {
            parts.add(
                AnswerPart().apply {
                    type = if (sequence == null) "text" else "guidance"
                    text = words
                    bbAfter = sequence
                }
            )
        }
        add("earlier")
        add("A")
        add("first", 1)
        add("B")
        add("second", 2)
        add("second", 2)
    }
