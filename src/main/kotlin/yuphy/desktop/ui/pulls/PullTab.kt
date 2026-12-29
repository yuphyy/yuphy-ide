// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*

internal enum class Section {
    SUMMARY,
    CHANGES,
    COMMITS,
    CHECKS,
    COMMENTS,
    MERGE;

    fun label() =
        when (this) {
            SUMMARY -> tr("Overview", "Обзор")
            CHANGES -> tr("Files", "Файлы")
            COMMITS -> tr("Commits", "Коммиты")
            CHECKS -> tr("Checks", "Проверки")
            COMMENTS -> tr("Discussion", "Обсуждение")
            MERGE -> tr("Acceptance", "Приёмка")
        }
}

internal val LocalPullView = compositionLocalOf<PullView?> { null }

internal class PullView(val app: App, val workspace: Workspace) {
    val center = workspace.pulls
    val desk = PlatformDesk(this)
    var section by mutableStateOf(Section.SUMMARY)
    var filter by mutableStateOf(PullFilter())
    var composing by mutableStateOf(false)
    var list by mutableStateOf(false)
    var note by mutableStateOf<PullNote?>(null)
    var confirm by mutableStateOf<(() -> Unit)?>(null)
    var preview by mutableStateOf("")

    fun ask(text: String, action: () -> Unit) {
        preview = text
        confirm = action
    }

    fun open(number: Int) {
        if (center.busy) return
        composing = false
        section = Section.SUMMARY
        list = false
        center.select(number)
    }

    fun browse(url: String) {
        workspace.scope.background {
            app.services.system.browse(url)?.let {
                workspace.scope.ui { workspace.scope.flash(it) }
            }
        }
    }
}

@Composable
internal fun PullTab(app: App, w: Workspace) {
    val view = LocalPullView.current ?: remember(w) { PullView(app, w) }
    app.live()
    if (!w.scope.gitEnabled)
        return Label(
            tr("Enable Git in Commit first.", "Сначала включите Git на панели «Коммит»."),
            Modifier.padding(16.dp),
        )
    val desk = view.desk
    if (desk.task != view.center.task && view.center.task != null)
        LaunchedEffect(view.center.task) { desk.select(view.center.task) }
    DisposableEffect(view) {
        onDispose {
            desk.stop()
            view.confirm = null
            desk.transfer = null
        }
    }
    LaunchedEffect(view) { if (desk.state == null) desk.load() }
    val hub =
        desk.state?.let { state ->
            state.server
                ?.takeIf { state.profile.mode == PlatformMode.GITHUB }
                ?.let { server ->
                    PullRemote.github(server.fetch.address)?.let { repo ->
                        PullRemote(
                            server.name,
                            repo,
                            server.push?.let { PullRemote.github(it.address) } == repo,
                        )
                    }
                }
        }
    if (hub != null && !desk.editing) GithubPanel(view, hub) else PlatformPanel(desk)
}

