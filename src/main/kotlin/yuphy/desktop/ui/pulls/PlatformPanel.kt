// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*

@Composable
internal fun PlatformPanel(d: PlatformDesk) {
    val s = d.state
    val editing = d.editing
    LaunchedEffect(d, s, editing) {
        if (s != null && s.profile.refresh && !editing) {
            while (true) {
                delay(90000)
                if (!d.busy && d.issue.isEmpty() && d.view.confirm == null) d.inspect(s)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PlatformHeader(d, s)
            Divider()
            if (s == null || s.servers.isEmpty()) {
                LocalRepository(d, s)
                return@Column
            }
            if (d.issue.isNotEmpty() || d.info.isNotEmpty() || d.busy)
                Label(
                    if (d.busy) tr("Checking…", "Проверяю…") else d.issue.ifBlank { d.info },
                    Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                    color = if (d.issue.isBlank()) c.accent else c.warn,
                )
            key(editing) {
                Box(
                    Modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier.widthIn(max = 930.dp).fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (editing) PlatformSettings(d, s)
                        else {
                            ProjectCard(d, s)
                            if (s.profile.mode == PlatformMode.WEB) Registry(d, s)
                            ProposalPicker(d, s)
                            d.proposal?.let { key(it) { ProposalCard(d, s, it) } }
                        }
                    }
                }
            }
        }
        if (d.view.confirm != null) Confirmation(d.view)
    }
}

@Composable
private fun PlatformHeader(d: PlatformDesk, s: PlatformSnapshot?) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        val compact = maxWidth < 600.dp
        val showActions = s != null && !d.editing
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icons.pulls.Draw(c.accent)
                Label(
                    "Pull Requests",
                    Modifier.weight(1f),
                    weight = FontWeight.SemiBold,
                    size = 17.sp,
                    lines = 1,
                )
                ReturnToProject(d.view)
                if (showActions && !compact) PlatformActions(d)
                if (d.busy) Action(tr("Stop", "Остановить"), Look.SOFT, small = true) { d.stop() }
                else if (s != null && s.servers.isNotEmpty() && (!d.editing || s.server == null))
                    IconButton(Icons.refresh, tr("Refresh", "Обновить"), size = 28) { d.load() }
            }
            if (showActions && compact) WrapRow { PlatformActions(d) }
        }
    }
}

@Composable
private fun PlatformActions(d: PlatformDesk) {
    Action(tr("Platform", "Платформа"), Look.SOFT, small = true, enabled = !d.busy) {
        d.editing = true
    }
    Action("Git Flow", Look.QUIET, small = true) { d.view.workspace.showGitFlow() }
}

@Composable
internal fun Guide(suit: Suit, title: String, detail: String, pose: Pose) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AgentBadge(title, suit.classic, pose, true)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(title, weight = FontWeight.SemiBold, size = 15.sp)
            Note(detail)
        }
    }
}

