// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.chat.AttachmentInfo
import yuphy.desktop.application.chat.MessageDraft
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun AttachmentChip(draft: MessageDraft, a: Attachment) =
    key(a) {
        var info by remember { mutableStateOf<AttachmentInfo?>(null) }
        var expanded by remember { mutableStateOf(false) }
        LaunchedEffect(a, expanded) { draft.describe(a, expanded) { info = it } }
        Column(
            Modifier.widthIn(max = 460.dp)
                .background(c.panel, round(7))
                .border(1.dp, c.line, round(7))
                .padding(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PathLabel(a.shown, Modifier.weight(1f, fill = false))
                Action(tr("Remove", "Убрать"), Look.QUIET, small = true) { draft.detach(a) }
            }
            WrapRow {
                val type =
                    if (a.folder) tr("Folder", "Папка")
                    else
                        a.name.substringAfterLast('.', "").take(12).uppercase().ifBlank {
                            tr("File", "Файл")
                        }
                Note(type + (info?.size?.let { " · " + it + tr(" bytes", " байт") } ?: ""))
                if (info?.canPreview == true || expanded)
                    Action(
                        if (expanded) tr("Hide", "Скрыть") else tr("Preview", "Просмотр"),
                        Look.SOFT,
                        small = true,
                    ) {
                        expanded = !expanded
                    }
            }
            if (info?.changed == true)
                Note(
                    tr(
                        "File changed or unavailable. Attach it again.",
                        "Файл изменён или недоступен. Прикрепите его заново.",
                    )
                )
            else if (expanded) {
                Note(
                    tr("Local text · up to 2,000 characters", "Локальный текст · до 2 000 символов")
                )
                val text = info?.text
                Label(
                    when (text) {
                        null ->
                            if (info?.canPreview == true) "…"
                            else tr("Preview unavailable", "Просмотр недоступен")
                        "" -> tr("Empty file", "Пустой файл")
                        else -> text
                    },
                    Modifier.heightIn(max = 110.dp).verticalScroll(rememberScrollState()),
                )
            }
            if (draft.inWorktree)
                Note(
                    tr(
                        "Remove attachments before starting a bb worktree task. File upload is disabled.",
                        "Перед запуском задачи bb в рабочем дереве уберите вложения. Передача файлов отключена.",
                    )
                )
        }
    }
