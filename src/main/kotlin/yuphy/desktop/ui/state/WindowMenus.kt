// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.staticCompositionLocalOf

internal enum class TeamView {
    STUDIO,
    GRAPH,
    TIME,
    TOKENS,
}

/** An open popup takes Escape before its owner gets the key. */
internal val LocalMenus = staticCompositionLocalOf<WindowMenus?> { null }

internal class WindowMenus {
    private val active = mutableListOf<() -> Unit>()

    fun register(close: () -> Unit) {
        active.add(close)
    }

    fun unregister(close: () -> Unit) {
        active.remove(close)
    }

    fun dismiss(): Boolean {
        val top = active.lastOrNull() ?: return false
        top()
        return true
    }
}