@Composable
private fun PlatformSettings(d: PlatformDesk, s: PlatformSnapshot) {
    var p by remember(s) { mutableStateOf(s.profile) }
    var server by remember(s) { mutableStateOf(s.server ?: s.servers.singleOrNull()) }
    val selected = server
    val hub = selected?.fetch?.address?.let(PullRemote::github) != null
    val validSite = p.mode != PlatformMode.WEB || runCatching { PlatformLinks(p) }.isSuccess
    Card(c.line) {
        Guide(
            Suit.SCOUT,
            tr("Git platform", "Платформа Git"),
            tr(
                "Project settings · SSH agent or system Git credentials",
                "Настройки проекта · SSH-агент или учётные данные Git",
            ),
            Pose.REST,
        )
        if (s.servers.isEmpty()) {
            Label(
                tr(
                    "Add an SSH or HTTPS remote in Git. Use one fetch address without embedded credentials.",
                    "Добавьте в Git удалённый репозиторий SSH или HTTPS с одним адресом чтения без пароля.",
                ),
                color = c.warn,
            )
        } else {
            if (s.book.profile != null && s.server == null) Label(platformChanged, color = c.warn)
            if (p.target !in s.branches)
                Label(
                    tr(
                        "Choose an existing local target branch.",
                        "Выберите существующую локальную целевую ветку.",
                    ),
                    color = c.warn,
                )
            Note(tr("Remote and local target branch", "Репозиторий и локальная целевая ветка"))
            WrapRow {
                Dropdown(
                    selected?.name ?: tr("Remote", "Репозиторий"),
                    {
                        s.servers.map { v ->
                            Choice(v.name, v.fetch.display, chosen = selected == v) { server = v }
                        }
                    },
                    Modifier.width(210.dp),
                    framed = true,
                )
                Dropdown(
                    p.target.ifBlank { tr("Target branch", "Целевая ветка") },
                    {
                        s.branches.map { v ->
                            Choice(v, chosen = v == p.target) { p = p.copy(target = v) }
                        }
                    },
                    Modifier.width(210.dp),
                    framed = true,
                )
            }
            selected?.let { Addresses(it) }
            WrapRow {
                for (m in PlatformMode.entries) Action(
                    m.label(),
                    if (m == p.mode) Look.MAIN else Look.SOFT,
                    enabled = m != PlatformMode.GITHUB || hub,
                    small = true,
                ) {
                    p = p.copy(mode = m)
                }
            }
            if (p.mode == PlatformMode.GITHUB)
                Note(
                    tr(
                        "Uses gh with GitHub.com while the tab is open.",
                        "Использует gh для GitHub.com, пока открыта вкладка.",
                    )
                )
            else {
                Field(
                    p.name,
                    { p = p.copy(name = it.take(80)) },
                    Modifier.fillMaxWidth(),
                    hint =
                        tr(
                            "Platform name, e.g. Team Git",
                            "Название платформы, например Git команды",
                        ),
                )
                Tick(
                    p.refresh,
                    tr(
                        "Check Git every 90 seconds while this tab is open",
                        "Проверять Git раз в 90 секунд при открытой вкладке",
                    ),
                ) {
                    p = p.copy(refresh = it)
                }
                Tick(
                    p.ai,
                    tr(
                        "Offer AI editing of PR descriptions after confirmation",
                        "Предлагать правку описания PR с ИИ после подтверждения",
                    ),
                ) {
                    p = p.copy(ai = it)
                }
            }
        }
    }
    if (p.mode == PlatformMode.WEB && selected != null) WebSettings(p, selected) { p = it }
    WrapRow {
        if (selected != null)
            Action(
                tr("Save for project", "Сохранить для проекта"),
                Look.MAIN,
                enabled =
                    !d.busy &&
                        validSite &&
                        p.target in s.branches &&
                        (p.mode != PlatformMode.GITHUB || hub),
            ) {
                val value = p
                d.work({ it.configure(s, value, selected) }, d::reset)
            }
        if (s.server != null && s.profile.target in s.branches)
            Action(tr("Cancel", "Отмена"), enabled = !d.busy) {
                d.issue = ""
                d.editing = false
            }
    }
}

