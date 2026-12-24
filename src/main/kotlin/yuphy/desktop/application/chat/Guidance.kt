// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.util.concurrent.atomic.AtomicReference
import yuphy.desktop.domain.chat.PendingMessage

/** A one-way handoff to the current answer. Only the window changes the visible pending message. */
internal class Guidance {
    private class Offer(val text: String, val accepted: () -> Unit)

    private val offered = AtomicReference<Offer?>()
    var pending: PendingMessage? = null
        private set

    fun offer(message: PendingMessage, accepted: () -> Unit) {
        pending = message
        offered.set(Offer(message.text, accepted))
    }

    fun take(deliver: (String) -> Boolean = { true }): String? {
        val next = offered.getAndSet(null) ?: return null
        if (!deliver(next.text)) return null
        next.accepted()
        return next.text
    }

    fun close(): PendingMessage? {
        offered.set(null)
        return pending
    }

    fun acknowledge() {
        pending = null
    }
}
