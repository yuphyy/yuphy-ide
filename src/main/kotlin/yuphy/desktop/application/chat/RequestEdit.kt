package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.PendingMessage

/** A separate draft so that opening or cancelling an edit never replaces the composer. */
class RequestEdit internal constructor(scope: ProjectScope, private val source: Message) {
    val draft =
        MessageDraft(scope).apply {
            putBack(listOf(PendingMessage(source.text, source.attachments)))
        }

    val missing = source.files.filterNot { name -> source.attachments.any { it.shown == name } }
    val ready: Boolean
        get() = draft.text.isNotBlank() || draft.files.isNotEmpty()

    internal fun fork(chat: Chat): Chat? {
        val index = chat.messages.indexOf(source)
        if (index < 0) return null
        return Chat().also {
            it.id = Conversations.newId()
            it.connection = chat.connection
            it.model = chat.model
            it.effort = chat.effort
            it.alone = chat.alone
            it.seen = 0
            chat.messages.take(index).mapTo(it.messages, ::transcript)
        }
    }

    // A new chat must never resume a bb thread, undo an edit or approve a tool from the old one.
    private fun transcript(original: Message) =
        Message().apply {
            role = original.role
            text = original.text
            files.addAll(original.files)
            attachments = original.attachments
            by = original.by
            model = original.model
            if (original.byAgent) {
                val words = original.plain
                if (words.isNotBlank())
                    parts.add(
                        AnswerPart().apply {
                            type = "text"
                            text = words
                        }
                    )
                finish()
            }
        }
}
