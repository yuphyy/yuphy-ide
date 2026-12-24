// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.system

import java.awt.Frame
import java.awt.Taskbar

/** Makes the button of the window blink when the user looks at something else. */
fun askForAttention(window: Frame) {
    if (window.isActive) return
    runCatching {
        val bar = Taskbar.getTaskbar()
        if (bar.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW))
            bar.requestWindowUserAttention(window)
        else if (bar.isSupported(Taskbar.Feature.USER_ATTENTION))
            bar.requestUserAttention(true, false)
    }
}
