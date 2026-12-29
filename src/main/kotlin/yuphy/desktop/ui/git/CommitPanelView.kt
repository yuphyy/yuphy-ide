// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.GitReadiness
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.WorkingTree
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.PanelHead
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.engine.commit.CommitCheck

/** Uncommitted changes: what goes into a commit and with which message. */
@Composable
internal fun ColumnScope.CommitPanelView(app: App, w: Workspace) {
    app.live()
    if (!w.scope.gitEnabled) {
        PanelHead(tr("Commit", "Коммит")) {}
        GitStart(app, w)
        return
    }
    val g = w.commits.tree
    PanelHead(tr("Commit", "Коммит")) {
        IconButton(Icons.refresh, tr("Refresh", "Обновить"), size = 28) { w.commits.refresh() }
    }
    if (g == null || !g.repository) {
        Note(
            if (g == null) tr("Looking…", "Смотрю…")
            else if (g.unavailable) GitReadiness.UNAVAILABLE.description()
            else GitReadiness.MISSING.description(),
            Modifier.padding(horizontal = 14.dp),
        )
        if (g != null && !g.unavailable) GitStart(app, w)
        return
    }
    if (g.going != null || g.changes.any { it.isConflict })
        Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) { UnfinishedMerge(app, w) }
    Note(g.branch.ifBlank { "HEAD" }, Modifier.padding(horizontal = 14.dp))
    ChooseAll(w, g, w.commits.chosen.size)
    val list = rememberLazyListState()
    Box(Modifier.weight(1f)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(start = 10.dp, end = 6.dp, bottom = 8.dp),
        ) {
            items(g.changes.size, { g.changes[it].path }) { ChangeRow(app, w, g.changes[it]) }
        }
        Scroller(list)
    }
    Column(
        Modifier.weight(1.6f, fill = false)
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        w.commits.done?.let { Label(it, color = c.ok, size = 12.sp) }
        w.commits.problem?.let { Label(it, color = c.bad, size = 12.sp) }
        if (w.commits.findings.isNotEmpty()) Findings(app, w)
        if (w.commits.asksTaskNumber) TaskNumber(w)
        MessageField(app, w)
        val branch = g.branch.ifBlank { "HEAD" }
        Note(tr("Only on local branch $branch", "Только в локальной ветке $branch"))
        if (w.commits.chosen.isEmpty())
            Note(tr("Choose at least one file.", "Отметьте хотя бы один файл."))
        if (w.commits.findings.isEmpty())
            Action(
                w.commits.doing ?: tr("Create commit", "Создать коммит"),
                Look.MAIN,
                Modifier.fillMaxWidth(),
                enabled = w.commits.doing == null && w.commits.chosen.isNotEmpty(),
            ) {
                w.commits.commit()
            }
        if (g.ahead > 0 || w.commits.done != null && g.branch.isNotEmpty())
            Action(
                tr("Push", "Отправить") + if (g.ahead > 0) " ↑${g.ahead}" else "",
                Look.SOFT,
                Modifier.fillMaxWidth(),
                enabled = w.commits.doing == null && w.branches.doing == null,
            ) {
                w.branches.sync.push()
            }
    }
}

@Composable
private fun ChooseAll(w: Workspace, g: WorkingTree, chosen: Int) {
    if (g.changes.isEmpty())
        Note(
            when {
                g.unavailable -> GitReadiness.UNAVAILABLE.description()
                g.unborn ->
                    tr(
                        "No commits yet. Add a file and create the first commit.",
                        "Коммитов пока нет. Добавьте файл и создайте первый коммит.",
                    )
                else -> tr("Everything is committed.", "Всё закоммичено.")
            },
            Modifier.padding(horizontal = 14.dp),
        )
    else
        Row(Modifier.padding(horizontal = 12.dp)) {
            val all = chosen == g.changes.size
            Tick(
                all,
                tr("Selected $chosen of ${g.changes.size}", "Выбрано $chosen из ${g.changes.size}"),
            ) { on ->
                g.changes.forEach { w.commits.choose(it, on) }
            }
        }
}

