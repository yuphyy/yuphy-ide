// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.mutableIntStateOf
import javax.swing.Timer

/**
 * Chats and files are plain objects that change in place. Everything on the screen that shows them
 * reads this counter and is drawn again when it grows: at most 30 times a second, however fast the
 * model writes.
 */
class Redraw {
    private val ticks = mutableIntStateOf(0)
    private val timer = Timer(33) { now() }.apply { isRepeats = false }

    /** The place that calls it is drawn again after the next change. */
    fun live(): Int = ticks.intValue

    fun soon() {
        if (!timer.isRunning) timer.restart()
    }

    fun now() {
        ticks.intValue++
    }
}
