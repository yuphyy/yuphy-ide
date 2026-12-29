// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

/** The agent asks and waits. Permissions and questions are separate. */
@Composable
fun BbQuestionForm(app: App, w: Workspace, p: AnswerPart, work: BbTask?) {
    app.live()
    val page =
        p.page.ifEmpty { null }
            ?: if (p.parent.isEmpty()) work?.let { w.bbResults.page(it) } else null
    if (p.parent.isNotEmpty() && p.by.isNotEmpty()) Note(tr("Asked by: ", "Спрашивает: ") + p.by)
    if (p.kind == "bb-form")
        return Card(c.warn) {
            Label(
                tr(
                    "bb asks something that only its own page can show: ",
                    "bb спрашивает то, что умеет показать только его страница: ",
                ) + p.target,
                weight = FontWeight.SemiBold,
            )
            if (page != null)
                WrapRow { Action(tr("Open in bb", "Открыть в bb"), Look.MAIN) { app.browse(page) } }
            else
                Note(
                    tr(
                        "Add the address of bb in the settings to open it from here.",
                        "Добавьте адрес bb в настройках, чтобы открывать его отсюда.",
                    )
                )
        }
    if (p.asksForAnswer) return QuestionForm(w, p)
    if (p.kind == "bb-copy")
        return Card(c.accent) {
            Label(p.description, weight = FontWeight.SemiBold)
            Label(p.target)
            Note(
                tr(
                    "The agent works on the server, so it needs the files that are open here. Everything from .gitignore stays on this computer. The changes come back by themselves, and you can revert them. Asked once for this project.",
                    "Агент работает на сервере, поэтому ему нужны файлы, открытые здесь. Всё, что в .gitignore, останется на этом компьютере. Правки вернутся сами, их можно откатить. Вопрос задаётся один раз на проект.",
                )
            )
            if (p.args.isNotEmpty())
                Note(
                    tr("Also stays here: ", "Тоже останется здесь: ") +
                        p.args.lines().let {
                            it.take(8).joinToString(", ") +
                                if (it.size > 8)
                                    tr(" and ${it.size - 8} more", " и ещё ${it.size - 8}")
                                else ""
                        }
                )
            WrapRow {
                Action(tr("Send", "Отправить"), Look.MAIN) { w.answers.approve(p, "yes") }
                Action(tr("Do not send", "Не отправлять")) { w.answers.approve(p, "no") }
            }
        }
    Card(c.warn) {
        Label(p.description, weight = FontWeight.SemiBold)
        SelectionContainer {
            Box(
                Modifier.fillMaxWidth()
                    .background(c.bg, round(7))
                    .heightIn(max = 320.dp)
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
            if (p.kind == "bb-grant" && w.scope.taskId == null)
                Action(tr("For the whole task", "На всю задачу")) { w.answers.approve(p, "always") }
            Action(tr("Decline", "Отклонить")) { w.answers.approve(p, "no") }
        }
    }
}

@Composable
private fun QuestionForm(w: Workspace, p: AnswerPart) {
    val asked =
        remember(p.args) {
            runCatching { JsonParser.parseString(p.args).asJsonArray.map { it.asJsonObject } }
                .getOrDefault(emptyList<JsonObject>())
        }
    val draft = remember(p, p.args) { QuestionDraft(asked) }
    Card(c.accent) {
        Label(
            tr("The agent asks", "Агент спрашивает"),
            color = c.accent,
            weight = FontWeight.SemiBold,
        )
        if (asked.isEmpty())
            Note(
                tr(
                    "Could not read this question. Open it in bb or stop and retry the task.",
                    "Не удалось прочитать вопрос. Откройте его в bb или остановите задачу и повторите запрос.",
                )
            )
        for (q in asked) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectionContainer { Label(q.text("prompt"), weight = FontWeight.SemiBold) }
            val options = q.getAsJsonArray("options")?.map { it.asJsonObject }.orEmpty()
            if (q.get("multiSelect")?.asBoolean == true)
                Note(tr("Choose one or more options", "Можно выбрать несколько вариантов"))
            for ((index, o) in options.withIndex()) {
                val value = o.text("value").ifBlank { o.text("label") }
                val on = value in draft.selected(q)
                Row(
                    Modifier.fillMaxWidth()
                        .semantics { selected = on }
                        .press(round(8), if (on) c.soft else c.raise, if (on) c.soft else c.line) {
                            draft.choose(q, value)
                        }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(25.dp).background(if (on) c.accent else c.bg, round(6)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label(
                            (index + 1).toString(),
                            color = if (on) c.bg else c.mute,
                            weight = FontWeight.SemiBold,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Label(
                            o.text("label").ifBlank { value },
                            color = if (on) c.accent else c.ink,
                            weight = FontWeight.Medium,
                        )
                        o.text("description").let { if (it.isNotEmpty()) Note(it) }
                    }
                    if (on) Label("✓", color = c.accent, weight = FontWeight.SemiBold)
                }
            }
            if (q.get("allowFreeText")?.asBoolean != false)
                Field(
                    draft.written(q),
                    { draft.write(q, it) },
                    Modifier.fillMaxWidth(),
                    tr("Your own answer", "Свой ответ"),
                    lines = 2,
                )
        }
        WrapRow {
            Action(
                tr("Answer and continue", "Ответить и продолжить"),
                Look.MAIN,
                enabled = draft.ready,
            ) {
                w.answers.reply(p, draft.replies())
            }
        }
    }
}
