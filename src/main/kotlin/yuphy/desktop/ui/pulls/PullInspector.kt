// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*

@Composable
internal fun PullInspector(view: PullView, d: PullDetails, compact: Boolean) {
    view.app.live()
    val p = d.pull
    val r = p.revision
    val center = view.center
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (compact)
                    IconButton(Icons.left, tr("All requests", "К списку")) { view.list = true }
                Badge(p.state.label(), p.state.tone())
                Label(
                    "#" + r.number + "   ·   @" + p.author,
                    Modifier.weight(1f),
                    color = c.mute,
                    lines = 1,
                )
                Label("+${p.additions}", color = c.ok, weight = FontWeight.SemiBold)
                Label("−${p.deletions}", color = c.bad, weight = FontWeight.SemiBold)
                Action("GitHub ↗", Look.RAISED, small = true) { view.browse(r.url) }
            }
            Label(p.title, size = 20.sp, weight = FontWeight.SemiBold, lines = 2)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                Icons.branch.Draw(c.accent)
                Label((if (r.repo != r.source) "${r.source}:" else "") + r.branch, color = c.accent)
                Label("→", color = c.mute)
                Label(r.target, weight = FontWeight.SemiBold)
                Label(" ·  " + r.head.take(8), style = mono(c.mute))
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (section in Section.entries) {
                val count =
                    when (section) {
                        Section.CHANGES -> "  " + p.files
                        Section.CHECKS -> "  " + p.checks.size
                        else -> ""
                    }
                Action(
                    section.label() + count,
                    if (section == view.section) Look.SOFT else Look.QUIET,
                    small = true,
                ) {
                    view.section = section
                }
            }
        }
        Divider()
        key(view.section) {
            if (view.section == Section.CHANGES) PullChanges(view, p)
            else
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (d.partial || !p.checksComplete)
                        Note(
                            tr(
                                "Some data is missing. See the full history on GitHub.",
                                "Показаны не все данные. Полная история доступна на GitHub.",
                            ),
                            color = c.warn,
                        )
                    when (view.section) {
                        Section.SUMMARY -> {
                            Progress(view, p)
                            TaskContext(view, p)
                            Card(c.line) {
                                Heading(tr("Description", "Описание"))
                                SelectionContainer {
                                    Label(d.body.ifBlank { tr("No description.", "Нет описания.") })
                                }
                            }
                        }
                        Section.COMMITS -> {
                            Heading(tr("Commits", "Коммиты") + " · " + d.commits.size)
                            for (commit in d.commits) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icons.commit.Draw(c.accent)
                                    Label(commit)
                                }
                                Divider()
                            }
                        }
                        Section.CHECKS -> Checks(view, p)
                        Section.COMMENTS -> Discussion(view, d)
                        Section.MERGE -> Acceptance(view, p)
                        else -> Unit
                    }
                }
        }
    }
}

@Composable
internal fun Heading(title: String) = Label(title, weight = FontWeight.SemiBold, size = 15.sp)

private fun reviewText(p: PullRequest) =
    when (p.review) {
        "OUTDATED" -> tr("Outdated", "Устарело")
        "APPROVED" -> tr("Approved", "Одобрен")
        "CHANGES_REQUESTED" -> tr("Changes", "Доработка")
        "REVIEW_REQUIRED" -> tr("Required", "Ожидается")
        else -> tr("No decision", "Нет решения")
    }

@Composable
internal fun Progress(view: PullView, p: PullRequest) {
    val merged = p.state == PullState.MERGED
    val ready = p.blocker == null
    val done = p.checks.count { it.state == CheckState.PASSED }
    val active = p.checks.count { it.state != CheckState.SKIPPED || it.required != false }
    val stages =
        listOf(
            Stage(
                tr("Changes", "Изменения"),
                tr("Files", "Файлы") + " · " + p.files,
                c.accent,
                Section.CHANGES,
            ),
            Stage(
                "CI",
                if (active == 0) p.ci.label() else "$done / $active",
                p.ci.tone(),
                Section.CHECKS,
            ),
            Stage(
                tr("Review", "Ревью"),
                reviewText(p),
                when (p.review) {
                    "APPROVED" -> c.ok
                    "" -> c.mute
                    else -> c.warn
                },
                Section.COMMENTS,
            ),
            Stage(
                tr("Merge", "Слияние"),
                if (ready) tr("Ready", "Готово") else p.state.label(),
                if (merged) c.keyword else if (ready) c.ok else c.mute,
                Section.MERGE,
            ),
        )
    Card(c.line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(tr("Progress", "Ход работы"))
            Spacer(Modifier.weight(1f))
            val tone =
                when {
                    merged -> c.keyword
                    ready -> c.ok
                    p.state == PullState.CLOSED -> c.mute
                    else -> c.warn
                }
            Label(
                p.blocker ?: tr("Ready to merge", "Можно объединить"),
                Modifier.weight(3f),
                color = tone,
                lines = 2,
                weight = FontWeight.Medium,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            val line = c.line
            for ((i, stage) in stages.withIndex()) {
                Column(
                    Modifier.weight(1f)
                        .press(round(6), Color.Transparent, c.raise) {
                            view.section = stage.section
                        }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Canvas(Modifier.height(24.dp).fillMaxWidth()) {
                        val left = Offset(0f, center.y)
                        val right = Offset(size.width, center.y)
                        val gap = Offset(8.dp.toPx(), 0f)
                        if (i != 0) drawLine(line, left, center - gap, 2.dp.toPx())
                        if (i != stages.lastIndex) drawLine(line, center + gap, right, 2.dp.toPx())
                        drawCircle(stage.tone.copy(alpha = .15f), 11.dp.toPx())
                        drawCircle(stage.tone, 6.dp.toPx(), style = Stroke(2.dp.toPx()))
                        drawCircle(stage.tone, 2.dp.toPx())
                    }
                    Label(stage.title, weight = FontWeight.Medium, lines = 1)
                    Label(stage.value, color = stage.tone, size = 12.sp, lines = 1)
                }
            }
        }
    }
}

