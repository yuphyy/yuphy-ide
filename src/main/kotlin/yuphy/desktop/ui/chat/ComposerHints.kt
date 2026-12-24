// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import yuphy.desktop.ui.kit.Beside
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Sheet
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c

/** A line of the "@" or "/" list. */
internal class Hint(val title: String, val note: String, val pick: () -> Unit)

@Composable
internal fun Hints(hints: List<Hint>, index: Int, close: () -> Unit, pick: (Hint) -> Unit) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(
        remember(gap) { Beside(gap, above = true, toRight = false) },
        close,
        PopupProperties(focusable = false),
    ) {
        Sheet(Modifier.width(460.dp)) {
            val scroll = rememberScrollState()
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(scroll)) {
                hints.forEachIndexed { i, h ->
                    Row(
                        Modifier.fillMaxWidth()
                            .press(
                                round(7),
                                if (i == index) c.soft else Color.Transparent,
                                c.raise,
                            ) {
                                pick(h)
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Label(h.title, color = if (i == index) c.accent else c.ink, lines = 1)
                        Spacer(Modifier.width(10.dp))
                        Label(h.note, Modifier.weight(1f), color = c.mute, size = 12.sp, lines = 1)
                    }
                }
            }
            LaunchedEffect(index) {
                scroll.scrollTo(maxOf(0, scroll.maxValue * index / maxOf(1, hints.size - 1)))
            }
        }
    }
}
