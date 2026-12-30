// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.seconds
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.ui.bb.BbQuestionForm
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.text.MarkdownText
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

/** Steps between two pieces of text. */
internal class StepRun(val from: Int) {
    val parts = ArrayList<AnswerPart>()
}

// ------------------------------------------------------------------- steps --

@Composable
internal fun StepGroup(
    app: App,
    w: Workspace,
    m: Message,
    g: StepRun,
    id: String,
    running: Boolean,
    took: Long,
) {
    app.live()
    val steps = g.parts.count { it.type == "step" }
    val waits = g.parts.filter { it.state == "wait" }
    val open = app.opened[id] ?: running
    // while the agent works its last steps stay in sight; the rest is one press away
    val short = running && app.opened[id] == null && g.parts.size > 6
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (steps > 1 || !running)
            Row(
                Modifier.press(round(6), Color.Transparent, c.raise) {
                        app.toggle(id, open && !short)
                    }
                    .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                (if (open && !short) Icons.down else Icons.right).Draw(
                    c.mute,
                    11.dp,
                    Modifier.padding(horizontal = 3.dp),
                )
                Spacer(Modifier.width(5.dp))
                val time = if (took > 1000) ", " + seconds(took) else ""
                Label(
                    if (steps == 0) tr("Thinking", "Размышление") + time
                    else count(steps, "step", "steps", "шаг", "шага", "шагов") + time,
                    color = c.mute,
                )
            }
        if (open)
            (if (short) g.parts.takeLast(3) else g.parts).forEach { p ->
                val i = g.parts.indexOf(p)
                if (p.state != "wait") key(i) { Step(app, w, p, "$id/$i") }
            }
        for (p in waits) key("ask" + p.id) {
            if (p.asksForAnswer || p.kind.startsWith("bb")) BbQuestionForm(app, w, p, m.bbTask)
            else PermissionCard(w, p)
        }
    }
}

/** @param nested puts the steps of an agent of the team under its name */
@Composable
internal fun Step(app: App, w: Workspace, p: AnswerPart, id: String, nested: Boolean = true) {
    app.live()
    val think = p.type == "think"
    val command = p.command
    val agent = p.tool == "Agent"
    val can = think || p.detail.isNotEmpty() || command && (p.state != "run" || !nested)
    val open = app.opened[id] ?: false
    val dot =
        when {
            think -> c.line
            p.state == "ok" -> c.ok
            p.state == "run" -> c.accent
            p.state == "denied" -> c.mute
            else -> c.bad
        }
    // what an agent of the team does stands under its name
    Column(if (p.by.isEmpty() || !nested) Modifier else Modifier.padding(start = 18.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .press(round(6), Color.Transparent, if (can) c.raise else Color.Transparent, can) {
                    app.toggle(id, open)
                }
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Dot(dot, 7, Modifier.padding(top = 7.dp))
            Spacer(Modifier.width(9.dp))
            if (agent)
                Label(
                    p.label,
                    Modifier.widthIn(min = 88.dp, max = 220.dp),
                    weight = FontWeight.SemiBold,
                    lines = 1,
                )
            else
                Label(
                    if (think) tr("Thinking", "Размышление") else p.label,
                    Modifier.width(88.dp),
                    color = c.mute,
                    lines = 1,
                )
            Spacer(Modifier.width(6.dp))
            if (p.target.isNotEmpty())
                BasicText(
                    p.target.lineSequence().first() + if (p.target.contains('\n')) " …" else "",
                    Modifier.weight(1f, false).padding(top = 1.dp),
                    mono(c.ink, 12.sp),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            val note =
                if (think) (if (p.ms > 1500) seconds(p.ms) else "")
                else p.note.ifEmpty { if (p.state == "denied") tr("declined", "отклонено") else "" }
            if (note.isNotEmpty()) {
                Spacer(Modifier.width(9.dp))
                Label(note, color = c.mute, size = 12.sp, lines = 1)
            }
        }
        if (open && can) StepDetail(app, w, p, think, command)
    }
}

@Composable
private fun StepDetail(app: App, w: Workspace, p: AnswerPart, think: Boolean, command: Boolean) {
    app.live()
    val pal = c
    Column(
        Modifier.padding(start = 20.dp, top = 4.dp, bottom = 5.dp)
            .fillMaxWidth()
            .background(pal.bg, round(8))
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val text =
            if (think) p.text.trim()
            else p.detail.ifEmpty { if (command) tr("(no output)", "(нет вывода)") else "" }
        val cut = if (text.length > 20_000) "…" + text.takeLast(20_000) else text
        SelectionContainer {
            if (think) Label(cut, color = pal.mute)
            else if (p.tool == "Agent" || p.tool == "Delegate")
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    MarkdownText(cut, w.editor::open, app::browse, SystemClipboard::copy)
                }
            else
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    if (command) BasicText("$ " + p.target, style = mono(pal.accent, 12.sp))
                    if (p.diff) DiffText(cut, pal) else BasicText(cut, style = mono(pal.ink, 12.sp))
                }
        }
        if (!think && p.tool in setOf("Read", "Edit", "Write", "Cells", "Pdf"))
            DisableSelection {
                Action(tr("Open the file", "Открыть файл"), Look.RAISED, small = true) {
                    w.editor.open(p.target)
                }
            }
        if (p.file.isNotEmpty())
            DisableSelection {
                Action(tr("Open the file", "Открыть файл"), Look.RAISED, small = true) {
                    w.editor.open(p.file)
                }
            }
    }
}

@Composable
private fun DiffText(text: String, p: Palette) {
    val shown =
        remember(text, p) {
            buildAnnotatedString {
                for ((i, l) in text.split('\n').withIndex()) {
                    if (i > 0) append('\n')
                    withStyle(
                        SpanStyle(
                            color =
                                if (l.startsWith("+")) p.ok
                                else if (l.startsWith("-")) p.bad else p.mute
                        )
                    ) {
                        append(l)
                    }
                }
            }
        }
    BasicText(shown, style = mono(p.ink, 12.sp))
}

/** The agent waits here until the user decides. */
@Composable
private fun PermissionCard(w: Workspace, p: AnswerPart) =
    Card(c.warn) {
        val mcp = p.kind == "mcp"
        if (p.by.isNotEmpty()) Note(tr("Asked by: ", "Спрашивает: ") + p.by)
        Label(
            p.description.ifEmpty {
                if (mcp) tr("Allow this tool call?", "Разрешить вызов инструмента?")
                else tr("Allow this command?", "Разрешить команду?")
            },
            weight = FontWeight.SemiBold,
        )
        SelectionContainer {
            Box(
                Modifier.fillMaxWidth()
                    .background(c.bg, round(7))
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 11.dp, vertical = 9.dp)
            ) {
                BasicText(
                    p.target + if (p.args.isEmpty()) "" else "\n" + p.args,
                    style = mono(c.ink),
                )
            }
        }
        WrapRow {
            Action(tr("Allow", "Разрешить"), Look.MAIN) { w.answers.approve(p, "yes") }
            if (w.scope.taskId == null)
                Action(
                    if (mcp) tr("Allow for this connection", "Разрешить до переподключения")
                    else tr("Always in this chat", "Всегда в этом чате")
                ) {
                    w.answers.approve(p, "always")
                }
            Action(tr("Decline", "Отклонить")) { w.answers.approve(p, "no") }
        }
    }
