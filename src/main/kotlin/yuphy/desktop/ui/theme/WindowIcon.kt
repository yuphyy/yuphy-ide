// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.awt.image.BufferedImage

/** AWT selects its own size for the caption, task switcher and dock. */
internal fun windowIcons(palette: Palette): List<BufferedImage> =
    listOf(16, 20, 24, 32, 40, 48, 64, 128, 256, 512).map { pixels ->
        val bitmap = ImageBitmap(pixels, pixels)
        val edge = pixels.toFloat()
        val small = pixels <= 24
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(edge, edge)) {
            // Keep even the antialiased corners clear at 16 and 20 pixels.
            val radius = maxOf(4.5f, edge * 0.22f)
            val border = maxOf(1f, edge * 0.017f)
            drawRoundRect(palette.panel, cornerRadius = CornerRadius(radius))
            drawRoundRect(palette.accent.copy(alpha = 0.27f), cornerRadius = CornerRadius(radius))
            inset(border) {
                drawRoundRect(palette.panel, cornerRadius = CornerRadius(radius - border))
            }
            val padding =
                when {
                    pixels == 16 -> 0f
                    small -> edge * 0.06f
                    else -> edge * 0.10f
                }
            inset(padding) { Icons.logo.paint(this, palette.accent, if (small) 2.45f else 2.05f) }
        }
        bitmap.toAwtImage()
    }
