// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                            if (
                                w.draft.files.any {
                                    yuphy.engine.material.TableRead.supported(it.name)
                                }
                            )
                                tr(
                                    "You can calculate locally. To ask a model, type a question in chat first.",
                                    "Посчитать можно без модели. Для отправки модели напишите вопрос в чате.",
                                )
                            else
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
                        val table = yuphy.engine.material.TableRead.supported(file.name)
                        if (table && editable) {
                            TableFields(
                                file.shown,
                                file.name,
                                choice.tables[index]
                                    ?: yuphy.desktop.application.project.TableChoice(),
                                action.localResult
                                    ?.takeIf {
                                        choice == s.choice && it.first == index && s.current()
                                    }
                                    ?.second,
                                { value ->
                                    choice = choice.copy(tables = choice.tables + (index to value))
                                },
                                {
                                    action.open(choice)
                                    action.prepare(index)
                                },
                            )
                        }
                        if (!table || !editable || item?.source != null)
                            AnalysisSourceCard(
                                file.shown,
                                item,
                                choice.ranges[index].orEmpty(),
                                editable && !table,
                                number,
                                plan?.submitted(number) == true,
                                plan?.acknowledged(number) == true,
                                action,
                                office =
                                    if (yuphy.engine.material.OfficeRead.supported(file.name))
                                        file.name.substringAfterLast('.').lowercase()
                                    else "",
                                pdf =
                                    file.name.endsWith(".pdf", true) &&
                                        file.from == 0 &&
                                        file.to == 0,
                                imagePage = choice.imagePages[index].orEmpty(),
                                changeImage = { value ->
                                    choice =
                                        choice.copy(
                                            imagePages = choice.imagePages + (index to value)
                                        )
                                },
                            ) { value ->
                                choice = choice.copy(ranges = choice.ranges + (index to value))
                            }
                        if (item?.source != null) number++
                    }
                    var source = 0
                    if (action.result.isNotBlank())
                        action.evidence.forEach { item ->
                            AnalysisSourceCard(
                                item.name,
                                item,
                                "",
                                false,
                                source,
                                plan?.submitted(source) == true,
                                plan?.acknowledged(source) == true,
                                action,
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
                                    if (action.originals)
                                        tr(
                                            "Share whole PDFs and any images, including metadata and embedded files. I checked for secrets.",
                                            "Передать PDF целиком и выбранные изображения, включая метаданные и встроенные файлы. Я проверил их на секреты.",
                                        )
                                    else if (
                                        action.evidence.none {
                                            it.source?.image() == true && !it.source.office()
                                        }
                                    )
                                        tr(
                                            "Share the shown Office pictures, including cropped areas. I checked for secrets.",
                                            "Передать показанные рисунки Office, включая обрезанные края. Я проверил их на секреты.",
                                        )
                                    else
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
                    Label(action.problem, color = c.warn, lines = 3)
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
