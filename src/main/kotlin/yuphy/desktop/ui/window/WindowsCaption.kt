// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.window

import androidx.compose.ui.graphics.Color
import com.sun.jna.Function
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import yuphy.desktop.ui.theme.Palette

/** The caption of a window on Windows. */
internal object WindowsCaption {
    private const val DARK_MODE = 20
    private const val CAPTION_COLOR = 35
    private const val TEXT_COLOR = 36

    /** Makes it the same color as the content. Older versions of Windows ignore it. */
    fun paint(window: Long, palette: Palette) {
        try {
            val set = Function.getFunction("dwmapi", "DwmSetWindowAttribute")
            fun attribute(number: Int, value: Int) =
                set.invokeInt(arrayOf(Pointer(window), number, IntByReference(value), 4))
            attribute(DARK_MODE, if (palette.dark) 1 else 0)
            attribute(CAPTION_COLOR, bgr(palette.bg))
            attribute(TEXT_COLOR, bgr(palette.ink))
        } catch (e: Throwable) {
            // the usual caption is fine too
        }
    }

    private fun bgr(color: Color) =
        ((color.blue * 255).toInt() shl 16) or
            ((color.green * 255).toInt() shl 8) or
            (color.red * 255).toInt()
}
