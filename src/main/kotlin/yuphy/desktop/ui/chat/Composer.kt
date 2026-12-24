package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.PathLabel
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.sans

/**
 * The field for a message with everything that belongs to it. @param over files are being dragged
 * over the chat
 */
@Composable
fun Composer(app: App, w: Workspace, over: Boolean) {
    app.live()
    val state = remember(w) { ComposerState(app, w) }
    LaunchedEffect(w, w.draft.version) { state.showDraft() }
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(w, app.composerFocus) { runCatching { keyboard.requestFocus() } }
    LaunchedEffect(w, state.command, state.file) { state.findHints() }
    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        w.scope.flash?.let { Label(it, Modifier.padding(horizontal = 4.dp), color = c.warn) }
        for (message in w.answers.queue) WaitingMessage(message) { w.answers.unqueue(message) }
        val files = w.draft.files.toList()
        Box {
            Column(
                Modifier.fillMaxWidth()
                    .background(if (over) c.soft else c.raise, round(11))
                    .border(1.dp, if (over) c.accent else c.line, round(11))
                    .padding(start = 12.dp, end = 9.dp, top = 11.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (files.isNotEmpty())
                    WrapRow { for (a in files) AttachmentChip(a) { w.draft.detach(a) } }
                MessageField(
                    state,
                    keyboard,
                    if (over) tr("Drop the files here", "Отпустите файлы здесь")
                    else if (w.talk) tr("Ask anything", "Спросите что угодно")
                    else
                        tr(
                            "What shall we do? @ adds a file, / shows commands",
                            "Что сделать? @ добавит файл, / покажет команды",
                        ),
                )
                ComposerBar(
                    app,
                    w,
                    state.value.text.isNotBlank() || files.isNotEmpty(),
                    state::submit,
                )
            }
            if (state.listed) Hints(state.hints, state.index, state::dismiss, state::choose)
        }
    }
}

@Composable
private fun MessageField(state: ComposerState, keyboard: FocusRequester, hint: String) =
    Box(Modifier.fillMaxWidth()) {
        if (state.value.text.isEmpty()) Label(hint, color = c.mute, size = 14.sp, lines = 1)
        BasicTextField(
            state.value,
            state::change,
            Modifier.fillMaxWidth()
                .heightIn(min = 42.dp, max = 240.dp)
                .verticalScroll(rememberScrollState())
                .focusRequester(keyboard)
                .onPreviewKeyEvent(state::onKey),
            textStyle = sans(c.ink, 14.sp),
            cursorBrush = SolidColor(c.accent),
        )
    }

@Composable
private fun WaitingMessage(message: PendingMessage, takeBack: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().background(c.raise, round(8)).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (message.fullOnce != null)
            Label(
                onceLabel(),
                Modifier.padding(end = 8.dp),
                color = c.warn,
                size = 12.sp,
                lines = 1,
            )
        Label(
            tr("Next: ", "Дальше: ") +
                message.text.ifEmpty { message.files.joinToString { it.shown } }.replace('\n', ' '),
            Modifier.weight(1f),
            color = c.mute,
            lines = 1,
        )
        IconButton(Icons.close, tr("Take back", "Вернуть в поле"), size = 26, glyph = 12) {
            takeBack()
        }
    }

@Composable
internal fun AttachmentChip(a: Attachment, remove: () -> Unit) =
    Row(
        Modifier.background(c.panel, round(7)).border(1.dp, c.line, round(7)).padding(start = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PathLabel(a.shown, Modifier.widthIn(max = 340.dp))
        IconButton(Icons.close, tr("Remove", "Убрать"), size = 24, glyph = 10, onClick = remove)
    }
