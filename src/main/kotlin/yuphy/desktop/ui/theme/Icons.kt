// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A line icon: outlines in a square of [box] units. */
class Icon(private val box: Float, private val stroke: Float, vararg data: String) {
    private val paths: List<Path> by lazy { data.map { PathParser().parsePathString(it).toPath() } }

    @Composable
    fun Draw(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
        Canvas(modifier.size(size)) { paint(this, color) }
    }

    internal fun paint(scope: DrawScope, color: Color, weight: Float = stroke) =
        with(scope) {
            val k = size.minDimension / box
            scale(k, k, Offset.Zero) {
                val style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round)
                for (p in paths) drawPath(p, color, style = style)
            }
        }
}

object Icons {
    private fun circle(x: Float, y: Float, r: Float) =
        "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    /** The first letter of the name, and a branch with a commit at its end. */
    val logo =
        Icon(
            20f,
            1.8f,
            "M3.700 3.500v4a5 5 0 0 0 5 5h1a5 5 0 0 0 5-5V7",
            "M14.700 7v5.500a4.500 4.500 0 0 1-4.500 4.500H6.200",
            circle(14.7f, 4.5f, 2f),
        )
    val chats = Icon(18f, 1.5f, "M3 4h12v8H8l-3.500 3v-3H3z")
    val computer = Icon(18f, 1.5f, "M2 3h14v9H2z", "M9 12v3M6 15h6")
    val copy = Icon(18f, 1.5f, "M6 6h10v10H6z", "M12 3V2H2v10h1")
    val server = Icon(18f, 1.5f, "M2 3h14v5H2zM2 10h14v5H2z", "M5 5.5h.1M5 12.5h.1")
    val archive = Icon(16f, 1.4f, "M1.5 2.5h13v3h-13zM3 5.5v8h10v-8M6.5 8.5h3")
    val pin = Icon(16f, 1.4f, "M6 2h7M7 2v5l-3 3h10l-2-3V2M9 10v4")
    val lock = Icon(16f, 1.5f, "M3 7h10v7H3zM5 7V3h1V2h4v1h1v4M8 10v1")
    val folder = Icon(18f, 1.5f, "M2.500 4.500h4.500l1.500 2h7v8h-13z")
    val commit = Icon(18f, 1.5f, "M9 2v3.500", "M9 12.500V16", circle(9f, 9f, 3.5f))
    val terminal =
        Icon(18f, 1.5f, "M2.500 3.500h13v11h-13z", "M5.500 7l2.500 2-2.500 2", "M10 11.500h3")
    val robot =
        Icon(
            18f,
            1.5f,
            "M4.500 6.500h9a1.500 1.500 0 0 1 1.500 1.500v5.500a1.500 1.500 0 0 1-1.500 1.500h-9a1.500 1.500 0 0 1-1.500-1.500v-5.500a1.500 1.500 0 0 1 1.500-1.500z",
            "M9 6.500V4",
            circle(9f, 2.8f, 1.2f),
            "M6.700 9.800v1.200",
            "M11.300 9.800v1.200",
            "M1 9.500v2.500",
            "M17 9.500v2.500",
        )
    val pulls =
        Icon(
            18f,
            1.5f,
            circle(4f, 4f, 1.75f),
            circle(4f, 14f, 1.75f),
            circle(14f, 14f, 1.75f),
            "M4 6v6M14 12V7q0-3-3-3H8m2-2L8 4l2 2",
        )
    val flow =
        Icon(
            18f,
            1.5f,
            "M4 2.500v13",
            circle(4f, 9f, 1.7f),
            "M14 6.700v.8c0 2.500-3 3.500-5.500 4s-4.500 1.300-4.500 4",
            circle(14f, 5f, 1.7f),
        )
    val branch =
        Icon(
            16f,
            1.5f,
            circle(4f, 3f, 1.8f),
            circle(4f, 13f, 1.8f),
            circle(12f, 5f, 1.8f),
            "M4 5v6M12 7c0 3-8 1.500-8 4",
        )
    val overlap = Icon(18f, 1.5f, circle(6.5f, 9f, 5f), circle(11.5f, 9f, 5f))
    val tag = Icon(16f, 1.5f, "M2 2h6l6 6-6 6-6-6z", circle(5f, 5f, 0.8f))
    val expand = Icon(16f, 1.5f, "M2 6V2h4M10 2h4v4M14 10v4h-4M6 14H2v-4")
    val shrink = Icon(16f, 1.5f, "M2 6h4V2M10 2v4h4M14 10h-4v4M6 14v-4H2")
    val theme = Icon(16f, 1.5f, circle(8f, 8f, 5.5f), "M8 2.500v11", "M10.500 4v8")
    private const val panel =
        "M4 2.5h10a1.5 1.5 0 0 1 1.5 1.5v10a1.5 1.5 0 0 1-1.5 1.5H4A1.5 1.5 0 0 1 2.5 14V4A1.5 1.5 0 0 1 4 2.5z"
    val panelLeft = Icon(18f, 1.5f, panel, "M7 3v12")
    val panelBottom = Icon(18f, 1.5f, panel, "M3 11h12")
    val panelRight = Icon(18f, 1.5f, panel, "M11 3v12")
    val settings =
        Icon(
            24f,
            1.8f,
            "M10.3 2h3.4l.6 2.6 1.3.6 2.3-1.4 2.3 2.3-1.4 2.3.6 1.3 2.6.6v3.4" +
                "l-2.6.6-.6 1.3 1.4 2.3-2.3 2.3-2.3-1.4-1.3.6-.6 2.6h-3.4" +
                "l-.6-2.6-1.3-.6-2.3 1.4-2.3-2.3 1.4-2.3-.6-1.3-2.6-.6v-3.4" +
                "l2.6-.6.6-1.3-1.4-2.3 2.3-2.3 2.3 1.4 1.3-.6Z",
            circle(12f, 12f, 3.5f),
        )
    val close = Icon(16f, 1.5f, "M4 4l8 8M12 4l-8 8")
    val edit =
        Icon(
            16f,
            1.4f,
            "M2 14l.8-3.5L11.3 2a1 1 0 0 1 1.4 0L14 3.3a1 1 0 0 1 0 1.4l-8.5 8.5z",
            "M9.5 3.8l2.7 2.7",
        )
    val right = Icon(16f, 1.6f, "M6 3.500L10.500 8L6 12.500")
    val left = Icon(16f, 1.6f, "M10 3.500L5.500 8L10 12.500")
    val up = Icon(16f, 1.6f, "M3.500 10L8 5.500L12.500 10")
    val down = Icon(16f, 1.6f, "M3.500 6L8 10.500L12.500 6")
    val attach =
        Icon(
            16f,
            1.4f,
            "M11.500 5.500l-5 5a1.500 1.500 0 0 1-2.200-2.200l5.700-5.700a2.800 2.800 0 0 1 4 4l-5.900 5.900a4 4 0 0 1-5.700-5.700l4.600-4.600",
        )
    val more = Icon(16f, 1.8f, "M3.500 8h.01M8 8h.01M12.500 8h.01")
    val search = Icon(16f, 1.5f, circle(7f, 7f, 4.2f), "M10.200 10.200L13.500 13.500")
    val zoomIn = Icon(16f, 1.6f, "M3 8h10M8 3v10")
    val zoomOut = Icon(16f, 1.6f, "M3 8h10")
    val refresh = Icon(16f, 1.5f, "M13 8a5 5 0 1 1-1.600-3.700", "M13.200 2v3h-3")
    val check = Icon(16f, 2f, "M3.500 8.500l3 3 6-7")
}
