// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.AnalysisItem
import yuphy.desktop.application.project.AttachmentAnalysis
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

@Composable
internal fun AnalysisDialog(app: App, w: Workspace) {
    app.live()
    val action = w.analysis
    val s = action.session ?: return
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(w) { focus.clearFocus(force = true) }
    DisposableEffect(w) { onDispose { action.close() } }
    var choice by remember(s) { mutableStateOf(s.choice) }
    val plan = action.plan
    val editable = !action.busy && !action.started
    val preview = plan != null && choice == s.choice
    var confirmed by remember(s, plan) { mutableStateOf(false) }
    var pictures by remember(s, plan) { mutableStateOf(false) }
    var cli by remember(s, plan) { mutableStateOf(false) }
    val blocked = action.partial && !confirmed || action.pictures && !pictures || s.cli && !cli
    Overlay({}) {
        Sheet(Modifier.align(Alignment.Center).padding(22.dp).width(700.dp).silentClick()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                app.live()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        tr("Analyze files", "Анализ вложений"),
                        Modifier.weight(1f),
                        size = 17.sp,
                        weight = FontWeight.SemiBold,
                    )
                    Action(
                        tr("Close", "Закрыть"),
                        Look.QUIET,
                        enabled = !action.busy && !action.saving,
                        small = true,
                    ) {
                        action.dismiss()
                    }
                }
                Column(
                    Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    app.live()
                    Label(s.recipient, color = c.accent, weight = FontWeight.Medium)
                    Note(
                        tr(
                            "Only the question, approved sources and optional reading method. No chat history, commands or MCP.",
                            "Только вопрос, выбранные данные и необязательная методика. Без истории чата, команд и MCP.",
                        )
                    )
                    Label(
                        s.question.ifEmpty {
                            tr(
                                "Type your question in chat first.",
                                "Сначала напишите вопрос в чате.",
                            )
                        },
                        lines = 4,
                    )
                    if (preview) EvidencePreview(action)
                    if (action.result.isNotBlank()) Result(action, action.saving)
                    if (action.busy && action.partialText.isNotEmpty()) Note(action.partialText)
                    if (editable) AnalysisOptions(s, choice, s.names) { choice = it }
                    var number = 0
                    for ((index, file) in w.draft.files.withIndex()) {
                        val item =
                            if (choice == s.choice) action.evidence.getOrNull(index) else null
                        Source(
                            file.shown,
                            item,
                            choice.ranges[index].orEmpty(),
                            editable,
                            number,
                            plan?.submitted(number) == true,
                            plan?.acknowledged(number) == true,
                        ) { value ->
                            choice = choice.copy(ranges = choice.ranges + (index to value))
                        }
                        if (item?.source != null) number++
                    }
                    var source = 0
                    if (action.result.isNotBlank())
                        action.evidence.forEach { item ->
                            Source(
                                item.name,
                                item,
                                "",
                                false,
                                source,
                                plan?.submitted(source) == true,
                                plan?.acknowledged(source) == true,
                            ) {}
                            if (item.source != null) source++
                        }
                    if (preview) {
                        val cost = plan.cost()
                        val code =
                            action.evidence
                                .mapNotNull { it.source }
                                .filter { it.code() }
                                .sumOf { it.bytes() }
                        val docs =
                            action.evidence
                                .mapNotNull { it.source }
                                .filter { !it.code() }
                                .sumOf { it.bytes() }
                        Label(
                            tr("First request", "Первый запрос") +
                                " · " +
                                cost.bytes() +
                                tr(" bytes", " байт") +
                                " · ≈" +
                                cost.input() +
                                " / " +
                                cost.window() +
                                tr(" tokens", " токенов")
                        )
                        Note(
                            tr("Output budget ≈", "На ответ ≈") +
                                cost.output() +
                                tr(" · Reserve ", " · Запас ") +
                                cost.reserve() +
                                tr(" · Code ", " · Код ") +
                                code +
                                tr(" B · Other ", " Б · Остальное ") +
                                docs +
                                tr(" B · Price unknown", " Б · Цена неизвестна")
                        )
                        Note(
                            (if (s.cli) tr("CLI launches", "Запуски CLI")
                            else tr("HTTP sends", "Отправки HTTP")) +
                                " ≤ " +
                                (if (plan.strict()) 1
                                else if (plan.tools()) plan.limit()
                                else minOf(plan.limit(), if (choice.json) 2 else 1)) +
                                " · " +
                                (if (plan.tools())
                                    tr("Read selected IDs on request", "Чтение по выбранным ID")
                                else tr("Include data immediately", "Данные сразу в запросе"))
                        )
                        if (editable) {
                            if (action.partial)
                                Tick(
                                    confirmed,
                                    tr(
                                        "Allow a partial answer using only the available parts",
                                        "Разрешаю частичный ответ по доступным фрагментам",
                                    ),
                                ) {
                                    confirmed = it
                                }
                            if (action.pictures)
                                Tick(
                                    pictures,
                                    tr(
                                        "Share the shown images and metadata. I checked for secrets.",
                                        "Передать изображения с метаданными. Я проверил их на секреты.",
                                    ),
                                ) {
                                    pictures = it
                                }
                            if (s.cli)
                                Tick(
                                    cli,
                                    tr(
                                        "Allow Codex CLI to run. Internal requests are unknown.",
                                        "Разрешаю запуск Codex CLI. Число внутренних запросов неизвестно.",
                                    ),
                                ) {
                                    cli = it
                                }
                        }
                    }
                }
                if (action.progress.isNotEmpty()) Note(action.progress, color = c.accent)
                if (choice == s.choice && action.problem.isNotEmpty())
                    Label(action.problem, color = c.warn)
                if (action.started && plan != null) {
                    val b = plan.budget()
                    Note(
                        "HTTP " +
                            b.httpAttempts() +
                            " · CLI " +
                            b.launches() +
                            tr(" · Steps ", " · Шаги ") +
                            plan.steps() +
                            tr(" · Tokens ", " · Токены ") +
                            (plan.tokens()?.toString() ?: "—") +
                            (if (plan.partialUsage()) tr(" (partial)", " (частично)") else "")
                    )
                    if (plan.adapted())
                        Note(
                            tr(
                                "Read refused. Retried with approved text.",
                                "Read отклонён. Повтор с согласованным текстом.",
                            )
                        )
                    if (plan.corrected())
                        Note(
                            tr(
                                "One format correction requested.",
                                "Запрошено одно исправление формата.",
                            )
                        )
                }
                if (action.busy) Action(tr("Stop", "Остановить"), Look.MAIN) { action.stop() }
                else if (!action.started)
                    WrapRow {
                        Action(
                            tr("Preview locally", "Предпросмотр на компьютере"),
                            if (preview) Look.OUTLINE else Look.MAIN,
                        ) {
                            action.open(choice)
                            action.prepare()
                        }
                        if (preview)
                            Action(
                                tr("Confirm and send", "Подтвердить и отправить"),
                                Look.MAIN,
                                enabled = !blocked && s.current(),
                            ) {
                                action.send(confirmed, pictures, cli)
                            }
                    }
            }
        }
    }
}

