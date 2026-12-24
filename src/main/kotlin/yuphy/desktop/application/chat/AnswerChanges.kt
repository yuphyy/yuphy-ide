// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.engine.AgentEngine
import yuphy.engine.change.FileJournal

/** Changes an agent has made: the user looks at them, accepts them or takes them back. */
class AnswerChanges(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val editor: EditorTabs,
    private val engine: AgentEngine,
    private val filesChanged: () -> Unit,
) {
    fun compare(chat: Chat, change: EditedFile) =
        scope.background {
            val saved =
                FileJournal.find(
                    AgentEngine.chatDir(scope.services, scope.project.key(), chat.id),
                    change.run,
                    change.n,
                )
                    ?: throw IOException(
                        tr(
                            "The previous content of this file is no longer kept.",
                            "Прежнее содержимое этого файла уже не хранится.",
                        )
                    )
            val before = saved.beforeText() ?: TabContent.BINARY
            scope.ui {
                editor.show(
                    Tab.Compare(Path.of(change.abs), change.path, before, chat.id, change, null)
                )
            }
        }

    fun reviewChat(tab: Tab.Compare): Chat? {
        val change = tab.edited ?: return null
        if (change.accepted || change.undone) return null
        return chats.all.firstOrNull { it.id == tab.chat }
    }

    fun accept(chat: Chat, change: EditedFile) {
        change.accepted = true
        chats.save()
        showNext(chat, change)
    }

    fun revert(chat: Chat, changes: List<EditedFile>) =
        scope.background {
            for (change in changes.reversed()) {
                if (change.run.isEmpty() || change.undone) continue
                engine.takeBack(scope.project, chat.id, change.run, change.n)
                scope.ui {
                    change.undone = true
                    chats.save()
                    showNext(chat, change)
                }
            }
            scope.ui(filesChanged)
        }

    /** Closes the comparison and shows the next change that waits for a decision. */
    private fun showNext(chat: Chat, change: EditedFile) {
        val tab = editor.tabs.firstOrNull { it is Tab.Compare && it.edited === change }
        if (tab != null) {
            val wasOpen = editor.current === tab
            editor.close(tab)
            if (wasOpen) chat.pendingChanges.firstOrNull()?.let { compare(chat, it) }
        }
        scope.changed()
    }
}
