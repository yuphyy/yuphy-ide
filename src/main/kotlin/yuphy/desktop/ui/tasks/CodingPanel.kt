// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.chat.TaskFailure
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy
import yuphy.engine.llm.LlmException
import yuphy.engine.llm.MaterialRoute.Mode

@Composable
internal fun CodingPanel(editor: SpecEditor, version: Revision) =
    key(version) {
        val task = version.task
        val spec = version.outline.spec
        val board = editor.board
        val settings = editor.runSettings
        var criterion by remember { mutableStateOf(spec.criteria.firstOrNull() ?: Criterion()) }
        var choice by remember { mutableStateOf(CodingChoice()) }
        var agent by remember { mutableStateOf<ProfileFile?>(null) }
        val initial =
            remember(criterion) {
                CodeScope.suggest(
                    criterion.expected +
                        " " +
                        criterion.given +
                        " " +
                        criterion.action +
                        " " +
                        spec.goal
                )
            }
        var symbol by remember(criterion) { mutableStateOf(initial.symbol) }
        var path by remember(criterion) { mutableStateOf(initial.path) }
        var lines by
            remember(criterion) {
                mutableStateOf(if (initial.first == 0) "" else "${initial.first}-${initial.last}")
            }
        val from = if (lines.isBlank()) 0 else lines.substringBefore('-').toIntOrNull() ?: -1
        val to = if ('-' in lines) lines.substringAfter('-').toIntOrNull() ?: -1 else from
        val scope = CodeScope(symbol.trim(), path.trim().replace('\\', '/'), from, to)
        val request =
            CodeRequest(
                version,
                criterion.id,
                scope,
                choice,
                settings.recipients(),
                settings.access,
                settings.options,
                agent,
                board.dependencies.plans[task.id]?.assignmentStamp,
                board.development.learning,
            )
        Card(c.line) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AgentBadge(task.title, Suit.PILOT.classic, Pose.WATCH, true)
                Column(Modifier.weight(1f)) {
                    Label(
                        tr("Plan before sending", "План до отправки") + " · v" + version.number,
                        color = c.accent,
                    )
                    Note(
                        tr(
                            "Building the plan is local. Sending a request and applying an edit each need your confirmation.",
                            "План строится локально. Отправка запроса и запись правки требуют отдельных подтверждений.",
                        )
                    )
                }
            }
            WrapRow {
                Dropdown(
                    tr("Criterion", "Критерий") + " · " + criterion.id,
                    {
                        spec.criteria.map { item ->
                            Choice(item.id, item.expected.take(100), item == criterion) {
                                criterion = item
                            }
                        }
                    },
                )
                Dropdown(
                    tr("Strategy", "Стратегия") + " · " + choice.mode.codeTitle(),
                    {
                        Mode.entries.map { mode ->
                            Choice(mode.codeTitle(), chosen = mode == choice.mode) {
                                choice = choice.copy(mode = mode)
                            }
                        }
                    },
                )
                Dropdown(
                    tr("Control", "Самостоятельность") + " · " + choice.control.title(),
                    {
                        Control.entries.map { level ->
                            Choice(level.title(), chosen = level == choice.control) {
                                choice = choice.copy(control = level)
                            }
                        }
                    },
                )
            }
            Label(criterion.expected)
            Note(
                tr(
                    "Symbol or signature · relative path · lines",
                    "Символ или сигнатура · путь от корня · строки",
                )
            )
            WrapRow {
                Field(
                    symbol,
                    { symbol = it.take(120) },
                    Modifier.width(196.dp),
                    hint = "normalize(int)",
                    code = true,
                )
                Field(
                    path,
                    { path = it.take(512) },
                    Modifier.width(214.dp),
                    hint = "src/PageSize.java",
                    code = true,
                )
                Field(
                    lines,
                    { lines = it.take(22) },
                    Modifier.width(86.dp),
                    hint = "3-5",
                    code = true,
                )
                val tab = board.live(task)?.editor?.current as? Tab.OpenFile
                if (tab != null)
                    Action(tr("Current line", "Текущая строка"), small = true) {
                        path = task.dir.relativize(tab.file).joinToString("/")
                        lines =
                            (tab.draft?.let { draft ->
                                    1 +
                                        draft.text.take(draft.caret.coerceAtLeast(0)).count {
                                            it == '\n'
                                        }
                                } ?: tab.line.coerceAtLeast(1))
                                .toString()
                        symbol = ""
                    }
            }
            WrapRow {
                Tick(choice.readOnly, tr("Question only", "Только вопрос")) {
                    choice = choice.copy(readOnly = it)
                }
                Tick(choice.tools, tr("Tools confirmed", "Поддержка Tools подтверждена")) {
                    choice = choice.copy(tools = it)
                }
                Tick(choice.diagram, tr("Diagram required", "Нужна схема")) {
                    choice = choice.copy(diagram = it)
                }
            }
            ProfilePane(editor.app, task.origin, agent) { agent = it }
            val blocker =
                when {
                    version.outline.team.ifEmpty { settings.team } != "alone" ->
                        tr(
                            "Select a single worker in Skills.",
                            "Выберите одного исполнителя в навыках.",
                        )
                    version.outline.worker.ifEmpty { settings.worker }.isBlank() ->
                        tr("Choose a model in Skills.", "Выберите модель в навыках.")
                    editor.busy || board.busy -> finishFirst
                    !scope.valid ->
                        tr(
                            "Enter a symbol or the exact file and lines.",
                            "Введите символ или точный путь и строки.",
                        )
                    else -> settings.issue(version.outline)
                }
            val latestEdit = remember(editor, version) { mutableStateOf<EditReport?>(null) }
            key(request, editor.draft, editor.app.settings, blocker) {
                PlanActions(editor, request, blocker, latestEdit) { target ->
                    path = target.file
                    lines = target.line.toString()
                }
            }
        }
    }

