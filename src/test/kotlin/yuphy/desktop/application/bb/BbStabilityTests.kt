// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.nio.file.Files
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.engine.AgentEngine
import yuphy.engine.common.Cancel
import yuphy.engine.material.SourceRef

internal fun bbStabilityTests() {
    test("bb: send only this turn's verified attachments to this server") {
        val base = Files.createTempDirectory("bb-selected").toRealPath()
        val folder = Files.createDirectory(base.resolve("chat01"))
        val services = DesktopServices(base, FakeBb())
        val server = BbServer(id = "chosen", ssh = false, program = "fake-bb")
        val task = BbTask()
        val file = Files.writeString(folder.resolve("выбран 1.txt"), "selected")
        Files.writeString(folder.resolve("unrelated.txt"), "other")
        val owner = SourceRef.Owner("project", "chat01", "work", "chosen")
        val cancel = Cancel()
        val ref = SourceRef.local(folder, file, SourceRef.Origin.CHAT, owner, null, 256).pin(cancel)
        val list = listOf(SourceRef.Link(ref, 1, Int.MAX_VALUE))
        services.bb.connect(server).use { client ->
            val hand = ChatFiles(client, task, folder)
            same(emptyList<String>(), hand.toSend(emptyList(), "chosen", cancel))
            yes(runCatching { hand.toSend(list, "other", cancel) }.exceptionOrNull() is BbException)
            yes(
                runCatching { hand.toSend(listOf(SourceRef.Link(ref, 2, 2)), "chosen", cancel) }
                    .exceptionOrNull() is BbException
            )
            val privateFile =
                Files.writeString(
                    folder.resolve("private.txt"),
                    "a".repeat(32762) + "\nsk-SYNTHETIC1234567890123456789012345",
                )
            val blocked =
                SourceRef.local(folder, privateFile, SourceRef.Origin.CHAT, owner, null, 65536)
                    .pin(cancel)
            val attempt = runCatching {
                hand.toSend(list + SourceRef.Link(blocked, 1, Int.MAX_VALUE), "chosen", cancel)
            }
            yes(attempt.exceptionOrNull() is java.io.IOException && task.handed.isEmpty())
            same(listOf("--file", file.toString()), hand.toSend(list, "chosen", cancel))
            same(emptyList<String>(), hand.toSend(list, "chosen", cancel))
            Files.writeString(file, "replaced")
            yes(
                runCatching { hand.toSend(list, "chosen", cancel) }.exceptionOrNull() is BbException
            )
        }
    }

    test("bb: compare installed versions, tolerate old servers and omit private fields") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-diag"), bb)
        val server =
            BbServer(
                id = "private",
                name = "private",
                ssh = false,
                address = "https://private.invalid",
                program = "fake-bb diagnostics",
            )
        fun checkVersion(expected: String) {
            val diagnostics = BbDiagnostics(server)
            val got = services.bb.connect(server).use(diagnostics::check)
            same("private", got.projects.single().name)
            val report = diagnostics.report("1.4.6")
            val text =
                when (expected) {
                    "match" -> tr("Versions match.", "Версии совпадают.")
                    "different" -> tr("Versions differ.", "Версии различаются.")
                    else -> tr("Could not compare versions.", "Сравнить версии не удалось.")
                }
            same(expected == "different", diagnostics.mismatch)
            yes(text in report && tr("Connection OK", "Подключение работает") in report, report)
            yes("private" !in report && "private" !in diagnostics.summary())
        }
        checkVersion("unknown")
        val version = bb.root.resolve("version")
        Files.writeString(version, "0.51.0")
        checkVersion("different")
        Files.writeString(version, "0.52.0")
        checkVersion("match")
        Files.createFile(bb.root.resolve("dirty"))
        Files.writeString(version, "0.52.0\nprivate")
        checkVersion("unknown")
        Files.createFile(bb.root.resolve("denied"))
        val failed = BbDiagnostics(server)
        val error = runCatching { services.bb.connect(server).use(failed::check) }.exceptionOrNull()
        yes(error is BbException)
        val report = failed.report("private")
        yes(
            tr("Project list failed", "Не удалось получить проекты") in report &&
                "private" !in report
        )
        yes(Files.readAllLines(bb.root.resolve("calls")).none { "apply" in it || "thread" in it })
    }

    test("bb: the chat explains protocol errors without exposing their payload") {
        val problem = """[{"code":"invalid_type","path":["private"]}]"""
        val log = BbEventTranslator {}
        log.take(
            JsonParser.parseString(
                    """{"seq":1,"type":"turn/completed","data":{"status":"failed","error":{"message":${JsonPrimitive(problem)}}}}"""
                )
                .asJsonObject
        )
        val explanation = log.problem.orEmpty()
        yes("bb" in explanation && "private" !in explanation && "invalid_type" !in explanation)
        same(explanation, bbProblem("Cannot read properties of undefined (reading 'map')"))
        same("Access denied", bbProblem("Access denied"))
    }

    test("bb: a dropped status read is retried without replaying the log or the prompt") {
        val bb = FakeBb()
        Files.createFile(bb.root.resolve("done"))
        Files.createFile(bb.root.resolve("drop-thread-show"))
        val services = DesktopServices(Files.createTempDirectory("bb-retry"), bb)
        val task = liveTask()
        val events = mutableListOf<String>()
        BbTaskRun(services, testServer(), task)
            .run(
                null,
                LocalProjectState.unknown(true),
                "Slides",
                GitAuthor.PROGRAM,
                { error("sent twice") },
                { events.add(it["type"].asString) },
            )
        val calls = Files.readAllLines(bb.root.resolve("calls"))
        same(2, calls.count { it.startsWith("thread show thr_live") })
        same(1, calls.count { it.startsWith("thread log thr_live --after-seq 0 ") })
        yes(calls.none { it.startsWith("thread spawn") || it.startsWith("thread tell") })
        same(1, events.count { it == "done" })
        yes(!task.open && task.last == 1L)
    }

    test("bb: stop during reconnection prevents any further reads") {
        val bb = FakeBb()
        Files.createFile(bb.root.resolve("drop-thread-log"))
        val services = DesktopServices(Files.createTempDirectory("bb-stop"), bb)
        val task = liveTask()
        val cancel = Cancel()
        val log = BbEventTranslator { cancel.cancel() }
        services.bb.connect(testServer()).use { client ->
            val failure =
                runCatching { BbTaskWatcher(client, task, log, cancel).watch() }.exceptionOrNull()
            yes(failure is Cancel.Cancelled && task.open)
        }
        same(1, Files.readAllLines(bb.root.resolve("calls")).size)
    }

    test("bb: access denied after an outage stops retries") {
        val bb = FakeBb()
        for (file in listOf("drop-thread-log", "denied")) Files.createFile(bb.root.resolve(file))
        val services = DesktopServices(Files.createTempDirectory("bb-denied"), bb)
        val task = liveTask()
        services.bb.connect(testServer()).use { client ->
            val watcher = BbTaskWatcher(client, task, BbEventTranslator {}, Cancel())
            val error = runCatching { watcher.watch() }.exceptionOrNull()
            yes(error is BbException && error.code == "forbidden" && task.open)
        }
        same(3, Files.readAllLines(bb.root.resolve("calls")).size)
    }

    test("bb: a repeated last page does not hang the chat") {
        val bb = FakeBb()
        Files.createFile(bb.root.resolve("stale"))
        Files.createFile(bb.root.resolve("done"))
        val services = DesktopServices(Files.createTempDirectory("bb-log"), bb)
        val task = liveTask()
        services.bb.connect(testServer()).use { client ->
            val watcher = BbTaskWatcher(client, task, BbEventTranslator {}, Cancel())
            val failed = runCatching { watcher.watch() }.exceptionOrNull()
            yes(failed is BbException && task.open)
            same(
                2,
                Files.readAllLines(bb.root.resolve("calls")).count { it.startsWith("thread log") },
            )
        }
    }

    test("bb: Continue after restart retrieves the document even without visible steps") {
        val bb = FakeBb()
        Files.createFile(bb.root.resolve("done"))
        Files.createFile(bb.root.resolve("incomplete"))
        val work = Files.createDirectory(bb.root.resolve("work"))
        Files.writeString(work.resolve("slides.txt"), "Slides")
        val services = DesktopServices(Files.createTempDirectory("bb-restart"), bb)
        val server = testServer()
        services.settings.update { it.copy(bb = listOf(server)) }
        val engine = AgentEngine(services)
        val w = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        val chat =
            Chat().apply {
                id = "slides"
                connection = server.id
                messages.add(
                    Message().apply {
                        role = Message.USER
                        text = "Slides"
                    }
                )
                messages.add(
                    Message().apply {
                        role = Message.ASSISTANT
                        done = true
                        error = "offline"
                        bbTask = liveTask().apply { this.server = server.id }
                    }
                )
            }
        val state =
            ChatState().apply {
                chats.add(chat)
                current = chat.id
            }
        val file = w.scope.dataDir.resolve("state.json")
        Files.createDirectories(file.parent)
        Files.writeString(file, ChatJson.write(state))
        try {
            onUi {
                w.load()
                val reply = w.chat!!.messages.last()
                yes(!reply.worked && w.answers.willContinue(reply))
                yes(!w.answers.willContinue(Message()))
                w.answers.retry()
            }
            waitFor("document after restart") { !w.answers.busy }
            val reply = w.chat!!.messages.last()
            same(2, w.chat!!.messages.size)
            same(null, reply.error)
            yes(!reply.bbTask!!.open && reply.made.size == 1)
            yes(
                Files.readAllLines(bb.root.resolve("calls")).none {
                    it.startsWith("thread spawn") || it.startsWith("thread tell")
                }
            )
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }

    test("bb: resume file transfer after a terminal error without sending the prompt twice") {
        val bb = FakeBb()
        Files.createFile(bb.root.resolve("done"))
        Files.createFile(bb.root.resolve("incomplete"))
        val services = DesktopServices(Files.createTempDirectory("bb-files"), bb)
        val task = liveTask()
        val folder = Files.createTempDirectory("chat")
        val events = mutableListOf<String>()
        fun resume() {
            val run = BbTaskRun(services, testServer(), task, folder = folder)
            run.run(
                null,
                LocalProjectState.unknown(true),
                "Slides",
                GitAuthor("Me", "me@here"),
                { error("sent twice") },
                { events.add(it["type"].asString) },
            )
        }
        val failure = runCatching { resume() }.exceptionOrNull()
        yes(failure is BbException && task.open && task.handed.isEmpty() && "done" !in events)
        val work = Files.createDirectory(bb.root.resolve("work"))
        val bytes = byteArrayOf(80, 75, 3, 4, 0, -1)
        Files.write(work.resolve("slides.pptx"), bytes)
        resume()
        yes(!task.open && "files" in events && events.last() == "done")
        yes(bytes.contentEquals(Files.readAllBytes(folder.resolve("slides.pptx"))))
        yes(
            Files.readAllLines(bb.root.resolve("calls")).none {
                it.startsWith("thread spawn") || it.startsWith("thread tell")
            }
        )
    }
}

private fun testServer() =
    BbServer(id = "first", program = "fake-bb compat", ssh = false, mirror = false)

private fun liveTask() =
    BbTask().apply {
        thread = "thr_live"
        project = BbServer.PERSONAL
        open = true
    }