@Composable
private fun Source(
    name: String,
    item: AnalysisItem?,
    range: String,
    editable: Boolean,
    index: Int,
    submitted: Boolean,
    acknowledged: Boolean,
    change: (String) -> Unit,
) {
    val data = item?.source
    var expanded by remember(name) { mutableStateOf(false) }
    var shown by remember(data) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(9))
            .border(1.dp, c.line, round(9))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(
                (if (data == null) "" else "S" + (index + 1) + " · ") + name,
                Modifier.weight(1f),
                weight = FontWeight.Medium,
                lines = 2,
            )
            if (editable)
                Action(tr("Choose range", "Выбрать диапазон"), Look.SOFT, small = true) {
                    expanded = !expanded
                }
        }
        if (expanded && editable)
            Field(
                range,
                change,
                Modifier.fillMaxWidth(),
                tr("Lines 2-12 or a PDF page", "Строки 2-12 или номер страницы PDF"),
            )
        else if (range.isNotBlank()) Note(range)
        if (item != null && data == null) Note(item.error, color = c.warn)
        if (data != null) {
            Note(
                data.mode().title() +
                    " · " +
                    data.reason() +
                    " · " +
                    data.address() +
                    " · " +
                    data.bytes() +
                    tr(" bytes", " байт")
            )
            if (data.partial())
                Note(
                    tr("Only part of the content is available", "Доступна только часть данных"),
                    color = c.warn,
                )
            Note(
                tr("Read locally", "Прочитано локально") +
                    " · " +
                    (if (submitted) tr("Transmission attempted", "Попытка передачи")
                    else tr("Not sent", "Не отправлено")) +
                    " · " +
                    (if (acknowledged) tr("Reply received", "Ответ получен")
                    else tr("No receipt", "Нет подтверждения")) +
                    tr(" · Answer coverage unknown", " · Охват ответа неизвестен")
            )
            if (data.image()) {
                val picture = remember(data) { data.picture().toComposeImageBitmap() }
                Image(picture, name, Modifier.fillMaxWidth().heightIn(max = 210.dp))
            } else {
                Action(
                    if (shown) tr("Hide", "Скрыть") else tr("Show source", "Показать источник"),
                    Look.QUIET,
                    small = true,
                ) {
                    shown = !shown
                }
                if (shown) SourceText(data.preview())
            }
        }
    }
}

@Composable
private fun Result(action: AttachmentAnalysis, saving: Boolean) {
    var summary by remember(action.result) { mutableStateOf(action.result) }
    Label(
        tr("Review the answer before saving", "Проверьте ответ перед сохранением"),
        weight = FontWeight.SemiBold,
    )
    Note(
        tr(
            "The chat keeps the question, sources and status. Check quotes before saving your summary.",
            "В чате останутся вопрос, ссылки на источники и статус. Проверьте цитаты перед сохранением итога.",
        )
    )
    if (action.plan?.checked()?.kind() == yuphy.engine.agent.CheckedAnswer.Kind.NONE) {
        Note(action.result)
        return
    }
    Field(summary, { summary = it }, Modifier.fillMaxWidth(), lines = 7)
    Action(
        if (saving) tr("Saving…", "Сохраняю…")
        else tr("Save summary in chat", "Сохранить итог в чате"),
        Look.MAIN,
        enabled = summary.isNotBlank() && !saving,
    ) {
        action.keep(summary)
    }
}

@Composable
internal fun SourceText(text: String) {
    var page by remember(text) { mutableStateOf(0) }
    val pages = (text.length + 3999) / 4000
    fun edge(index: Int): Int {
        val at = minOf(index * 4000, text.length)
        return if (at > 0 && at < text.length && text[at].isLowSurrogate()) at - 1 else at
    }
    if (pages > 1)
        WrapRow {
            Action("‹", small = true, enabled = page > 0) { page-- }
            Note(
                tr("Preview page ", "Страница просмотра ") +
                    (page + 1) +
                    " / " +
                    pages +
                    tr(" · All pages selected", " · Выбраны все страницы")
            )
            Action("›", small = true, enabled = page + 1 < pages) { page++ }
        }
    key(page) {
        SelectionContainer {
            Label(
                text.substring(edge(page), edge(page + 1)),
                Modifier.heightIn(max = 145.dp).verticalScroll(rememberScrollState()),
            )
        }
    }
}
