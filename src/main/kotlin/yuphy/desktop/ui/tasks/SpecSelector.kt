// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun <T> SelectSpec(
    title: String,
    options: List<T>,
    label: (T) -> String,
    selected: T? = null,
    pick: (T) -> Unit,
) {
    val trigger = remember { FocusRequester() }
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(restore) {
        if (restore) {
            trigger.requestFocus()
            restore = false
        }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.focusRequester(trigger)
                .press(round(7), c.soft, c.soft.copy(alpha = 0.75f), options.isNotEmpty()) {
                    open = true
                }
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(title, Modifier.weight(1f, fill = false), color = c.accent, lines = 1)
            Spacer(Modifier.width(6.dp))
            Icons.down.Draw(c.accent, 10.dp)
        }
        Menu(
            open,
            {
                open = false
                restore = true
            },
            options.map { item -> Choice(label(item), chosen = item == selected) { pick(item) } },
        )
    }
}
