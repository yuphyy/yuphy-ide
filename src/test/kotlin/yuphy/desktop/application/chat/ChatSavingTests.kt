// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.AgentEngine

internal fun chatSavingTests() {
    test("corrupt chat collections never reach a workspace or overwrite an earlier backup") {
        for (bad in
            listOf(
                "null",
                "{\"chats\":null}",
                "{\"chats\":[null]}",
                "{\"chats\":[{\"messages\":null}]}",
                "{\"chats\":[{\"messages\":[null]}]}",
                "{\"chats\":[",
            )) {
            val home = Files.createTempDirectory("broken chat")
            val host = DesktopServices(home)
            val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
            val file = Files.createDirectories(scope.dataDir).resolve("state.json")
            val first = Files.writeString(file.resolveSibling("state.broken.json"), "earlier")
            Files.writeString(file, bad)
            val history = Conversations(scope)
            try {
                onUi {
                    history.load()
                    yes(history.all.isEmpty())
                    yes(scope.flash != null)
                    history.saveAtOnce()
                }
                same("earlier", Files.readString(first))
                val intact =
                    Files.list(scope.dataDir).use { files ->
                        files.anyMatch {
                            it.fileName.toString().startsWith("state.broken") &&
                                Files.readString(it) == bad
                        }
                    }
                yes(intact, "missing backup for $bad")
            } finally {
                scope.dispose()
            }
        }
    }

    test("an outdated autosave can never overwrite the last chat snapshot") {
        val host = DesktopServices(Files.createTempDirectory("history order"))
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        val queued = LinkedBlockingQueue<() -> Unit>()
        val history = Conversations(scope) { queued.add(it) }
        val chat = Chat().apply { title = "One" }
        fun snapshot(name: String): () -> Unit {
            onUi {
                chat.title = name
                history.save(true)
            }
            return checkNotNull(queued.poll(10, TimeUnit.SECONDS))
        }
        fun stored() = Conversations(scope).apply { load() }.all.single().title
        try {
            onUi { history.load(ChatState().apply { chats.add(chat) }) }
            val older = snapshot("One")
            snapshot("Two").invoke()
            older()
            same("Two", stored())
            val pending = snapshot("Three")
            onUi {
                chat.title = "Последняя версия"
                history.saveAtOnce()
            }
            pending()
            same("Последняя версия", stored())
        } finally {
            scope.dispose()
        }
    }

    test("failed autosave warns, preserves saved history and lets the user retry closing") {
        val dir = Files.createTempDirectory("history blocked")
        val host = DesktopServices(dir)
        val app = App(host, AgentEngine(host))
        val workspace = onUi {
            app.workspaceOf(host.projects.open(Files.createDirectory(dir.resolve("Проект"))))
        }
        val history = workspace.conversations
        val chat = Chat().apply { title = "Saved" }
        val file = workspace.scope.dataDir.resolve("state.json")
        val blocked = file.resolveSibling("state.json.tmp")
        fun stored() = ChatJson.read(Files.readString(file)).chats.single().title
        try {
            onUi {
                history.load(ChatState().apply { chats.add(chat) })
                history.saveAtOnce()
                Files.createDirectory(blocked)
                history.rename(chat, "Unsaved")
                history.save(true)
            }
            waitFor("failed chat save notification", 5) { workspace.scope.flash != null }
            same("Saved", stored())
            onUi {
                app.closeProject(workspace)
                yes(workspace in app.projects && !workspace.scope.disposed)
                same("Unsaved", history.all.single().title)
                Files.delete(blocked)
                app.closeProject(workspace)
                yes(workspace !in app.projects)
            }
            same("Unsaved", stored())
        } finally {
            Files.deleteIfExists(blocked)
            onUi { app.stop() }
        }
    }
}