@Composable
private fun PlanActions(
    editor: SpecEditor,
    request: CodeRequest,
    blocker: String?,
    latestEdit: MutableState<EditReport?>,
    choose: (CodeEvidence) -> Unit,
) {
    val desk = editor.board.development
    val task = request.version.task
    var result by remember { mutableStateOf<CodingPreview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var edits by remember { mutableStateOf(EditDesk(editor, request, latestEdit)) }
    DisposableEffect(edits) {
        val current = edits
        onDispose { current.stop() }
    }
    DisposableEffect(Unit) { onDispose { desk.stopPreview(task) } }
    fun inspect(bookmark: CodingPreview? = null) {
        latestEdit.value = null
        edits = EditDesk(editor, request, latestEdit)
        busy = true
        saved = false
        result = null
        message = ""
        desk.inspect(editor, request, bookmark) { outcome ->
            busy = false
            outcome
                .onSuccess {
                    result = it
                    saved = bookmark != null
                }
                .onFailure {
                    message =
                        if (it is IllegalStateException || it is TaskFailure || it is LlmException)
                            Secrecy.mask(it.message ?: changedSpec)
                        else changedSpec
                }
        }
    }
    if (blocker != null) Note(blocker, color = c.warn)
    if (busy)
        WrapRow {
            Note(tr("Checking versions and finding references…", "Проверяем версии и ищем ссылки…"))
            Action(tr("Stop", "Остановить")) {
                desk.stopPreview(task)
                busy = false
                message = tr("Stopped. Nothing sent.", "Остановлено. Ничего не отправлено.")
            }
        }
    else
        Action(
            tr("Build local plan", "Составить план"),
            Look.MAIN,
            enabled = blocker == null && !edits.busy && !edits.repairing,
        ) {
            inspect()
        }
    if (message.isNotEmpty()) Note(message, color = c.warn)
    result?.let { plan ->
        if (edits.offer != null || edits.finished) {
            EditPanel(editor, edits, plan)
            return@let
        }
        PlanSummary(request, plan, choose)
        RepairSample(request, plan)
        if (saved)
            Note(
                tr(
                    "Bookmark saved. Recheck after reopening.",
                    "Отметка сохранена. После открытия проверьте план заново.",
                ),
                color = c.accent,
            )
        else if (plan.ready && !edits.busy)
            Action(tr("Recheck and save fingerprint", "Сверить и сохранить отпечаток"), Look.SOFT) {
                inspect(plan)
            }
        if (plan.ready && !plan.route.reading && !busy) EditPanel(editor, edits, plan)
    }
    if (!busy) {
        EditHistory(editor, edits, task)
        key(edits) { WorkingPanel(editor, request, edits) }
    }
}

@Composable
internal fun PlanSummary(
    request: CodeRequest,
    plan: CodingPreview,
    choose: (CodeEvidence) -> Unit,
) {
    val route = plan.route
    val budget = plan.budget
    val context = plan.context
    val receipt = plan.receipt
    Divider()
    Label(
        plan.gap ?: tr("Plan assembled · nothing sent", "План составлен · ничего не отправлено"),
        color = if (plan.ready) c.accent else c.warn,
    )
    Label(plan.recipient + " · " + request.version.task.branch + " · " + receipt.head.take(9))
    Note(
        plan.profile.identity().protocol().name +
            listOf(plan.profile.identity().effort(), request.access.name)
                .filter { it.isNotBlank() }
                .joinToString(" · ", prefix = " · ")
    )
    Label(route.mode.codeTitle() + " · " + route.control.title())
    Note(route.reason + " · " + tr("Call limit", "Лимит обращений") + " " + route.limit)
    Note(
        if (route.reading)
            tr("Read only. Explain the selected code.", "Только чтение. Объяснить выбранный код.")
        else
            tr(
                "Propose a change for the selected criterion. Check the diff before applying.",
                "Предложить правку по критерию. Перед применением сверить изменения.",
            )
    )
    Note(
        "Tools · " +
            route.tools.joinToString().ifEmpty { "—" } +
            " · " +
            (if (route.edit) tr("Edit needs confirmation", "Правки с подтверждением")
            else tr("No edits", "Правки запрещены")) +
            " · " +
            (if (route.terminal) tr("Tests need confirmation", "Тесты с подтверждением")
            else tr("No commands", "Команды запрещены"))
    )
    val spec = request.version.outline.spec
    Label(plan.criterion.id + " · " + spec.goal)
    if (spec.limits.isNotBlank()) Note(spec.limits)
    if (plan.materials.isNotEmpty())
        Note(
            tr(
                "Worker inputs · approved text only",
                "Материалы исполнителя · только утверждённый текст",
            ) + " · " + plan.materials.joinToString { it.name }
        )
    request.agent?.let {
        Note(it.key.label() + " · " + it.profile.role + " · " + it.version.take(10))
    }
    Note(
        tr("Estimated data", "Оценка данных") +
            " · ≈ " +
            budget.estimated +
            " / " +
            budget.available +
            " " +
            tr("tokens", "токенов") +
            " · " +
            budget.bytes +
            " B · " +
            tr("Reply reserve", "Резерв ответа") +
            " " +
            budget.reply
    )
    Note(
        tr("Excluded files or blocks", "Исключено файлов или блоков") +
            " " +
            context.skipped +
            " · " +
            tr("Outside selection or budget", "Вне выбора или бюджета") +
            " " +
            budget.excluded
    )
    plan.previous?.let {
        Note(
            (if (it.digest == receipt.digest)
                tr("Matches saved plan", "Совпадает с сохранённым планом")
            else tr("Saved plan is stale", "Сохранённый план устарел")) + " · " + it.time
        )
    }
    Note(
        tr("Step", "Шаг") +
            " " +
            receipt.id.take(8) +
            " · " +
            tr(
                "Calls, writes, test commands and cost",
                "Обращения, записи, проверочные команды и расходы",
            ) +
            " · 0"
    )
    if (context.candidates.isNotEmpty()) {
        Dropdown(
            tr("Possible definitions", "Возможные определения") + " · " + context.candidates.size,
            {
                context.candidates.take(100).map { item ->
                    Choice(
                        item.address,
                        item.text.take(180) + " · " + item.version.take(9),
                        item == context.target,
                    ) {
                        choose(item)
                    }
                }
            },
        )
        if (context.candidates.size > 100)
            Note(
                tr(
                    "Showing the first 100. Narrow the selection.",
                    "Показаны первые 100. Сузьте выборку.",
                )
            )
    }
    if (context.target != null)
        Label(context.target.address + " · " + context.target.version.take(10), color = c.accent)
    var page by remember(plan) { mutableIntStateOf(0) }
    val rows = budget.included
    for (item in rows.drop(page * 5).take(5)) {
        Note(item.kind.title() + " · " + item.address + " · " + item.version.take(9))
        if (item.text.length > 240)
            Field(item.text, {}, Modifier.fillMaxWidth(), lines = 3, code = true)
        else Label(item.text.trim())
    }
    if (rows.size > 5)
        WrapRow {
            Action("←", enabled = page > 0, small = true) { page-- }
            Note("${page+1} / ${(rows.size+4)/5}")
            Action("→", enabled = (page + 1) * 5 < rows.size, small = true) { page++ }
        }
}