@Composable
private fun TaskNumber(w: Workspace) {
    Label(
        tr(
            "The branch name has no task number. Enter it, or press the button once more to go without it.",
            "В имени ветки нет номера задачи. Введите его или нажмите кнопку ещё раз, чтобы обойтись без номера.",
        ),
        color = c.warn,
        size = 12.sp,
    )
    var number by remember { mutableStateOf(w.commits.taskNumber) }
    Field(
        number,
        {
            number = it
            w.commits.taskNumber = it
        },
        Modifier.fillMaxWidth(),
        "TASK-123",
    )
}

@Composable
private fun MessageField(app: App, w: Workspace) {
    // Compose can skip this field while the same workspace receives a new message.
    app.live()
    var text by remember(w, w.commits.messageVersion) { mutableStateOf(w.commits.message) }
    WrapRow {
        Note(tr("Message", "Сообщение"))
        if (w.commits.canCancel)
            Action(tr("Stop", "Остановить"), Look.QUIET, small = true) { w.commits.cancelMessage() }
        else
            Action(
                tr("Write it for me", "Написать за меня"),
                Look.SOFT,
                small = true,
                enabled = w.commits.doing == null && w.selection.canWriteCommits,
            ) {
                w.commits.writeMessage()
            }
    }
    Field(
        text,
        {
            text = it
            w.commits.message = it
        },
        Modifier.fillMaxWidth(),
        tr("What has changed and why", "Что изменилось и зачем"),
        lines = 4,
    )
}

@Composable
private fun ChangeRow(app: App, w: Workspace, change: Change) {
    app.live()
    val p = c
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Tick(w.commits.isChosen(change), null, enabled = w.commits.doing == null) {
            w.commits.choose(change, it)
        }
        Spacer(Modifier.width(4.dp))
        val open = (w.editor.current as? Tab.Compare)?.change?.path == change.path
        Row(
            Modifier.weight(1f)
                .press(
                    round(6),
                    if (open) p.soft else Color.Transparent,
                    if (open) p.soft else p.raise,
                ) {
                    w.compare(change)
                }
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                change.path.substringAfterLast('/'),
                color =
                    if (change.isConflict) p.bad
                    else if (change.isNew) p.ok else if (change.isDeleted) p.mute else p.ink,
                lines = 1,
            )
            Spacer(Modifier.width(7.dp))
            Label(
                change.path.substringBeforeLast('/', ""),
                Modifier.weight(1f),
                color = p.mute,
                size = 12.sp,
                lines = 1,
            )
            if (w.commits.isChosen(change))
                Label(tr("Selected", "Выбрано"), color = p.accent, size = 11.sp)
            Label(change.mark, color = p.mute)
        }
    }
}

