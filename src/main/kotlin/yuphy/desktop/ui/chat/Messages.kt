// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.seconds
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.DelegationProtocol
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.TodoItem
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.domain.text.Markdown
import yuphy.desktop.ui.bb.BbResultCard
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.CopyButton
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.text.annotated
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.desktop.ui.theme.sans

@Composable
internal fun UserMessage(m: Message, edit: () -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Spacer(Modifier.weight(0.14f))
        Row(
            Modifier.weight(0.86f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.Bottom,
        ) {
            IconButton(
                Icons.edit,
                tr("Edit request", "Изменить запрос"),
                size = 28,
                glyph = 14,
                onClick = edit,
            )
            Spacer(Modifier.width(4.dp))
            Column(
                Modifier.background(c.raise, round(10))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (m.text.isNotEmpty()) SelectionContainer { UserText(m.text) }
                for (f in m.files) BasicText(f, style = mono(c.accent, 12.sp))
            }
        }
    }

/** The user's words stay as they were typed; only code is set apart. */
@Composable
private fun UserText(text: String) {
    val p = c
    val shown =
        remember(text, p) {
            if (!text.contains('`')) buildAnnotatedString { append(text) }
            else
                annotated(
                    Markdown.inline(
                            text.replace("*", "\\*").replace("_", "\\_").replace("~", "\\~")
                        )
                        .map { it.copy(link = null) },
                    p,
                    { _, _ -> },
                    {},
                )
        }
    BasicText(shown, style = sans(p.ink, 14.sp))
}

@Composable
internal fun AgentMessage(
    app: App,
    w: Workspace,
    chat: Chat,
    m: Message,
    index: Int,
    last: Boolean,
) =
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        app.live()
        val id = chat.id + ":" + index
        val blocks = ArrayList<Any>()
        m.parts.forEachIndexed { i, p ->
            when {
                p.type == "guidance" -> blocks.add(p)
                p.type == "text" -> if (p.text.isNotBlank()) blocks.add(p)
                p.type == "step" || p.text.isNotBlank() ->
                    ((blocks.lastOrNull() as? StepRun) ?: StepRun(i).also { blocks.add(it) })
                        .parts
                        .add(p)
            }
        }
        val lastGroup = blocks.lastOrNull { it is StepRun }
        val single = blocks.count { it is StepRun } == 1
        blocks.forEachIndexed { i, b ->
            if (b is StepRun)
                key(b.from) {
                    StepGroup(
                        app,
                        w,
                        m,
                        b,
                        "$id:${b.from}",
                        !m.done && i == blocks.size - 1,
                        if (single && b === lastGroup) m.took else 0,
                    )
                }
            else if (b is AnswerPart && b.type == "guidance")
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    Note(tr("Your clarification", "Ваше уточнение"), color = c.accent)
                    SelectionContainer { UserText(b.text) }
                }
            else if (b is AnswerPart)
                key(m, "t$i") {
                    // tasks for the team are shown as steps, not as blocks
                    val text = DelegationProtocol.hide(b.text).trim()
                    if (text.isNotEmpty())
                        AnswerSelection({ fragment ->
                            if (
                                w === app.workspace &&
                                    w.chat === chat &&
                                    chat.messages.getOrNull(index) === m
                            ) {
                                w.draft.quote(fragment)
                                app.focusComposer()
                            }
                        }) {
                            AnswerText(app, w, chat, m, text)
                        }
                }
        }
        PlanCard(m.todo, m.done)
        val status = m.status
        val again =
            last &&
                m.done &&
                (w.scope.taskId == null ||
                    m.bbTask == null ||
                    (m.bbTask?.open == true && !m.bbTask?.thread.isNullOrEmpty()))
        val continues = again && w.answers.willContinue(m)
        if (status != null) AnswerStatus(status, m.since)
        for (n in m.notes) Note(n)
        val error = m.error
        val settings = m.settings
        if (error != null)
            Card(c.bad) {
                SelectionContainer { Label(error) }
                recoveryHint(error)?.let { Label(it, color = c.mute) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (again)
                        Action(
                            if (continues) tr("Continue", "Продолжить")
                            else tr("Try again", "Повторить"),
                            Look.MAIN,
                        ) {
                            w.answers.retry(m)
                        }
                    if (settings)
                        Action(tr("Open settings", "Открыть настройки")) {
                            app.settingsPage = Page.MODEL
                        }
                }
            }
        if (m.stopped)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Note(tr("Stopped.", "Остановлено."))
                if (again)
                    Action(
                        if (continues) tr("Continue", "Продолжить")
                        else tr("Try again", "Повторить"),
                        small = true,
                    ) {
                        w.answers.retry(m)
                    }
            }
        if (m.done) {
            m.bbTask?.let { BbResultCard(app, w, m, it, last) }
            if (m.edited.isNotEmpty()) ChangedFiles(app, w, chat, m)
            if (m.made.isNotEmpty()) MadeFiles(app, w, chat, m)
            if (m.memory.isNotEmpty()) MemoryCard(app, w, m)
            key(m) { TokenCard(TaskTokens.of(m)) }
            AnswerFooter(app, m)
        }
    }

@Composable
private fun AnswerFooter(app: App, m: Message) {
    app.live()
    val bits =
        listOfNotNull(
            listOf(m.by, m.model)
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" · ")
                .ifEmpty { null },
            if (m.took > 1000) seconds(m.took) else null,
        )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Note(bits.joinToString(" · "), Modifier.weight(1f))
        val text = m.plain
        if (text.isNotEmpty())
            CopyButton(tr("Copy the answer", "Копировать ответ")) { SystemClipboard.copy(text) }
    }
}

@Composable
private fun AnswerStatus(text: String, since: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Dot(c.accent, 7)
        Label(text, color = c.mute)
        if (since > 0 && now - since >= 3000) Label(seconds(now - since), color = c.mute)
    }
}

@Composable
private fun PlanCard(todo: List<TodoItem>, done: Boolean) {
    val ready = todo.count { it.status == "completed" }
    if (todo.isEmpty() || done && ready == todo.size) return
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(10))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Label(
            tr("Plan: $ready of ${todo.size}", "План: $ready из ${todo.size}"),
            weight = FontWeight.SemiBold,
        )
        for (t in todo) Row {
            Dot(
                if (t.status == "completed") c.ok
                else if (t.status == "in_progress") c.accent else c.line,
                7,
                Modifier.padding(top = 7.dp),
            )
            Spacer(Modifier.width(9.dp))
            Label(t.text, color = if (t.status == "completed") c.mute else c.ink)
        }
    }
}
