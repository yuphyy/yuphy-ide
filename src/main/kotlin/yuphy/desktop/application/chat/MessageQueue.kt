// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.PendingMessage

/** The null key holds a new chat's queue until its first message gives it an id. */
class MessageQueue
internal constructor(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val draft: MessageDraft,
    private val selection: ModelSelection,
    private val busy: (Chat?) -> Boolean,
    private val send: (Chat?, PendingMessage) -> Unit,
) {
    private class Batch(var paused: Boolean) {
        val messages = mutableListOf<PendingMessage>()
        var discardGrant = false
        var editing: PendingMessage? = null
    }

    private val waiting = mutableMapOf<String?, Batch>()
    private val current
        get() = waiting[chats.current?.id]

    val messages: List<PendingMessage>
        get() = current?.messages.orEmpty()

    val paused
        get() = current?.paused == true

    internal fun add(message: PendingMessage) {
        val chat = chats.current
        waiting.getOrPut(chat?.id) { Batch(paused = !busy(chat)) }.messages.add(message)
        scope.changed()
    }

    internal fun began(chat: Chat) {
        waiting.remove(null)?.let { waiting[chat.id] = it }
    }

    internal fun forget(chat: Chat) {
        waiting.remove(chat.id)
    }

    fun move(message: PendingMessage, to: Int) {
        val batch = current ?: return
        val list = batch.messages
        if (to !in list.indices || !list.remove(message)) return
        list.add(to, message)
        scope.changed()
    }

    fun remove(message: PendingMessage): Boolean {
        val batch = current ?: return false
        if (batch.editing === message || !batch.messages.remove(message)) return false
        if (batch.messages.isEmpty()) waiting.remove(chats.current?.id)
        scope.changed()
        return true
    }

    internal fun takeBack(message: PendingMessage) {
        if (remove(message)) {
            selection.takeGrant()
            draft.putBack(listOf(message))
        }
    }

    internal fun beginEdit(message: PendingMessage): Boolean {
        val batch = current ?: return false
        if (message !in batch.messages) return false
        batch.editing = message
        return true
    }

    internal fun finishEdit(original: PendingMessage, replacement: PendingMessage? = null) {
        val batch = current ?: return
        if (batch.editing !== original) return
        val index = batch.messages.indexOf(original)
        if (replacement != null) batch.messages[index] = replacement
        else if (batch.discardGrant) batch.messages[index] = original.withoutGrant()
        batch.discardGrant = false
        batch.editing = null
    }

    fun pause() {
        current?.paused = true
        scope.changed()
    }

    fun resume() {
        val batch = current ?: return
        val chat = chats.current
        if (batch.editing != null || !selection.configured) return
        batch.paused = false
        if (!busy(chat)) dispatch(chat, batch)
        scope.changed()
    }

    fun sendNow(message: PendingMessage) {
        val batch = current ?: return
        val chat = chats.current
        if (batch.editing != null || !selection.configured) return
        if (message !in batch.messages) return
        move(message, 0)
        if (busy(chat)) batch.paused = false else dispatch(chat, batch)
        scope.changed()
    }

    private fun dispatch(chat: Chat?, batch: Batch) {
        val next = batch.messages.removeAt(0)
        if (batch.messages.isEmpty()) waiting.remove(chat?.id)
        send(chat, next)
    }

    internal fun ended(chat: Chat, well: Boolean, undelivered: PendingMessage?) {
        if (chat !in chats.all) return
        if (undelivered != null) {
            val batch = waiting.getOrPut(chat.id) { Batch(paused = true) }
            batch.paused = true
            batch.messages.add(0, undelivered)
            if (chat === chats.current)
                scope.flash(
                    tr(
                        "Delivery unconfirmed. Check the conversation before resuming the queue.",
                        "Нет подтверждения доставки. Проверьте переписку перед запуском очереди.",
                    )
                )
        }
        val batch = waiting[chat.id] ?: return
        if (well) {
            // Don't launch a stale version if the answer ends while the form is open.
            if (batch.editing != null) batch.paused = true
            if (!batch.paused) dispatch(chat, batch)
            return
        }
        if (
            !batch.paused &&
                batch.editing == null &&
                batch.messages.size == 1 &&
                chat === chats.current &&
                draft.text.isEmpty() &&
                draft.files.isEmpty()
        ) {
            takeBack(batch.messages.first())
            return
        }
        batch.paused = true
        for ((index, message) in batch.messages.withIndex()) {
            if (message === batch.editing) batch.discardGrant = true
            else batch.messages[index] = message.withoutGrant()
        }
    }
}