@Composable
private fun GithubPanel(view: PullView, hub: PullRemote) {
    // PullCenter is updated outside Compose. Both this scope and the subcomposition read it.
    view.app.live()
    val center = view.center
    DisposableEffect(view) { onDispose { center.stop() } }
    LaunchedEffect(view, hub) {
        center.reload(
            preferred = hub,
            number =
                if (center.task != null || center.remote != hub) null
                else center.selected?.pull?.revision?.number,
        )
        while (true) {
            delay(90000)
            if (
                view.confirm == null &&
                    view.note == null &&
                    !view.composing &&
                    center.available &&
                    center.remote != null
            )
                center.reload()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Toolbar(view)
            center.problem?.let {
                val prefix =
                    if (center.rows.isEmpty()) "" else tr("Cached data · ", "Сохранённые данные · ")
                Label(
                    prefix + it,
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = c.warn,
                    lines = 3,
                )
            }
            Divider()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                view.app.live()
                val compact = maxWidth < 820.dp
                val selected = center.selected
                when {
                    view.composing -> NewPull(view)
                    center.remote == null && center.problem != null -> Unit
                    center.remote == null ->
                        Label(
                            when {
                                center.busy -> tr("Looking up Git remotes…", "Проверяю адреса Git…")
                                center.remotes.isEmpty() ->
                                    tr(
                                        "Connect a GitHub repository and sign in with gh.",
                                        "Подключите репозиторий GitHub и войдите через gh.",
                                    )
                                else ->
                                    tr(
                                        "Choose a remote to load requests.",
                                        "Выберите репозиторий для загрузки запросов.",
                                    )
                            },
                            Modifier.padding(22.dp),
                            color = c.mute,
                        )
                    else ->
                        Row(Modifier.fillMaxSize()) {
                            if (!compact || view.list || selected == null)
                                PullList(
                                    view,
                                    if (compact) Modifier.fillMaxWidth()
                                    else
                                        Modifier.width(
                                            (this@BoxWithConstraints.maxWidth * .29f).coerceIn(
                                                276.dp,
                                                350.dp,
                                            )
                                        ),
                                )
                            if (!compact || !view.list) {
                                if (!compact)
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                                if (selected != null)
                                    key(selected.pull.revision) {
                                        PullInspector(view, selected, compact)
                                    }
                            }
                        }
                }
            }
        }
        if (view.note != null) NoteEditor(view)
        if (view.confirm != null) Confirmation(view)
    }
}

@Composable
private fun Toolbar(view: PullView) {
    view.app.live()
    val center = view.center
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReturnToProject(view)
        Action(
            tr("Platform", "Платформа"),
            Look.SOFT,
            enabled = !center.busy && !view.composing,
            small = true,
        ) {
            view.desk.editing = true
        }
        Icons.pulls.Draw(c.accent)
        Label("Pull Requests", weight = FontWeight.SemiBold, size = 17.sp)
        Dropdown(
            center.remote?.repo ?: tr("Repository", "Репозиторий"),
            {
                center.remotes.map { server ->
                    Choice(server.repo, server.name, chosen = center.remote == server) {
                        if (!center.busy && !view.composing) {
                            view.filter = PullFilter()
                            view.section = Section.SUMMARY
                            center.reload(server, null)
                        }
                    }
                }
            },
            modifier = Modifier.width(245.dp),
            framed = true,
        )
        if (center.busy) Action(tr("Stop", "Остановить"), Look.SOFT, small = true) { center.stop() }
        else IconButton(Icons.refresh, tr("Refresh", "Обновить"), size = 28) { center.reload() }
        if (!view.composing) {
            Action(
                tr("+ New PR", "+ Новый PR"),
                Look.MAIN,
                enabled = center.available && center.remote != null,
                small = true,
            ) {
                center.dismiss()
                view.composing = true
            }
            Action("Git Flow", Look.QUIET, small = true) { view.workspace.showGitFlow() }
        }
    }
}

