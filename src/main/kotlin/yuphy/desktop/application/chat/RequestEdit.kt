// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.PendingMessage

/** A separate draft so that opening or cancelling an edit never replaces the composer. */
class RequestEdit
internal constructor(
    scope: ProjectScope,
    internal val source: Message,
    val queued: PendingMessage? = null,
) {
    val draft =
        MessageDraft(scope).apply {
            putBack(listOf(PendingMessage(source.text, source.attachments)))
        }

    val missing = source.files.filterNot { name -> source.attachments.any { it.shown == name } }
    val ready: Boolean
        get() = draft.text.isNotBlank() || draft.files.isNotEmpty()
}
