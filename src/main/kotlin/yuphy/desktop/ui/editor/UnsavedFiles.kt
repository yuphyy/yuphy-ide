// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.CloseEdits

@Composable
internal fun UnsavedFiles(closing: CloseEdits) {
    val prompt = closing.pending ?: return
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(prompt) { keyboard.requestFocus() }
    Overlay(closing::cancel) {
        Sheet(
            Modifier.padding(top = 95.dp)
                .width(480.dp)
                .silentClick()
                .focusRequester(keyboard)
                .focusable()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label(
                    tr("Save changes before closing?", "Сохранить изменения перед закрытием?"),
                    weight = FontWeight.SemiBold,
                )
                Note(prompt.workspace.project.name() + " / " + prompt.tab.name)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Action(tr("Discard", "Не сохранять"), Look.QUIET, onClick = closing::discard)
                    Spacer(Modifier.weight(1f))
                    Action(tr("Cancel", "Отмена"), onClick = closing::cancel)
                    Spacer(Modifier.width(8.dp))
                    Action(tr("Save", "Сохранить"), Look.MAIN, onClick = closing::save)
                }
            }
        }
    }
}