@Composable
private fun WebSettings(p: PlatformProfile, server: GitServer, update: (PlatformProfile) -> Unit) {
    var page by remember { mutableStateOf(WebPage.CREATE) }
    val input = p.patterns[page].orEmpty()
    val sample = LinkValues(server.fetch, "feature/check", p.target, "0".repeat(40), "task", 1)
    Card(c.line) {
        Heading(tr("Web links", "Ссылки на сайт"))
        Note(
            tr(
                "Use your company's HTTPS site. Copy paths from the browser without tokens.",
                "Укажите HTTPS-сайт компании. Скопируйте пути из браузера без токенов.",
            )
        )
        Field(
            p.origin,
            { update(p.copy(origin = it.trim())) },
            Modifier.fillMaxWidth(),
            hint = "https://…",
        )
        WrapRow {
            for (v in WebPage.entries) {
                val label = v.label() + if (!p.patterns[v].isNullOrBlank()) " ✓" else ""
                Action(label, if (v == page) Look.MAIN else Look.QUIET, small = true) { page = v }
            }
        }
        Field(
            input,
            { update(p.copy(patterns = p.patterns + (page to it.trim()))) },
            Modifier.fillMaxWidth(),
            hint = "/{namespace}/{repository}/…",
            code = true,
        )
        Note(
            "{host}  {namespace}  {project}  {repository}  {sourceBranch}  {targetBranch}  {commit}  {taskId}  {prId}"
        )
        if (input.isNotBlank() || p.origin.isNotBlank()) {
            val link = runCatching { PlatformLinks(p).expand(page, sample) }.getOrNull()
            if (link != null) Label(tr("Example", "Пример") + " · " + link, color = c.accent)
            else if (input.isNotBlank() || runCatching { PlatformLinks(p) }.isFailure)
                Label(unsafeLink, color = c.warn)
            else
                Note(
                    tr(
                        "Optional. Leave blank to use the site manually.",
                        "Необязательно. Оставьте пустым для ручного перехода на сайте.",
                    )
                )
        }
    }
}

@Composable
private fun Addresses(server: GitServer) {
    Note("Fetch · " + server.fetch.address)
    if (server.push != server.fetch)
        Note(
            "Push · " +
                (server.push?.address
                    ?: tr(
                        "Unavailable · check push URLs",
                        "Недоступно · проверьте адреса отправки",
                    ))
        )
}

@Composable
private fun ProjectCard(d: PlatformDesk, s: PlatformSnapshot) {
    val server = s.server ?: return
    val p = s.profile
    Card(c.line) {
        Guide(
            Suit.SCOUT,
            server.fetch.repository + " · " + server.name,
            if (p.mode == PlatformMode.WEB)
                tr(
                    "Git checks commits. Check approvals and CI on the site.",
                    "Git сверяет коммиты. Согласования и CI проверяйте на сайте.",
                )
            else
                tr(
                    "Local branches and system Git · no platform API",
                    "Локальные ветки и системный Git · без API платформы",
                ),
            when {
                d.busy -> Pose.WORK
                d.issue.isNotEmpty() -> Pose.ERROR
                d.observed != null -> Pose.DONE
                else -> Pose.REST
            },
        )
        WrapRow {
            Badge(p.name.ifBlank { p.mode.label() }, c.accent)
            Label(tr("Target", "Цель") + " · " + p.target)
        }
        Addresses(server)
        WrapRow {
            Action(
                tr("Test connection", "Проверить подключение"),
                Look.SOFT,
                enabled = !d.busy,
                small = true,
            ) {
                d.inspect(s)
            }
            Action("Fetch · " + p.target, enabled = !d.busy, small = true) { d.fetch(s) }
            if (p.mode == PlatformMode.WEB) Links(d, s, null)
        }
        d.transfer?.let { v ->
            if (v.local == v.incoming)
                Note(tr("Target is up to date", "Цель актуальна") + " · " + v.local.take(12))
            else {
                Label(v.branch + " · " + v.local.take(12) + " → " + v.incoming.take(12))
                if (s.current != v.branch || !d.idle(s.owner))
                    Note(
                        tr(
                            "Open the clean target branch and finish active tasks to update.",
                            "Для обновления откройте чистую целевую ветку и завершите активную работу.",
                        )
                    )
                else
                    Action(
                        tr("Update · fast-forward only", "Обновить · только fast-forward"),
                        enabled = !d.busy,
                    ) {
                        d.view.ask(
                            listOf(
                                    "Fast-forward · " + v.branch,
                                    s.owner,
                                    v.local + " → " + v.incoming,
                                )
                                .joinToString("\n")
                        ) {
                            if (d.idle(s.owner) && d.transfer == v)
                                d.work(
                                    {
                                        it.advance(s, v, true)
                                        it.snapshot()
                                    },
                                    d::reset,
                                )
                            else {
                                d.transfer = null
                                d.issue = platformChanged
                            }
                        }
                    }
            }
        }
    }
}