@Composable
private fun PullList(view: PullView, modifier: Modifier) {
    view.app.live()
    val center = view.center
    val f = view.filter
    val showEmpty = !center.busy && center.problem == null
    val found = f.select(center.rows) { center.snapshot?.search(it).orEmpty() }
    Column(
        modifier.fillMaxHeight().background(c.bg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Field(
            f.search,
            { view.filter = f.copy(search = it) },
            Modifier.fillMaxWidth(),
            hint = tr("Number, title, author, branch", "Номер, название, автор, ветка"),
        )
        WrapRow {
            val anyState = tr("All states", "Все статусы")
            Dropdown(
                f.state?.label() ?: anyState,
                {
                    listOf(Choice(anyState) { view.filter = f.copy(state = null) }) +
                        PullState.entries.map { s ->
                            Choice(s.label(), chosen = s == f.state) {
                                view.filter = f.copy(state = s)
                            }
                        }
                },
                framed = true,
            )
            Dropdown(
                f.ci?.label() ?: "CI",
                {
                    listOf(Choice(tr("Any CI", "Любой CI")) { view.filter = f.copy(ci = null) }) +
                        CheckState.entries.map { s ->
                            Choice(s.label(), chosen = s == f.ci) { view.filter = f.copy(ci = s) }
                        }
                },
                framed = true,
            )
            Dropdown(
                f.task.ifEmpty { tr("Agent or task", "Агент или задача") },
                {
                    val options =
                        center.snapshot
                            ?.links
                            .orEmpty()
                            .flatMap { listOf(it.title, it.agent) }
                            .filter { it.isNotBlank() }
                            .distinct()
                    listOf(
                        Choice(tr("All tasks", "Все задачи")) { view.filter = f.copy(task = "") }
                    ) +
                        options.map { title ->
                            Choice(title, chosen = f.task == title) {
                                view.filter = f.copy(task = title)
                            }
                        }
                },
                framed = true,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(
                tr("Requests", "Запросы") + "  " + found.size,
                Modifier.weight(1f),
                color = c.mute,
                weight = FontWeight.SemiBold,
            )
            Dropdown(
                f.order.label(),
                {
                    PullOrder.entries.map { s ->
                        Choice(s.label(), chosen = s == f.order) { view.filter = f.copy(order = s) }
                    }
                },
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(found, key = { it.revision.id }) { p -> PullTile(view, p) }
            if (found.isEmpty())
                item {
                    if (showEmpty) {
                        if (f == PullFilter())
                            Note(tr("No open pull requests yet.", "Открытых запросов пока нет."))
                        else {
                            Note(
                                tr(
                                    "No results for these filters.",
                                    "По этим фильтрам ничего не найдено.",
                                )
                            )
                            Action(tr("Reset filters", "Сбросить фильтры"), Look.SOFT) {
                                view.filter = PullFilter()
                            }
                        }
                    }
                }
            if (center.next != null)
                item {
                    Action(tr("Load more", "Показать ещё"), enabled = !center.busy) {
                        center.more()
                    }
                }
        }
    }
}

@Composable
private fun PullTile(view: PullView, p: PullRequest) {
    view.app.live()
    val active = view.center.selected?.pull?.revision?.id == p.revision.id
    val link = view.center.snapshot?.link(p)
    val frame = if (active) c.accent else c.line
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, frame, round(10))
            .press(round(10), if (active) c.soft else c.panel, c.raise, !view.center.busy) {
                view.open(p.revision.number)
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(p.state.label(), p.state.tone())
            Label("  #" + p.revision.number, Modifier.weight(1f), color = c.mute)
            Dot(p.ci.tone(), 7)
            Label(" CI", color = p.ci.tone(), size = 12.sp)
        }
        Label(p.title, weight = FontWeight.SemiBold, lines = 3, size = 14.sp)
        Label(
            p.revision.branch + " → " + p.revision.target,
            lines = 1,
            color = c.accent,
            size = 12.sp,
        )
        Label(
            "@" + p.author + "   ·   " + p.updated.take(10),
            color = c.mute,
            lines = 1,
            size = 12.sp,
        )
        if (link != null) Label(link.title, color = c.mute, lines = 1)
    }
}

@Composable
internal fun Badge(text: String, tint: Color) {
    Label(
        text,
        Modifier.background(tint.copy(alpha = .13f), round(8))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = tint,
        weight = FontWeight.SemiBold,
        size = 12.sp,
        lines = 1,
    )
}

@Composable
internal fun PullState.tone(): Color =
    when (this) {
        PullState.MERGED -> c.keyword
        PullState.OPEN -> c.ok
        PullState.DRAFT -> c.mute
        PullState.CLOSED -> c.bad
    }

@Composable
internal fun CheckState.tone(): Color =
    when (this) {
        CheckState.PASSED -> c.ok
        CheckState.RUNNING,
        CheckState.QUEUED -> c.warn
        CheckState.FAILED,
        CheckState.CANCELLED -> c.bad
        else -> c.mute
    }