@Composable
private fun Findings(app: App, w: Workspace) =
    Column(
        Modifier.fillMaxWidth().border(1.dp, c.warn, round(9)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        app.live()
        val all = w.commits.findings
        val root = w.commits.tree?.root ?: w.base
        val tab = w.editor.current as? Tab.OpenFile
        val index =
            all.indexOfFirst {
                tab != null &&
                    it.line() == tab.line &&
                    root.resolve(it.path()).normalize() == tab.file
            }
        val start = index.coerceAtLeast(0) / 8 * 8
        val visible = all.drop(start).take(8)
        fun jump(i: Int) {
            val target = all[Math.floorMod(i, all.size)]
            w.editor.open(root.resolve(target.path()), target.line())
        }
        if (all.size > 1)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action(tr("Previous", "Назад"), Look.QUIET, small = true) {
                    jump(if (index < 0) all.lastIndex else index - 1)
                }
                Note("${if (index < 0) "–" else (index+1).toString()}/${all.size}")
                Action(tr("Next", "Далее"), Look.QUIET, small = true) { jump(index + 1) }
            }
        for (f in visible.filter { it.kind() != CommitCheck.Kind.CONSOLE }) Column(
            Modifier.fillMaxWidth()
                .press(round(6), Color.Transparent, c.raise) { jump(start + visible.indexOf(f)) }
                .padding(3.dp)
        ) {
            Label(
                f.kind().text(),
                color =
                    if (f.kind() == CommitCheck.Kind.TODO || f.kind() == CommitCheck.Kind.DEBUG)
                        c.warn
                    else c.bad,
                size = 12.sp,
            )
            Label(
                f.path().substringAfterLast('/') +
                    (if (f.line() > 0) ":" + f.line() else "") +
                    if (f.text().isEmpty()) "" else "  " + f.text(),
                size = 12.sp,
                lines = 2,
            )
        }
        for ((file, locations) in
            visible.filter { it.kind() == CommitCheck.Kind.CONSOLE }.groupBy { it.path() }) {
            val count =
                yuphy.desktop.common.count(
                    locations.size,
                    "output line",
                    "output lines",
                    "строка вывода",
                    "строки вывода",
                    "строк вывода",
                )
            Label("$file · $count", weight = FontWeight.SemiBold, size = 12.sp)
            Note(
                tr(
                    "Keep these messages if users need them.",
                    "Если эти сообщения нужны пользователю, их можно оставить.",
                )
            )
            WrapRow {
                for (location in locations) Action(
                    tr("Line ", "Строка ") + location.line(),
                    if (all.getOrNull(index) == location) Look.MAIN else Look.SOFT,
                    small = true,
                ) {
                    jump(start + visible.indexOf(location))
                }
            }
        }
        WrapRow {
            if (w.commits.blocked)
                Note(
                    tr(
                        "Resolve blocking issues before committing.",
                        "Сначала устраните блокирующие замечания.",
                    ),
                    color = c.bad,
                )
            else
                Action(
                    tr("Create commit anyway", "Всё равно создать коммит"),
                    Look.MAIN,
                    small = true,
                    lines = 2,
                    enabled = w.commits.doing == null,
                ) {
                    w.commits.commit(true)
                }
            Action(
                tr("Back to selection", "Вернуться к выбору"),
                small = true,
                enabled = w.commits.doing == null,
            ) {
                w.commits.forgetFindings()
            }
        }
    }

@Composable
private fun GitStart(app: App, w: Workspace) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!w.scope.gitEnabled) {
            Label(tr("Git is off", "Git выключен"), weight = FontWeight.SemiBold)
            Note(
                tr(
                    "Enable status checks and Git tools for this folder. The IDE remembers your choice. This does not create a repository or a commit.",
                    "Включите проверку изменений и инструменты Git для этой папки. IDE запомнит выбор. Репозиторий и коммит автоматически не создаются.",
                )
            )
            Action(tr("Enable Git for this folder", "Включить Git для папки"), Look.MAIN) {
                app.update { it.copy(gitProjects = it.gitProjects + w.project.key()) }
                w.refreshGit()
            }
        }
        Label(tr("In the terminal", "В терминале"), weight = FontWeight.SemiBold)
        Note(
            tr(
                "Use git init only for a new repository. Skip it for an existing project.",
                "Выполните git init только для нового репозитория. В существующем пропустите этот шаг.",
            )
        )
        Label("git status")
        Note(
            tr(
                "Check the changes. Select just the files you want in Commit.",
                "Проверьте изменения. В разделе «Коммит» отметьте только нужные файлы.",
            )
        )
        Action(
            if (app.bottom == Bottom.TERMINAL) tr("Focus terminal", "Перейти в терминал")
            else tr("Open terminal", "Открыть терминал")
        ) {
            app.focusTerminal(w)
        }
    }
}
