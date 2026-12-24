// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbReply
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

/** The agent of bb asks and waits. */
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
    if (p.kind == "bb-ask" || p.kind == "bb-answer") return QuestionForm(w, p)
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
            if (p.kind == "bb-grant")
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
    val chosen = remember(p.id) { mutableStateMapOf<String, List<String>>() }
    val words = remember(p.id) { mutableStateMapOf<String, String>() }
    fun id(q: JsonObject) = q.text("id")
    fun answered(q: JsonObject) =
        chosen[id(q)]?.isNotEmpty() == true || words[id(q)]?.isNotBlank() == true
    Card(c.warn) {
        Label(tr("The agent asks", "Агент спрашивает"), weight = FontWeight.SemiBold)
        for (q in asked) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val key = id(q)
            val many = q.get("multiSelect")?.asBoolean == true
            SelectionContainer { Label(q.text("prompt")) }
            for (o in q.getAsJsonArray("options")?.map { it.asJsonObject } ?: emptyList()) {
                val value = o.text("value")
                val on = value in (chosen[key] ?: emptyList())
                Row(
                    Modifier.fillMaxWidth()
                        .press(round(8), if (on) c.soft else c.raise, if (on) c.soft else c.line) {
                            chosen[key] =
                                if (!many) (if (on) emptyList() else listOf(value))
                                else
                                    (chosen[key] ?: emptyList()).let {
                                        if (on) it - value else it + value
                                    }
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Column {
                        Label(
                            o.text("label"),
                            color = if (on) c.accent else c.ink,
                            weight = FontWeight.Medium,
                        )
                        o.text("description").let { if (it.isNotEmpty()) Note(it) }
                    }
                }
            }
            if (q.get("allowFreeText")?.asBoolean != false)
                Field(
                    words[key] ?: "",
                    { words[key] = it.take(4000) },
                    Modifier.fillMaxWidth(),
                    tr("Or in your own words", "Или своими словами"),
                )
        }
        WrapRow {
            Action(
                tr("Answer", "Ответить"),
                Look.MAIN,
                enabled = asked.all { answered(it) || it.get("required")?.asBoolean == false },
            ) {
                w.answers.reply(
                    p,
                    asked.filter(::answered).map {
                        BbReply(id(it), chosen[id(it)] ?: emptyList(), words[id(it)] ?: "")
                    },
                )
            }
        }
    }
}
