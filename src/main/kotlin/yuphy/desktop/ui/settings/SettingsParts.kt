// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c

/** A result of a check: what to say and whether it is good news. */
class Verdict(val text: String, val good: Boolean?)

@Composable
fun Said(v: Verdict?) {
    if (v != null)
        SelectionContainer {
            Label(
                v.text,
                color =
                    when (v.good) {
                        true -> c.ok
                        false -> c.bad
                        null -> c.mute
                    },
            )
        }
}

// ------------------------------------------------------------------- parts --

@Composable
fun Item(name: String, note: String = "", content: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Label(name, weight = FontWeight.Medium)
        content()
        if (note.isNotEmpty()) Note(note)
    }

@Composable
fun Pick(options: List<Pair<String, String>>, now: String, pick: (String) -> Unit) =
    Row(Modifier.background(c.raise, round(9)).padding(3.dp)) {
        for ((id, name) in options) Box(
            Modifier.press(round(7), if (id == now) c.panel else Color.Transparent, c.panel) {
                    pick(id)
                }
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            Label(
                name,
                color = if (id == now) c.accent else c.mute,
                weight = if (id == now) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }

@Composable
internal fun NumberField(value: Int, zero: String, change: (Int) -> Unit) {
    var text by remember { mutableStateOf(if (value == 0) "" else value.toString()) }
    Field(
        text,
        { t ->
            text = t.filter { it.isDigit() }.take(8)
            change(text.toIntOrNull() ?: 0)
        },
        Modifier.width(180.dp),
        zero,
    )
}
