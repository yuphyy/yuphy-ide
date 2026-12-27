// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*

@Composable
internal fun LinkEditor(d: PlatformDesk, s: PlatformSnapshot, plan: ProposalBranch) {
    val server = s.server ?: return
    var id by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    val number = id.toIntOrNull()?.takeIf { it > 0 }
    val link =
        runCatching {
                val links = PlatformLinks(s.profile)
                if (path.isBlank())
                    links.expand(WebPage.REQUEST, plan.values(server, checkNotNull(number)))
                else links.trusted(path)
            }
            .getOrNull()
    Card(c.line) {
        Heading(tr("Link an existing PR", "Привязать существующий PR"))
        Note(
            tr(
                "Verify the branch and commit on the site. Saved only in this project.",
                "Сверьте ветку и коммит на сайте. Запись сохранится только в этом проекте.",
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(
                id,
                { id = it.filter(Char::isDigit).take(10) },
                Modifier.width(100.dp),
                hint = "# PR",
            )
            Field(
                path,
                { path = it.trim() },
                Modifier.weight(1f),
                hint = tr("PR link", "Ссылка на PR"),
            )
        }
        if (link != null) Note(link) else if (path.isNotEmpty()) Label(unsafeLink, color = c.warn)
        Action(
            tr("Link locally", "Привязать локально"),
            Look.SOFT,
            enabled = !d.busy && number != null && link != null,
        ) {
            if (number != null && link != null)
                d.view.ask(
                    "#$number · $link\n" + plan.source + " → " + plan.target + "\n" + plan.head
                ) {
                    d.work({ it.link(s, plan, number, link, null) }) {
                        d.registryChanged(it)
                        id = ""
                        path = ""
                        d.info = tr("Linked locally", "Привязан локально") + " · #" + number
                    }
                }
        }
    }
}

@Composable
internal fun Registry(d: PlatformDesk, s: PlatformSnapshot) {
    if (s.records.isEmpty()) return
    var current by
        remember(d.task) { mutableStateOf(s.records.lastOrNull { it.task == d.task?.id }?.number) }
    val v = s.records.find { it.number == current } ?: s.records.last()
    var expanded by remember { mutableStateOf(false) }
    Card(c.line) {
        Guide(
            Suit.INSPECTOR,
            tr("Linked requests", "Связанные запросы") + " · " + s.records.size,
            tr("Manual status · no platform API", "Статус указан вручную · без API платформы"),
            Pose.REST,
        )
        Dropdown(
            "#" + v.number + "   " + v.title,
            {
                s.records.reversed().map { r ->
                    Choice("#" + r.number + "   " + r.title, r.branch, chosen = r == v) {
                        current = r.number
                    }
                }
            },
            framed = true,
        )
        WrapRow {
            Badge(v.state?.label() ?: tr("Unspecified", "Не указан"), v.state?.tone() ?: c.mute)
            Label(v.branch + " → " + v.target, weight = FontWeight.SemiBold)
            Note(v.head.take(12) + " · " + v.updated.take(16).replace('T', ' ') + " UTC")
        }
        WrapRow {
            Action(tr("Open PR", "Открыть PR") + " ↗", Look.SOFT, enabled = !d.busy, small = true) {
                d.open(s, v.url)
            }
            Action(
                if (expanded) tr("Hide details", "Свернуть")
                else tr("Status and feedback", "Статус и замечания"),
                small = true,
            ) {
                expanded = !expanded
            }
        }
        if (expanded) key(v.identity, v.site, v.number) { RecordDetails(d, s, v) }
    }
}

@Composable
private fun RecordDetails(d: PlatformDesk, s: PlatformSnapshot, v: LocalPull) {
    var comment by remember { mutableStateOf("") }
    Divider()
    Note(v.url)
    Note(v.head + " → " + v.base)
    if (v.checks.isNotEmpty()) Label(v.checks.joinToString("\n"))
    Dropdown(
        tr("Set local status", "Указать статус вручную"),
        {
            PullState.entries.map { status ->
                Choice(status.label(), chosen = v.state == status) {
                    d.work({ it.mark(s, v, status) }, d::registryChanged)
                }
            }
        },
        Modifier.width(245.dp),
        framed = true,
    )
    Action(tr("Check this SHA in Git", "Сверить этот SHA в Git"), enabled = !d.busy, small = true) {
        d.findings = null
        d.work({ it.facts(s, v.branch, v.target, v.head) }) { d.findings = v to it }
    }
    d.findings
        ?.takeIf { it.first == v }
        ?.let { Facts(it.second, v.head, v.base, s.server?.push != null) }
    if (v.task.isNotBlank()) {
        val job = s.jobs.singleOrNull { it.job.id == v.task && it.available }
        if (job == null) return Note(tr("Linked task unavailable", "Связанная задача недоступна"))
        Label(job.job.title, weight = FontWeight.SemiBold)
        Field(
            comment,
            { comment = it.take(5000) },
            Modifier.fillMaxWidth(),
            hint = tr("Paste a colleague’s feedback", "Вставьте замечание коллеги"),
            lines = 3,
        )
        Action(
            tr("Draft clarification", "Подготовить уточнение"),
            enabled = !d.busy && comment.isNotBlank() && d.idle(job.job.dir),
        ) {
            val text = comment
            d.view.ask(
                tr(
                    "Quote in this task without sending?",
                    "Добавить в черновик задачи без отправки?",
                ) + "\n" + job.job.title + "\n" + text
            ) {
                d.work({ it.note(s, v, text) }) { (task, quote) ->
                    d.view.app.tasks.quote(task, quote)
                }
            }
        }
    }
}
