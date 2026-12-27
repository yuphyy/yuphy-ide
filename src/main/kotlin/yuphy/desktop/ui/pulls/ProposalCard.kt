// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.*

@Composable
internal fun ProposalPicker(d: PlatformDesk, s: PlatformSnapshot) {
    val current = tr("Current branch", "Текущая ветка") + " · " + s.current
    val task = d.task
    val ready = d.idle(task?.dir ?: s.owner)
    Card(c.line) {
        Guide(
            Suit.PILOT,
            tr("Prepare a pull request", "Подготовить Pull Request"),
            tr(
                "Choose a task or branch. The first draft is local and uses committed changes.",
                "Выберите задачу или ветку. Первый черновик создаётся локально по коммитам.",
            ),
        )
        WrapRow {
            Dropdown(
                task?.title ?: current,
                {
                    listOf(
                        Choice(current, chosen = task == null) {
                            if (!d.busy && task != null) d.replacing { d.select(null) }
                        }
                    ) +
                        s.jobs
                            .filter { it.available }
                            .map { row ->
                                Choice(row.job.title, row.job.branch, chosen = task == row.job) {
                                    if (!d.busy && task != row.job)
                                        d.replacing { d.select(row.job) }
                                }
                            }
                },
                Modifier.widthIn(max = 380.dp),
                framed = true,
            )
            Action(tr("Prepare", "Подготовить"), Look.MAIN, enabled = !d.busy && ready) {
                if (d.proposal != null)
                    d.view.ask(tr("Replace your local draft?", "Заменить текущий черновик?")) {
                        d.prepare(s)
                    }
                else d.prepare(s)
            }
        }
        if (!ready)
            Label(
                tr(
                    "Save your files and finish the active operation.",
                    "Сохраните файлы и дождитесь завершения операции.",
                ),
                color = c.warn,
            )
    }
}

@Composable
internal fun Links(d: PlatformDesk, s: PlatformSnapshot, plan: ProposalBranch?) {
    val server = s.server ?: return
    val data = plan?.values(server) ?: LinkValues(server.fetch)
    val pages =
        if (plan == null) listOf(WebPage.REPOSITORY, WebPage.LIST)
        else listOf(WebPage.BRANCH, WebPage.COMMIT, WebPage.COMPARE, WebPage.CREATE)
    for (page in pages) {
        val address =
            runCatching { PlatformLinks(s.profile).expand(page, data) }.getOrNull() ?: continue
        val form = page == WebPage.CREATE
        Action(
            page.label() + " ↗",
            if (form) Look.MAIN else Look.QUIET,
            small = true,
            enabled = !d.busy && (!form || plan?.comparable == true),
        ) {
            d.open(s, address, plan, form)
        }
    }
}

