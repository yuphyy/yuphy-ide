// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class Panels {
    var lastLeft by mutableStateOf(Side.CHATS)
        private set

    var lastBottom by mutableStateOf(Bottom.TERMINAL)
        private set

    private var leftOpen by mutableStateOf(true)
    private var bottomOpen by mutableStateOf(true)

    var left: Side?
        get() = if (leftOpen) lastLeft else null
        set(value) {
            if (value != null) lastLeft = value
            leftOpen = value != null
        }

    var bottom: Bottom?
        get() = if (bottomOpen) lastBottom else null
        set(value) {
            if (value != null) lastBottom = value
            bottomOpen = value != null
        }

    fun toggleLeft() {
        leftOpen = !leftOpen
    }
}

internal enum class SearchMode {
    QUICK,
    CONTENT,
}

/** What stands on the left side of the window. */
enum class Side {
    CHATS,
    FILES,
    COMMIT,
}

/** What stands at the bottom of the window. */
enum class Bottom {
    TERMINAL,
    AGENTS,
}

/** A page of the settings. */
enum class Page {
    GENERAL,
    MODEL,
    BB,
    TEAM,
    AGENT,
    SKILLS,
    MCP,
    COMMITS,
    ABOUT,
}
