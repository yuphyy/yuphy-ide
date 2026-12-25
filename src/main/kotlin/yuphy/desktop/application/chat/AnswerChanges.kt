// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.editor.BlockReview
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
    private val filesChanged: (Tab.Compare?) -> Unit,
    private val busy: (Chat) -> Boolean,
) {
    private val reviewing = mutableSetOf<EditedFile>()

    internal fun changing(change: EditedFile) = change in reviewing

    private fun directory(chat: Chat) =
        AgentEngine.chatDir(scope.services, scope.project.key(), chat.id)

    private fun saved(chat: Chat, change: EditedFile) =
        FileJournal.find(directory(chat), change.run, change.n)
            ?: throw IOException(
                tr(
                    "The previous content of this file is no longer kept.",
                    "Прежнее содержимое этого файла уже не хранится.",
                )
            )

    private fun comparison(
        chat: Chat,
        change: EditedFile,
        accepted: Boolean,
        selected: Int,
    ): Tab.Compare {
        val original = saved(chat, change)
        val pending = if (accepted) original else original.pending()
        val before = pending.beforeText() ?: TabContent.BINARY
        val journal =
            pending.takeIf {
                !accepted &&
                    it.existed() &&
                    !change.deleted &&
                    before != TabContent.BINARY &&
                    it.file() == Path.of(change.abs)
            }
        return Tab.Compare(
            Path.of(change.abs),
            change.path,
            before,
            chat.id,
            change,
            null,
            journal,
            selected,
        )
    }

    fun compare(chat: Chat, change: EditedFile) {
        if (changing(change)) return
        val accepted = change.accepted
        val revision = generation
        scope.background {
            val tab = comparison(chat, change, accepted, 0)
            scope.ui {
                if (
                    revision == generation &&
                        !changing(change) &&
                        !change.undone &&
                        change.accepted == accepted
                )
                    editor.show(tab)
            }
        }
    }

    fun reviewChat(tab: Tab.Compare): Chat? {
        val change = tab.edited ?: return null
        if (change.accepted || change.undone) return null
        return chats.all.firstOrNull { it.id == tab.chat }
    }

    fun accept(chat: Chat, change: EditedFile) {
        if (changing(change) || change.undone) return
        change.accepted = true
        chats.save()
        showNext(chat, change)
    }

    private var generation = 0

    private fun begin(changes: List<EditedFile>) {
        generation++
        reviewing.addAll(changes)
        scope.changed()
    }

    private fun failed(changes: List<EditedFile>, message: String) {
        reviewing.removeAll(changes.toSet())
        filesChanged(null)
        scope.flash(message)
    }

    internal fun decideBlock(tab: Tab.Compare, content: TabContent, index: Int, accept: Boolean) {
        val chat = reviewChat(tab) ?: return
        val change = tab.edited ?: return
        if (
            editor.current !== tab ||
                editor.content(tab) !== content ||
                !content.blocksAvailable ||
                index !in content.blocks.indices ||
                changing(change) ||
                busy(chat) ||
                change !in chat.pendingChanges
        )
            return
        val changes = listOf(change)
        begin(changes)
        scope.background({ failed(changes, it) }) {
            val review = BlockReview(scope, directory(chat), saved(chat, change))
            val result = review.decide(tab, content, index, accept)
            val next =
                result.remaining?.let {
                    comparison(chat, change, false, minOf(index, it.blocks.lastIndex))
                }
            scope.ui {
                reviewing.remove(change)
                update(change, result, accept)
                if (!accept) filesChanged(tab)
                if (next == null) showNext(chat, change)
                else editor.replaceReview(tab, next, requireNotNull(result.remaining))
                scope.changed()
            }
        }
    }

    private fun update(change: EditedFile, result: BlockReview.Result, accept: Boolean) {
        result.sizes?.let {
            change.added = it.added()
            change.removed = it.removed()
        }
        if (!accept) change.revertedBlocks++
        if (result.remaining == null) {
            change.accepted = result.kept
            change.undone = !result.kept
        }
        chats.save(now = true)
    }

    fun revert(chat: Chat, changes: List<EditedFile>) {
        val pending = changes.filter { it.run.isNotEmpty() && !it.undone }
        if (pending.isEmpty() || pending.any(::changing) || busy(chat)) return
        begin(pending)
        scope.background({ failed(pending, it) }) {
            for (change in pending.reversed()) {
                val partial =
                    if (change.accepted) null
                    else BlockReview(scope, directory(chat), saved(chat, change)).revertRemaining()
                if (partial == null) engine.takeBack(scope.project, chat.id, change.run, change.n)
                scope.ui {
                    reviewing.remove(change)
                    if (partial != null) update(change, partial, false)
                    else {
                        change.undone = true
                        chats.save()
                    }
                    showNext(chat, change)
                }
            }
            scope.ui { filesChanged(null) }
        }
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
