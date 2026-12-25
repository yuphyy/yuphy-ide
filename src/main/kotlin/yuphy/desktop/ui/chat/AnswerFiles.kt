// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.nio.file.Path
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.text.Block
import yuphy.desktop.domain.text.DocumentRows
import yuphy.desktop.domain.text.Markdown
import yuphy.desktop.domain.text.Span
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.PathLabel
import yuphy.desktop.ui.kit.Sizes
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.text.MarkdownText
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.file.TextFile

@Composable
internal fun ChangedFiles(app: App, w: Workspace, chat: Chat, m: Message) =
    Column(Modifier.fillMaxWidth().background(c.raise, round(10)).padding(6.dp)) {
        app.live()
        val left = m.edited.filter { it.run.isNotEmpty() && !it.undone && !it.accepted }
        Row(
            Modifier.padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                tr("Changed in the project", "Изменено в проекте"),
                Modifier.weight(1f),
                weight = FontWeight.SemiBold,
            )
            if (left.size > 1) {
                val available = left.none(w.changes::changing)
                Action(
                    tr("Revert all", "Откатить всё"),
                    Look.QUIET,
                    small = true,
                    enabled = available && !w.answers.busy(chat),
                ) {
                    w.changes.revert(chat, left)
                }
                Action(
                    tr("Accept all", "Принять всё"),
                    Look.SOFT,
                    small = true,
                    enabled = available,
                ) {
                    left.forEach { w.changes.accept(chat, it) }
                }
            }
        }
        for (e in m.edited) ChangedFile(app, w, chat, e, !w.answers.busy(chat))
    }

@Composable
private fun ChangedFile(app: App, w: Workspace, chat: Chat, e: EditedFile, free: Boolean) {
    app.live()
    val can = e.run.isNotEmpty() && !e.undone && !w.changes.changing(e)
    Row(
        Modifier.fillMaxWidth()
            .press(round(7), Color.Transparent, c.line, can || e.run.isEmpty()) {
                if (can) w.changes.compare(chat, e) else w.editor.open(Path.of(e.abs))
            }
            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PathLabel(e.path, Modifier.weight(1f), if (e.undone) c.mute else c.ink)
        Spacer(Modifier.width(10.dp))
        if (e.undone) Note(tr("reverted", "отменено"), Modifier.padding(end = 8.dp))
        else {
            if (e.deleted) Note(tr("deleted", "удалён"), Modifier.padding(end = 6.dp))
            Sizes(e.added, e.removed)
        }
        Spacer(Modifier.width(6.dp))
        if (!e.undone && !e.deleted && DocumentRows.hasPreview(e.path))
            Action(tr("Open", "Открыть"), Look.QUIET, small = true) {
                app.services.system.open(Path.of(e.abs))?.let(w.scope::flash)
            }
        if (can) {
            if (e.accepted) Note(tr("accepted", "принято"), Modifier.padding(end = 8.dp))
            else
                Action(tr("Accept", "Принять"), Look.QUIET, small = true) {
                    w.changes.accept(chat, e)
                }
            if (free)
                Action(tr("Revert", "Откатить"), Look.QUIET, small = true) {
                    w.changes.revert(chat, listOf(e))
                }
        }
    }
}

@Composable
internal fun AnswerText(
    app: App,
    w: Workspace,
    chat: Chat,
    answer: Message,
    text: String,
    saveAs: (String) -> Path? = FileDialogs(app.window)::saveCopy,
) {
    val deck =
        if (answer.bbTask == null) null
        else answer.made.singleOrNull { it.name.endsWith(".pptx", true) }?.name
    val title = tr("Preview presentation", "Предпросмотр презентации")
    val blocks =
        remember(text, deck, title) {
            val parsed = Markdown.parse(text)
            if (deck == null) parsed
            else
                parsed.map { block ->
                    // The gallery images stay on bb. Use the local deck without running remote UI
                    // code.
                    if (block is Block.Code && block.language == "ui" && isSlideGallery(block.text))
                        Block.Paragraph(listOf(Span(title, link = deck)))
                    else block
                }
        }
    MarkdownText(
        blocks,
        { target, label -> w.answerFiles.follow(chat, answer, target, label, saveAs) },
        app::browse,
        SystemClipboard::copy,
    )
}

private fun isSlideGallery(code: String): Boolean {
    val card = code.trim()
    return card.startsWith("Card(") &&
        card.contains("Gallery([\"\$BB_THREAD_STORAGE/") &&
        card.contains("/slide-") &&
        card.endsWith(")])")
}

@Composable
internal fun MadeFiles(app: App, w: Workspace, chat: Chat, m: Message) =
    Column(Modifier.fillMaxWidth().background(c.raise, round(10)).padding(6.dp)) {
        Label(
            tr("Files for you", "Файлы для вас"),
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            weight = FontWeight.SemiBold,
        )
        for (f in m.made) {
            val file = w.answerFiles.path(chat, f) ?: continue
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(f.name, Modifier.weight(1f), mono(c.ink, 12.sp), maxLines = 1)
                if (remember(f) { DocumentRows.hasPreview(f.name) || TextFile.isText(file) })
                    Action(tr("View", "Посмотреть"), Look.QUIET, small = true) {
                        w.editor.open(file)
                    }
                Action(tr("Open", "Открыть"), Look.QUIET, small = true) {
                    app.services.system.open(file)?.let(w.scope::flash)
                }
                Action(tr("Show in folder", "Показать в папке"), Look.QUIET, small = true) {
                    app.services.system.reveal(file)?.let(w.scope::flash)
                }
            }
        }
    }
