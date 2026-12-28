// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.chat.RequestEdit
import yuphy.desktop.application.editor.aroundPicker
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun RequestEditor(app: App, w: Workspace) {
    app.live()
    val edit = w.answers.editing ?: return
    key(edit) {
        RequestForm(
            edit,
            edit.draft.files.toList(),
            busy = w.answers.busy,
            attach = {
                w.editor.aroundPicker(
                    {
                        if (app.workspace === w) {
                            val files =
                                FileDialogs(app.window)
                                    .files(tr("Attach files", "Прикрепить файлы"))
                            if (files.isNotEmpty() && app.workspace === w) edit.draft.attach(files)
                        }
                    },
                    w::filesChanged,
                )
            },
            cancel = {
                w.answers.cancelEdit()
                app.focusComposer()
            },
            send = {
                if (!w.selection.configured && edit.queued == null) app.settingsPage = Page.MODEL
                else if (w.answers.sendEdit(edit)) app.focusComposer()
            },
        )
    }
}

@Composable
internal fun RequestForm(
    edit: RequestEdit,
    files: List<Attachment>,
    busy: Boolean,
    attach: () -> Unit,
    cancel: () -> Unit,
    send: () -> Unit,
) {
    val keyboard = remember { FocusRequester() }
    val draft = edit.draft
    var words by remember { mutableStateOf(draft.text) }
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    Overlay({}) {
        Sheet(Modifier.align(Alignment.Center).padding(20.dp).width(610.dp).silentClick()) {
            Column(
                Modifier.fillMaxWidth().padding(15.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        if (edit.queued != null)
                            tr("Edit queued message", "Изменить сообщение в очереди")
                        else tr("Edit request", "Изменить запрос"),
                        Modifier.weight(1f),
                        size = 18.sp,
                        weight = FontWeight.SemiBold,
                    )
                    IconButton(
                        Icons.close,
                        tr("Close", "Закрыть"),
                        size = 28,
                        glyph = 12,
                        onClick = cancel,
                    )
                }
                Note(
                    if (edit.queued != null)
                        tr(
                            "Your message keeps its position. Saving clears one-time access.",
                            "Место в очереди сохранится. При сохранении разовый доступ сбросится.",
                        )
                    else
                        tr(
                            "The revised request continues this chat. Earlier messages stay in the conversation.",
                            "Исправленный запрос продолжит этот чат. Предыдущие сообщения останутся в переписке.",
                        )
                )
                Field(
                    words,
                    {
                        words = it
                        draft.text = it
                    },
                    Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent { event ->
                        val submit =
                            event.type == KeyEventType.KeyDown &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                (if (MAC) event.isMetaPressed else event.isCtrlPressed)
                        if (submit && edit.ready) send()
                        submit
                    },
                    lines = 6,
                )
                val missing = edit.missing.filterNot { name -> files.any { it.shown == name } }
                if (missing.isNotEmpty()) {
                    Note(
                        tr(
                            "Choose these files again to include them",
                            "Чтобы приложить эти файлы, выберите их заново",
                        ),
                        color = c.warn,
                    )
                    for (name in missing) PathLabel(name)
                }
                if (files.isNotEmpty())
                    WrapRow { for (file in files) AttachmentChip(file) { draft.detach(file) } }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        Icons.attach,
                        tr("Attach files", "Прикрепить файлы"),
                        onClick = attach,
                    )
                    Spacer(Modifier.weight(1f))
                    Action(tr("Cancel", "Отмена"), Look.QUIET, onClick = cancel)
                    Action(
                        if (edit.queued != null) tr("Save", "Сохранить")
                        else if (busy) tr("Queue", "В очередь") else tr("Send", "Отправить"),
                        Look.MAIN,
                        enabled = words.isNotBlank() || files.isNotEmpty(),
                        onClick = send,
                    )
                }
            }
        }
    }
}
