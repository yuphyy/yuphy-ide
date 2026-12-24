// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.ReviewLines
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun ReviewBar(
    lines: ReviewLines,
    chat: String,
    clear: () -> Unit,
    attach: () -> Unit,
    draft: (String) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var comment by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().background(c.raise).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(lines.label, Modifier.weight(1f), color = c.accent)
            IconButton(
                Icons.close,
                tr("Clear selection", "Снять выделение"),
                size = 24,
                glyph = 10,
                onClick = clear,
            )
        }
        if (editing) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Field(
                comment,
                { comment = it },
                Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                    if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) false
                    else {
                        editing = false
                        true
                    }
                },
                hint = tr("What should the agent change?", "Что агенту нужно исправить?"),
                lines = 2,
            )
            Label(
                tr("Draft in “$chat”", "Черновик в чате «$chat»"),
                color = c.mute,
                size = 12.sp,
                lines = 1,
            )
            WrapRow {
                Action(
                    tr("Add to draft", "В черновик"),
                    Look.MAIN,
                    enabled = comment.isNotBlank(),
                    small = true,
                ) {
                    draft(comment)
                }
                Action(tr("Back", "Назад"), Look.QUIET, small = true) { editing = false }
            }
        } else {
            WrapRow {
                Action(tr("Request changes", "На доработку"), Look.SOFT, small = true) {
                    editing = true
                }
                if (lines.after != null && lines.before == null)
                    Action(
                        tr("Add to the chat", "Добавить в чат"),
                        Look.OUTLINE,
                        small = true,
                        onClick = attach,
                    )
            }
            Note(
                tr(
                    "Shift+click another number to select a range.",
                    "Shift+щелчок по другому номеру выделит диапазон.",
                )
            )
        }
    }
}
