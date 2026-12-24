// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application

/** What waits for an answer of somebody and can be broken off. */
interface Abortable {
    fun abort()
}
