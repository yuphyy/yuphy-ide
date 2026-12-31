// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.Recipients
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.Audience
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun PlanEditor(app: App, form: PlanForm) =
    key(form) {
        val board = app.tasks
        val plan = form.original
        val title = form.task?.let(board::name) ?: plan?.title
        Label(
            title ?: tr("Plan a task", "Запланировать задачу"),
            size = 17.sp,
            weight = FontWeight.SemiBold,
        )
        when (form.page) {
            PlanPage.SCHEDULE -> Schedule(board, form)
            PlanPage.ROLES -> Roles(app, plan?.staffing)
            PlanPage.BIND -> Bind(board, checkNotNull(plan))
        }
    }

@Composable
private fun Schedule(board: TaskBoard, form: PlanForm) {
    val data = form.original
    val local = form.task == null
    var title by remember { mutableStateOf(data?.title.orEmpty()) }
    var goal by remember { mutableStateOf(data?.goal.orEmpty()) }
    var priority by remember { mutableStateOf(data?.priority ?: PlanPriority.NORMAL) }
    var deadline by remember { mutableStateOf(data?.deadline.orEmpty()) }
    if (local) {
        Note(
            tr(
                "Save a goal now. Assign roles, link tasks and prepare the specification later.",
                "Сохраните цель. Назначить исполнителя, добавить связи и подготовить ТЗ можно позже.",
            )
        )
        Property(tr("Title", "Название"), title) { title = it.take(120) }
        Property(tr("Goal", "Цель"), goal, 3) { goal = it.take(4000) }
    }
    Card(c.line) {
        Label(tr("Priority", "Приоритет"), weight = FontWeight.SemiBold)
        WrapRow {
            for (level in PlanPriority.entries) Action(
                level.label(),
                if (priority == level) Look.SOFT else Look.QUIET,
                small = true,
            ) {
                priority = level
            }
        }
        Property(
            tr("Due date · optional · YYYY-MM-DD", "Срок · необязательно · ГГГГ-ММ-ДД"),
            deadline,
        ) {
            deadline = it
        }
    }
    Note(
        tr(
            "Only the plan changes. No model calls, commands or changes to approved requirements.",
            "Изменится только план. Без вызова модели, выполнения команд и правок утверждённого ТЗ.",
        )
    )
    Action(
        tr("Save plan", "Сохранить план"),
        Look.MAIN,
        enabled = !board.busy && (!local || title.isNotBlank() && goal.isNotBlank()),
    ) {
        board.planning.schedule(title, goal, priority, deadline)
    }
}

@Composable
private fun Roles(app: App, before: Staffing?) {
    val board = app.tasks
    val original = before?.recipients ?: Recipients()
    var worker by remember { mutableStateOf(original.worker) }
    var reviewer by remember { mutableStateOf(original.reviewer) }
    var team by remember { mutableStateOf(original.team) }
    val models = app.settings.reviewersForTrial()
    val workers = mapOf("" to tr("Choose later", "Выбрать позже")) + models.workers(worker)
    val teams =
        mapOf("alone" to tr("Solo", "Без команды")) +
            app.settings
                .teams()
                .filter { app.settings.team }
                .associate { "team-" + it.id to it.title }
    val reviewers =
        mapOf("" to tr("Select at review", "Выбрать при ревью")) +
            models.forMenu(reviewer).associate { it.key to it.label }
    Note(
        tr(
            "Applies to the next confirmed run. No materials are shared. Automatic review stays optional.",
            "Для следующего подтверждённого запуска. Материалы не отправятся. Автоматическое ревью включается отдельно.",
        )
    )
    if (models.isEmpty())
        Note(
            tr(
                "You can plan now and connect a model later in Settings.",
                "План доступен сейчас. Модель можно подключить позже в настройках.",
            )
        )
    Card(c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentBadge(Audience.WORK.label(), Suit.PILOT.classic)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Label(Audience.WORK.label(), weight = FontWeight.SemiBold)
                ChooseRole(workers, worker) { worker = it }
                ChooseRole(teams, team) { team = it }
            }
        }
        Divider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentBadge(Audience.REVIEW.label(), Suit.INSPECTOR.classic)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Label(Audience.REVIEW.label(), weight = FontWeight.SemiBold)
                ChooseRole(reviewers, reviewer) { reviewer = it }
            }
        }
    }
    val selection = Recipients(worker, reviewer, team)
    val valid = runCatching { app.settings.staffing(selection) }
    valid.exceptionOrNull()?.let { Note(it.message ?: assignmentChanged, color = c.warn) }
    WrapRow {
        Action(
            tr("Save assignment", "Сохранить назначение"),
            Look.MAIN,
            enabled = selection != Recipients() && valid.isSuccess && !board.busy,
        ) {
            board.planning.assign(selection.takeUnless { it == Recipients() })
        }
        if (before != null)
            Action(tr("Clear assignment", "Снять назначение"), enabled = !board.busy) {
                board.planning.assign(null)
            }
    }
}

@Composable
private fun ChooseRole(options: Map<String, String>, key: String, pick: (String) -> Unit) {
    val counts = options.values.groupingBy { it }.eachCount()
    fun caption(id: String): String {
        val name = options[id] ?: return tr("Unavailable", "Недоступно")
        return if (counts[name] == 1) name else "$name · $id"
    }
    SelectSpec(caption(key), options.keys.toList(), ::caption, key, pick)
}

@Composable
private fun Bind(board: TaskBoard, plan: TaskPlan) {
    var ref by remember { mutableStateOf(board.base) }
    var branch by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("") }
    Note(plan.goal)
    Note(board.repository.toString())
    Property(tr("Base branch or commit", "Ветка или коммит основы"), ref) { ref = it }
    Property(tr("New branch · optional", "Новая ветка · необязательно"), branch) { branch = it }
    Property(
        tr("Planned paths · one per line", "Планируемые пути · по одному на строку"),
        scope,
        2,
    ) {
        scope = it
    }
    Note(
        tr(
            "Create a separate Git worktree. The task ID, links and draft stay with this task. Review the specification before launching.",
            "Создастся отдельная рабочая папка Git. ID задачи, связи и черновик сохранятся. Перед запуском проверьте ТЗ.",
        )
    )
    Action(
        tr("Create workspace and link", "Создать папку и привязать"),
        Look.MAIN,
        enabled = board.canStart && ref.isNotBlank(),
    ) {
        board.planning.bind(ref, branch, scope, true)
    }
}