private data class Stage(
    val title: String,
    val value: String,
    val tone: Color,
    val section: Section,
)

@Composable
private fun Checks(view: PullView, p: PullRequest) {
    Progress(view, p)
    Heading("GitHub CI · " + p.ci.label())
    if (p.checks.isEmpty())
        Note(tr("No check results for this commit.", "Для этого коммита нет результатов проверок."))
    for (check in p.checks) {
        Row(
            Modifier.fillMaxWidth().background(c.raise, round(9)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(check.state.tone())
            Label(check.name, Modifier.weight(1f))
            if (check.required == false && check.state == CheckState.SKIPPED)
                Note(tr("Optional", "Необязательно"))
            if (check.required == true) Note(tr("Required", "Обязательно"))
            Note(check.duration)
            Badge(check.state.label(), check.state.tone())
            if (check.link.isNotEmpty())
                Action("↗", Look.QUIET, small = true) { view.browse(check.link) }
        }
    }
    TaskContext(view, p)
}

@Composable
private fun TaskContext(view: PullView, p: PullRequest) {
    view.app.live()
    val center = view.center
    val snapshot = center.snapshot ?: return
    val link = snapshot.link(p)
    val job = snapshot.job(p)
    val matches = snapshot.jobs.filter { it.available && it.job.branch == p.revision.branch }
    if (link == null && matches.isEmpty()) return
    Card(c.line) {
        Heading(tr("Agent task", "Задача агента"))
        if (link != null) {
            Label(link.title + "  ·  " + link.agent.ifBlank { tr("Local", "Локально") })
            Note("ID " + link.task + "  ·  " + link.base.take(8) + "\n" + link.path)
            if (link.revision != p.revision)
                Label(
                    tr(
                        "Revision changed. Recheck the local results and review.",
                        "Версия изменилась. Проверьте локальные результаты и ревью заново.",
                    ),
                    color = c.warn,
                )
            if (job == null) Note(tr("Task folder unavailable.", "Папка задачи недоступна."))
            else {
                if (job.exits.isNotEmpty())
                    Note(
                        tr("Chat history only, not CI", "История команд в чате, отдельно от CI") +
                            " · " +
                            job.exits.joinToString()
                    )
                if (snapshot.jobs.size > 1) TaskBranches(view, snapshot, job)
                WrapRow {
                    Action(tr("Open chat", "Открыть чат"), Look.SOFT, small = true) {
                        openTask(view, job)
                    }
                    Action(tr("Task folder", "Папка задачи"), small = true) {
                        view.app.services.system.open(job.job.dir)?.let(view.workspace.scope::flash)
                    }
                }
            }
        }
        if (link?.revision != p.revision)
            for (item in matches) Action(
                tr("Verify and link", "Проверить и связать") + " · " + item.job.title,
                enabled = center.available,
                small = true,
            ) {
                center.link(item, p)
            }
    }
}

@Composable
private fun TaskBranches(view: PullView, snapshot: PullSnapshot, item: PullJob) {
    val task = item.job
    val report = snapshot.overlaps
    Label(
        tr("Path overlaps", "Пересечения путей") + " · " + report.status(task).label(),
        color = c.accent,
    )
    for (pair in report.matches(task)) {
        val other = pair.other(task)
        val linked = snapshot.links.firstOrNull { it.belongsTo(other) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icons.overlap.Draw(c.warn)
            Column(Modifier.weight(1f)) {
                Label(task.branch + "  ↔  " + other.branch)
                if (pair.actual.isNotEmpty())
                    Note(tr("Changed", "Изменено") + " · " + pair.actual.joinToString())
                if (pair.planned.isNotEmpty())
                    Note(tr("Planned", "Запланировано") + " · " + pair.planned.joinToString())
            }
            if (linked != null && linked.revision.repo == view.center.remote?.repo)
                Action("#" + linked.revision.number, small = true) {
                    view.open(linked.revision.number)
                }
        }
    }
}

internal fun openTask(view: PullView, job: PullJob, text: String? = null) {
    view.app.tasks.open(job.job) { workspace ->
        if (workspace.editor.visible && workspace.editor.current is Tab.Pulls)
            workspace.editor.toggle()
        if (text != null) {
            if (workspace.draft.text.isBlank() && workspace.draft.files.isEmpty())
                workspace.draft.replace(text)
            else
                workspace.scope.flash(
                    tr("The existing draft was kept.", "Сохранён прежний черновик.")
                )
        }
    }
}
