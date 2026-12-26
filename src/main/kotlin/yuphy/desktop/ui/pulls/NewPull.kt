// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*

@Composable
internal fun NewPull(view: PullView) {
    view.app.live()
    val center = view.center
    val jobs = center.snapshot?.jobs.orEmpty().filter { it.available }
    var task by remember { mutableStateOf(center.task ?: jobs.firstOrNull()?.job) }
    var source by remember { mutableStateOf(center.remote) }
    val plan = center.publication
    val selected = task
    val server = source
    val free = selected != null && view.app.tasks.live(selected)?.inUse != true
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(tr("New pull request", "Новый запрос на слияние"))
            Spacer(Modifier.weight(1f))
            Action(tr("Back", "Назад"), enabled = !center.busy) {
                center.dismiss()
                view.composing = false
            }
        }
        if (jobs.isEmpty())
            return@Column Note(
                tr(
                    "Complete a local task and commit its changes first.",
                    "Сначала завершите локальную задачу и сделайте коммит.",
                )
            )
        Note(
            tr(
                "Choose the task and source. The current project branch is the destination.",
                "Выберите задачу и источник. Целевая ветка открыта в основном проекте.",
            )
        )
        WrapRow {
            Dropdown(
                selected?.title.orEmpty(),
                {
                    jobs.map {
                        Choice(it.job.title, it.job.branch, chosen = selected == it.job) {
                            if (!center.busy) {
                                task = it.job
                                center.dismiss()
                            }
                        }
                    }
                },
                framed = true,
            )
            Dropdown(
                server?.repo.orEmpty(),
                {
                    center.remotes.map {
                        Choice(it.repo, it.name, chosen = server == it) {
                            if (!center.busy) {
                                source = it
                                center.dismiss()
                            }
                        }
                    }
                },
                framed = true,
            )
            if (selected != null && server != null)
                Action(
                    tr("Check branch", "Проверить ветку"),
                    Look.SOFT,
                    enabled = free && center.available,
                ) {
                    center.prepare(selected, server)
                }
        }
        if (!free)
            Note(
                tr(
                    "Stop the task and save pending edits first.",
                    "Остановите задачу и сохраните правки.",
                ),
                color = c.warn,
            )
        if (plan != null && plan.item.job == task && plan.source == source)
            key(plan) { Preview(view, plan, free && center.available) }
    }
}

@Composable
private fun Preview(view: PullView, plan: Publication, enabled: Boolean) {
    var draft by remember { mutableStateOf(plan.draft()) }
    val center = view.center
    val target = draft.repo + " · " + draft.target
    val source = draft.source + " · " + draft.branch
    val preview =
        source + " → " + target + "\n" + draft.head + "\n\n" + plan.view.paths.joinToString("\n")
    val existing = plan.existing
    Card(c.line) {
        Heading(tr("Changes", "Изменения"))
        Label(preview)
        if (existing != null)
            Action(
                tr("Open existing PR", "Открыть существующий PR") + " #$existing",
                enabled = enabled,
            ) {
                center.dismiss()
                view.open(existing)
            }
    }
    if (!plan.pushed) {
        Heading(tr("Push task branch first", "Сначала отправьте ветку задачи"))
        val commits = plan.commits.joinToString("\n")
        Label(commits)
        if (!plan.source.writable)
            Note(
                tr(
                    "Push address differs. Check Git remotes.",
                    "Адрес отправки отличается. Проверьте адреса Git.",
                ),
                color = c.warn,
            )
        else
            Action(tr("Preview push", "Проверить отправку"), Look.MAIN, enabled = enabled) {
                view.ask(
                    "Git push · " +
                        plan.source.name +
                        "\n" +
                        source +
                        "\n" +
                        draft.head +
                        "\n\n" +
                        commits +
                        "\n\n" +
                        plan.view.paths.joinToString("\n")
                ) {
                    center.push(plan)
                }
            }
    } else if (existing == null) {
        Field(
            draft.title,
            { draft = draft.copy(title = it) },
            Modifier.fillMaxWidth(),
            hint = tr("Title", "Название"),
        )
        Field(
            draft.body,
            { draft = draft.copy(body = it) },
            Modifier.fillMaxWidth(),
            hint = tr("Description", "Описание"),
            lines = 6,
        )
        Tick(draft.draft, tr("Create as draft", "Создать черновик")) {
            draft = draft.copy(draft = it)
        }
        Action(
            tr("Preview PR", "Предпросмотр PR"),
            Look.MAIN,
            enabled = enabled && draft.title.isNotBlank(),
        ) {
            val ready = draft
            view.ask(
                (if (ready.draft) "Draft PR" else "PR") +
                    "\n" +
                    preview +
                    "\n\n" +
                    ready.title +
                    "\n" +
                    ready.body
            ) {
                center.publish(plan, ready)
            }
        }
    }
}
