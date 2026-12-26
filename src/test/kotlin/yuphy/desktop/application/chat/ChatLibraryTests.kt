// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun chatLibraryTests() {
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