@Composable
internal fun ProposalCard(d: PlatformDesk, s: PlatformSnapshot, plan: ProposalBranch) {
    val web = s.profile.mode == PlatformMode.WEB
    var expanded by remember { mutableStateOf(false) }
    Card(c.line) {
        Heading(plan.source + " → " + plan.target)
        WrapRow {
            Badge(plan.head.take(12), c.accent)
            Badge(tr("Commits", "Коммиты") + " · " + plan.commits.size, c.mute)
            Badge(tr("Files", "Файлы") + " · " + plan.files.size, c.mute)
            Action(
                if (expanded) tr("Hide history", "Скрыть историю") else tr("History", "История"),
                Look.QUIET,
                small = true,
            ) {
                expanded = !expanded
            }
        }
        if (expanded) {
            Note(plan.head + " → " + plan.base)
            Label(
                plan.commits.joinToString("\n"),
                Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
            )
        }
        when {
            !plan.comparable ->
                Label(
                    tr(
                        "Choose a different target in Platform or commit changes first.",
                        "Выберите другую цель в настройках платформы или сначала создайте коммиты.",
                    ),
                    color = c.warn,
                )
            plan.conflicts == null ->
                Note(tr("Conflict check unavailable", "Проверка конфликтов недоступна"))
            plan.conflicts.isNotEmpty() ->
                Label(
                    tr("Git conflicts", "Конфликты Git") + " · " + plan.conflicts.joinToString(),
                    color = c.warn,
                )
            else ->
                Note(
                    tr(
                        "No Git conflicts against the local target",
                        "С локальной целью нет конфликтов Git",
                    )
                )
        }
        d.observed?.let { Facts(it, plan.head, plan.base, s.server?.push != null) }
        WrapRow {
            Action(tr("Verify on server", "Сверить с сервером"), small = true, enabled = !d.busy) {
                d.inspect(s)
            }
            if (s.server?.push != null)
                Action(
                    tr("Preview push", "Проверить перед push"),
                    Look.SOFT,
                    small = true,
                    enabled = !d.busy && d.idle(plan.dir),
                ) {
                    d.publish(s, plan)
                }
        }
        if (plan.comparable) {
            Divider()
            Field(
                d.title,
                { d.title = it },
                Modifier.fillMaxWidth(),
                hint = tr("Title", "Название"),
            )
            Field(d.body, { d.body = it }, Modifier.fillMaxWidth(), lines = 8)
            WrapRow {
                CopyButton(tr("Copy title", "Скопировать название")) {
                    SystemClipboard.copy(d.title)
                }
                CopyButton(tr("Copy description", "Скопировать описание")) {
                    SystemClipboard.copy(d.body)
                }
            }
            if (s.profile.ai) Assistant(d, s, plan)
            if (web) {
                Note(
                    tr(
                        "Copy the text, publish the source branch and submit the PR on the site.",
                        "Скопируйте текст, опубликуйте исходную ветку и создайте PR на сайте.",
                    )
                )
                WrapRow { Links(d, s, plan) }
            }
        }
    }
    if (web && plan.comparable) LinkEditor(d, s, plan)
}

@Composable
private fun Assistant(d: PlatformDesk, s: PlatformSnapshot, plan: ProposalBranch) {
    val models = d.view.app.settings.reviewersForTrial().filter { it.team == null }
    var chosen by remember { mutableStateOf<Reviewer?>(null) }
    val model = chosen?.takeIf { it in models }
    if (models.isEmpty())
        return Note(tr("Connect a model for AI editing.", "Для правки с ИИ подключите модель."))
    WrapRow {
        Dropdown(
            model?.label ?: tr("Model", "Модель"),
            { models.map { m -> Choice(m.label) { chosen = m } } },
            framed = true,
        )
        if (model != null)
            Action(
                tr("Preview AI request", "Посмотреть запрос к ИИ"),
                enabled = !d.busy && d.body.isNotBlank(),
                small = true,
            ) {
                val before = d.body
                d.view.ask(
                    tr("Send this description for editing?", "Отправить описание на правку?") +
                        "\n" +
                        model.label +
                        "\n\n" +
                        before
                ) {
                    d.work({ it.suggest(s, plan, model, before, true) }) { answer ->
                        d.view.ask(
                            tr("Replace description?", "Заменить описание?") + "\n\n" + answer
                        ) {
                            d.body = answer
                        }
                    }
                }
            }
    }
}

@Composable
internal fun Facts(v: PublicationFacts, head: String, base: String, canCheck: Boolean) {
    val label =
        when {
            !canCheck -> tr("Push URL unavailable", "Нет адреса отправки")
            v.source == null -> tr("Source branch missing", "Нет исходной ветки")
            v.source == head -> tr("Source matches", "Исходный коммит совпадает")
            v.ahead != null ->
                tr("Local only", "Только локально") +
                    " · " +
                    v.ahead +
                    "   " +
                    tr("Remote only", "Только на сервере") +
                    " · " +
                    v.behind
            else ->
                tr(
                    "Source differs · fetch before comparing",
                    "Источник изменился · получите изменения",
                )
        }
    Label(label, color = if (v.source == head) c.ok else c.warn)
    val target =
        when {
            v.target == null -> tr("No target branch", "Целевая ветка отсутствует")
            v.contained == true -> tr("Target contains this SHA", "Цель содержит этот SHA")
            v.target != base -> tr("Target changed", "Целевая ветка изменилась")
            else -> tr("Target unchanged", "Цель без изменений")
        }
    Note("Git · " + v.time.take(19).replace('T', ' ') + " UTC · " + target)
    Note(
        tr(
            "Git history alone cannot confirm PR status or squash merges.",
            "По истории Git нельзя подтвердить статус PR или слияние через squash.",
        )
    )
}
