// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.StartOptions
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.infrastructure.system.StartRequests
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun chatLibraryTests() {
    test("Code: Cyrillic folders in the editor, terminal, agent tools and after reopening") {
        val b = Bench(FakeProvider(0))
        val root = Files.createDirectory(b.dir.resolve("Проект"))
        val w = b.workspace(root)
        try {
            val child = Files.createDirectories(root.resolve("Новая папка/Проект"))
            val file = Files.writeString(child.resolve("Данные.txt"), "before")
            val name = "Новая папка/Проект/Данные.txt"
            onUi {
                w.load()
                same("Проект", w.project.name())
                w.console.run("cd \"Новая папка/Проект\"")
                same(child, w.console.dir)
                w.console.run("echo ready")
            }
            waitFor("command") { !w.console.busy }
            yes(w.console.lines.any { it.trim() == "ready" })
            same(file, w.files.locate(name))
            same(name, w.files.relative(file))
            b.provider.then(
                FakeProvider.calls("Read", FakeProvider.args("file_path", name)),
                FakeProvider.calls(
                    "Edit",
                    FakeProvider.args(
                        "file_path",
                        name,
                        "old_string",
                        "before",
                        "new_string",
                        "после",
                    ),
                ),
                FakeProvider.text("done"),
            )
            onUi {
                w.selection.choose(access = "edit")
                w.answers.submit("Change the file")
            }
            waitFor("agent edit") { !w.answers.busy }
            same("после", Files.readString(file))
            same("done", w.chat!!.messages.last().plain)
        } finally {
            onUi { w.dispose() }
        }
        val reopened = b.workspace(root)
        try {
            onUi {
                reopened.load()
                same("done", reopened.chat!!.messages.last().plain)
            }
        } finally {
            onUi { reopened.dispose() }
            b.close()
            b.provider.close()
        }
    }

    test("Code: an undecodable project argument cannot terminate the IDE") {
        same(null, StartOptions(arrayOf("Проект\u0000")).folder)
    }
    test("Code: the second launch preserves the exact project path including spaces") {
        val home = Files.createTempDirectory("Папка с пробелами")
        val requests = StartRequests(home)
        // The request is text. Windows rejects a trailing space in a Path before send().
        val folder = home.resolve("Проект").toString() + " "
        requests.send(folder)
        same(folder, requests.take())
    }

    test("Code: two Cyrillic project roots keep separate chats, attachments and bb links") {
        val home = Files.createTempDirectory("Проекты ")
        val host = DesktopServices(home)
        fun project(name: String): ProjectScope {
            val path = Files.createDirectories(home.resolve(name).resolve("Проект"))
            same(path.toString(), StartOptions(arrayOf(path.toString())).folder)
            return ProjectScope(host, host.projects.open(path), ::runOnUi, {})
        }
        val first = project("один")
        val other = project("два")
        try {
            onUi {
                val history = Conversations(first)
                val title = "я".repeat(119) + "🌍"
                val folder = "ю".repeat(59) + "🌍"
                val chat = Chat().apply { id = "first-id" }
                val task =
                    BbTask().apply {
                        thread = "thr_one"
                        environment = "env_one"
                    }
                val attachment = Files.writeString(first.base.resolve("Файл.txt"), "данные")
                history.add(
                    chat,
                    Message().apply {
                        text = folder
                        files.add(attachment.toString())
                    },
                    Message().apply { bbTask = task },
                )
                yes(chat.title.toByteArray().decodeToString() == chat.title)
                history.rename(chat, title)
                history.rename(chat, "   ")
                history.move(chat, "Исходная")
                history.renameFolder("Исходная", folder)
                history.move(chat, "  ")
                val second = Chat().apply { id = "second-id" }
                history.add(second, Message(), Message())
                history.rename(second, title)
                history.pin(chat, true)
                history.archive(chat, true)
                history.saveAtOnce()
                val copy = Conversations(first).apply { load() }
                val original = copy.groups(true).values.single().single()
                same("first-id", original.id)
                same(copy.groups(false)[""]!!.single().title, original.title)
                same("ю".repeat(59), original.folder)
                same("я".repeat(119), original.title)
                copy.archive(original, false)
                yes(original.pinned)
                same(attachment.toString(), original.messages.first().files.single())
                same("данные", Files.readString(attachment))
                same("thr_one", original.messages.last().bbTask!!.thread)
                same("env_one", original.messages.last().bbTask!!.environment)
                yes(Conversations(other).apply { load() }.all.isEmpty())
            }
        } finally {
            first.dispose()
            other.dispose()
        }
    }

    test("two live chats cannot approve each other's command after switching") {
        val b = Bench(FakeProvider(0))
        val other = FakeProvider(0)
        val w = b.ws
        try {
            val connection = Connection("two", "Second", other.url(), "deepseek-chat", "")
            b.settings.update { it.withConnections(it.connections() + connection) }
            b.services.providerKeys.setKey(connection, "second-key")
            val fileA = Files.writeString(b.dir.resolve("один.txt"), "A")
            val fileB = Files.writeString(b.dir.resolve("два.txt"), "B")
            fun command(name: String) =
                FakeProvider.calls(
                    "Bash",
                    FakeProvider.args(
                        "command",
                        "echo " + name + "; echo done",
                        "description",
                        name,
                    ),
                )
            b.provider.then(command("first"))
            other.then(command("second"), FakeProvider.text("Second completed"))
            val a = onUi {
                w.selection.choose(access = "ask")
                w.answers.submit("first chat")
                w.selection.choose(access = "read")
                w.selection.allowOnce(true)
                w.answers.submit("queued in A")
                w.draft.replace("draft A")
                w.draft.attach(listOf(fileA))
                w.chat!!
            }
            waitFor("first permission") { w.answers.needsUser(a) }
            val first = onUi { a.messages.last().parts.first { it.state == "wait" } }
            val second = onUi {
                w.openChat(null)
                w.selection.use(w.selection.models().last())
                w.selection.choose(access = "ask")
                w.answers.submit("second chat")
                w.draft.replace("draft B")
                w.draft.attach(listOf(fileB))
                w.chat!!
            }
            waitFor("second permission") { w.answers.needsUser(second) }
            onUi {
                val own = second.messages.last().parts.first { it.state == "wait" }
                yes(
                    a.connection != second.connection && w.answers.busy(a) && w.answers.busy(second)
                )
                yes(w.answers.queue.isEmpty() && !w.answers.activeFullOnce)
                w.answers.approve(first, "yes")
                same("wait", first.state)
                same("wait", own.state)
                w.openChat(a)
                same("draft A", w.draft.text)
                same("read", w.selection.access)
                same("один.txt", w.draft.files.single().shown)
                same("queued in A", w.answers.queue.single().text)
                w.openChat(second)
                same("draft B", w.draft.text)
                same("ask", w.selection.access)
                same("два.txt", w.draft.files.single().shown)
                w.answers.stop(a)
                w.answers.approve(own, "yes")
            }
            waitFor("both chats") { !w.answers.anyBusy }
            onUi {
                yes(a.messages.last().stopped)
                same("Second completed", second.messages.last().plain)
                yes("first chat" !in other.last().toString())
                yes(second.messages.last().parts.any { it.tool == "Bash" && it.state == "ok" })
                w.openChat(a)
                same(null, w.answers.queue.single().fullOnce)
                yes(w.answers.outbox.paused)
            }
        } finally {
            b.close()
            other.close()
            b.provider.close()
        }
    }

    test("a late Continue cannot send a completed bb question again") {
        val b = Bench(FakeProvider(0))
        try {
            onUi {
                val w = b.ws
                val chat = Chat().apply { id = "finished-id" }
                val last =
                    Message().apply {
                        role = Message.ASSISTANT
                        done = true
                        bbTask = BbTask().apply { thread = "thr_finished" }
                    }
                w.conversations.add(
                    chat,
                    Message().apply {
                        role = Message.USER
                        text = "done"
                    },
                    last,
                )
                w.openChat(chat)
                w.answers.retry()
                yes(!w.answers.busy && chat.messages.last() === last)
            }
        } finally {
            b.close()
            b.provider.close()
        }
    }

    test("legacy chats, folders, pins and archive survive a restart without reordering history") {
        val host = DesktopServices(Files.createTempDirectory("library"))
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            Files.createDirectories(scope.dataDir)
            Files.writeString(
                scope.dataDir.resolve("state.json"),
                """{"current":"third-id","chats":[
                  {"id":"first-id","title":"One"},{"id":"second-id","title":"Two"},
                  {"id":"third-id","title":"Три","messages":[{"role":"user","text":"Вопрос"}]}]}""",
            )
            onUi {
                val history = Conversations(scope)
                history.load()
                val (first, second, third) = history.all
                same(third, history.current)
                same(history.all, history.groups(false)[""])
                yes(history.folders.isEmpty() && history.groups(true).isEmpty())
                history.pin(third, true)
                same(listOf(third, first, second), history.groups(false)[""])
                history.move(first, "  Дела   дома  ")
                history.move(third, "дела дома")
                same(listOf("Дела дома"), history.folders)
                same(listOf(third, first), history.groups(false)["Дела дома"])
                history.move(second, "School")
                history.archive(third, true)
                history.renameFolder("Дела дома", "Дом")
                history.renameFolder("Дом", "school")
                same(listOf(first), history.groups(false)["Дом"])
                same(listOf(third), history.groups(true)["Дом"])
                history.saveAtOnce()
                val loaded = Conversations(scope)
                loaded.load()
                same(listOf("One", "Two", "Три"), loaded.all.map { it.title })
                val old = loaded.current!!
                yes(old.archived && old.pinned)
                same("Вопрос", old.messages.single().text)
                loaded.archive(old, false)
                same(old, loaded.groups(false)["Дом"]!!.first())
                loaded.pin(old, false)
                same(old, loaded.groups(false)["Дом"]!!.last())
                loaded.move(loaded.all[1], "")
                same(listOf("Дом"), loaded.folders)
                loaded.archive(old, true)
                loaded.add(old, Message(), Message())
                yes(!old.archived && loaded.all.first() === old)
            }
        } finally {
            scope.dispose()
        }
    }

    test("archive leaves a running answer alone and keeps the draft when restored") {
        val b = Bench(FakeProvider(0))
        try {
            val w = b.ws
            b.provider.then(FakeProvider.text("Finished"))
            val chat = onUi {
                w.answers.submit("Hello")
                val chat = w.chat!!
                w.archiveChat(chat)
                yes(!chat.archived && w.chat === chat)
                chat
            }
            waitFor("reply") { !w.answers.busy(chat) }
            onUi {
                w.draft.replace("Next")
                w.archiveChat(chat)
                yes(chat.archived && w.chat == null && w.draft.text.isEmpty())
                w.conversations.archive(chat, false)
                w.openChat(chat)
                same("Next", w.draft.text)
                same("Finished", chat.messages.last().plain)
            }
        } finally {
            b.close()
            b.provider.close()
        }
    }
}
