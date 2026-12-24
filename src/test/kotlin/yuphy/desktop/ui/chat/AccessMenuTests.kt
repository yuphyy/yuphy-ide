// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.api.Access

internal fun accessMenuTests(b: Bench) {
    test("the menu reflects each choice, chat defaults and a return to settings") {
        onUi {
            val w = b.ws
            fun menu(default: Access = Access.ASK) = accessOptions(w, default)
            same("Asks first", menu().label)
            for (level in Access.entries) {
                menu().choices().single { it.title == accessName(level) }.pick()
                same(level.id(), w.selection.access)
                same(accessShort(level), menu(Access.READ).label)
                same(accessName(level), menu().choices().single { it.chosen }.title)
                same(level == Access.FULL, menu().full)
            }
            menu().choices().single { it.title == "Use settings" }.pick()
            same("Read only", menu(Access.READ).label)
            same("Asks first", menu().label)
            w.openChat(null)
        }
    }

    test("bb modes belong to this chat and server, separately from the open project") {
        val project = BbServer(id = "project", ssh = false, mode = "full")
        val remote = BbServer(id = "remote", ssh = false, mirror = false, mode = "accept-edits")
        val other = remote.copy(id = "other", mode = "auto")
        val before = b.settings.value
        b.settings.update { it.copy(bb = listOf(project, remote, other)) }
        try {
            onUi {
                val w = b.ws
                fun use(server: BbServer) =
                    w.selection.use(w.selection.models().single { it.connection == server.id })
                fun menu() = accessOptions(w, Access.ASK)
                use(project)
                same("Asks first", menu().label)
                menu().choices().single { it.title == "Full access for one message" }.pick()
                same(onceLabel(), menu().label)
                yes(menu().full && w.selection.access.isEmpty())
                menu().choices().single { it.chosen }.pick()
                same("Asks first", menu().label)
                menu().choices().single { it.title == "Read only" }.pick()
                same("accept-edits", project.permissionMode(w.selection.access, withProject = true))
                use(remote)
                same("Asks first", menu().label)
                menu().choices().single { it.title == "Full access for one message" }.pick()
                yes(w.selection.fullOnce)
                use(other)
                yes(!w.selection.fullOnce)
                use(remote)
                menu().choices().single { it.title == "Full access" }.pick()
                yes(menu().full)
                val chat = Chat().also(w.selection::writeTo)
                val state = ChatState().apply { chats.add(chat) }
                val saved = ChatJson.read(ChatJson.write(state)).chats.single()
                same("full", remote.chatMode(saved.bbModes))
                same("read", saved.access)
                same("accept-edits", remote.permissionMode("accept-edits", withProject = false))
                use(other)
                same("Auto", menu().label)
                use(project)
                same("Read only", menu().label)
                use(remote)
                yes(menu().full)
                menu().choices().single { it.title == "Use settings" }.pick()
                same("Asks first", menu().label)
                menu().choices().single { it.title == "Auto" }.pick()
                same("auto", remote.permissionMode(w.selection.bbMode, withProject = false))
                w.openChat(null)
                use(remote)
                same("Asks first", menu().label)
                same(
                    emptyMap<String, String>(),
                    ChatJson.read("""{"chats":[{}]}""").chats.single().bbModes,
                )
            }
        } finally {
            b.settings.update { before }
            onUi { b.ws.openChat(null) }
        }
    }
}
