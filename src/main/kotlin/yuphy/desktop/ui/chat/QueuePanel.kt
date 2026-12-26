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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.chat.Answers
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun QueuePanel(app: App, w: Workspace) {
    app.live()
    val answers = w.answers
    answers.pendingGuidance?.let {
        Label(
            tr("Sending clarification… ", "Передаю уточнение… ") + it.text,
            Modifier.fillMaxWidth(),
            color = c.accent,
            lines = 1,
        )
    }
    if (answers.queue.isEmpty()) return
    key(w, w.chat?.id) {
        QueueList(
            answers,
            answers.queue.toList(),
            answers.busy,
            answers.outbox.paused,
            answers.queue.filter(answers::canSteer).toSet(),
        ) {
            if (!w.selection.configured) app.settingsPage = Page.MODEL else it()
        }
    }
}

@Composable
internal fun QueueList(
    answers: Answers,
    messages: List<PendingMessage>,
    busy: Boolean,
    paused: Boolean,
    steerable: Set<PendingMessage>,
    send: (() -> Unit) -> Unit,
) {
    val queue = answers.outbox
    var collapsed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().border(1.dp, c.line, round(9)).padding(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                if (collapsed) Icons.right else Icons.down,
                if (collapsed) tr("Show queue", "Показать очередь")
                else tr("Hide queue", "Свернуть очередь"),
                size = 24,
                glyph = 12,
            ) {
                collapsed = !collapsed
            }
            val title = if (paused) tr("Paused", "На паузе") else tr("Queue", "Очередь")
            val total =
                count(messages.size, "message", "messages", "сообщение", "сообщения", "сообщений")
            Tip(
                tr(
                    "The queue is cleared when the project closes.",
                    "При закрытии проекта очередь очищается.",
                ),
                Modifier.weight(1f),
            ) {
                Label("$title · $total", size = 12.sp, weight = FontWeight.SemiBold, lines = 1)
            }
            if (paused)
                Action(tr("Start queue", "Запустить очередь"), Look.SOFT, small = true) {
                    send { queue.resume() }
                }
            else Action(tr("Pause", "Пауза"), Look.QUIET, small = true) { queue.pause() }
        }
        if (!collapsed)
            Column(Modifier.heightIn(max = 132.dp).verticalScroll(rememberScrollState())) {
                messages.forEachIndexed { index, message ->
                    key(message) {
                        val steer = busy && message in steerable
                        QueueRow(answers, message, index, messages.size, busy, steer, send)
                    }
                }
            }
    }
}

@Composable
private fun QueueRow(
    answers: Answers,
    message: PendingMessage,
    index: Int,
    size: Int,
    busy: Boolean,
    steer: Boolean,
    send: (() -> Unit) -> Unit,
) {
    val queue = answers.outbox
    Row(
        Modifier.fillMaxWidth()
            .padding(top = 3.dp)
            .background(c.raise, round(6))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(
            (index + 1).toString(),
            Modifier.padding(horizontal = 5.dp),
            size = 12.sp,
            color = c.mute,
        )
        Column(
            Modifier.weight(1f)
                .press(round(5), c.raise, c.soft) { answers.edit(message) }
                .padding(3.dp)
        ) {
            if (message.fullOnce != null)
                Label(onceLabel(), color = c.warn, lines = 1, size = 12.sp)
            if (message.text.isNotEmpty()) Label(message.text.replace('\n', ' '), lines = 1)
            if (message.files.isNotEmpty())
                Label(
                    message.files.joinToString { it.shown },
                    color = c.accent,
                    size = 12.sp,
                    lines = 1,
                )
        }
        if (size > 1) {
            IconButton(
                Icons.up,
                tr("Move up", "Переместить выше"),
                size = 24,
                glyph = 12,
                enabled = index > 0,
            ) {
                queue.move(message, index - 1)
            }
            IconButton(
                Icons.down,
                tr("Move down", "Переместить ниже"),
                size = 24,
                glyph = 12,
                enabled = index < size - 1,
            ) {
                queue.move(message, index + 1)
            }
        }
        IconButton(
            Icons.edit,
            tr("Edit queued message", "Изменить сообщение в очереди"),
            size = 26,
            glyph = 14,
        ) {
            answers.edit(message)
        }
        if (steer)
            Action(tr("Steer", "Уточнить"), Look.SOFT, small = true) { answers.steer(message) }
        else if (!busy)
            Action(tr("Send now", "Отправить сейчас"), Look.SOFT, small = true) {
                send { queue.sendNow(message) }
            }
        Box {
            var open by remember { mutableStateOf(false) }
            IconButton(Icons.more, tr("Message actions", "Действия с сообщением"), size = 26) {
                open = true
            }
            Menu(
                open,
                { open = false },
                buildList {
                    if (busy)
                        add(
                            Choice(
                                tr("Send next", "Отправить следующим"),
                                tr(
                                    "After this answer, then continue the queue",
                                    "После ответа, затем продолжить очередь",
                                ),
                            ) {
                                send { queue.sendNow(message) }
                            }
                        )
                    add(Choice(tr("Take back", "Вернуть в поле")) { answers.unqueue(message) })
                    add(
                        Choice(tr("Remove from queue", "Удалить из очереди"), danger = true) {
                            queue.remove(message)
                        }
                    )
                },
                above = true,
                toRight = true,
            )
        }
    }
}
