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
            else tr("This folder is not a git repository.", "Эта папка не git-репозиторий."),
            Modifier.padding(horizontal = 14.dp),
        )
        if (g != null) GitStart(app, w)
        return
    }
    if (g.going != null || g.changes.any { it.isConflict })
        Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) { UnfinishedMerge(app, w) }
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
        Modifier.heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        w.commits.done?.let { Label(it, color = c.ok, size = 12.sp) }
        w.commits.problem?.let { Label(it, color = c.bad, size = 12.sp) }
        if (w.commits.findings.isNotEmpty()) Findings(app, w)
        if (w.commits.asksTaskNumber) TaskNumber(w)
        MessageField(app, w)
        Action(
            w.commits.doing ?: tr("Commit", "Закоммитить"),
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
            tr("Everything is committed.", "Всё закоммичено."),
            Modifier.padding(horizontal = 14.dp),
        )
    else
        Row(Modifier.padding(horizontal = 12.dp)) {
            val all = chosen == g.changes.size
            Tick(
                all,
                tr("$chosen of ${g.changes.size} files", "Файлов: $chosen из ${g.changes.size}"),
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Note(tr("Message", "Сообщение"), Modifier.weight(1f))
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
        Tick(w.commits.isChosen(change), null) { w.commits.choose(change, it) }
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
        Label(
            tr("Look at this before the commit", "Посмотрите перед коммитом"),
            weight = FontWeight.SemiBold,
        )
        val visible = w.commits.findings.take(8)
        for (f in visible.filter { it.kind() != CommitCheck.Kind.CONSOLE }) Column(
            Modifier.fillMaxWidth()
                .press(round(6), Color.Transparent, c.raise) {
                    w.editor.open((w.commits.tree?.root ?: w.base).resolve(f.path()), f.line())
                }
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
            Label(CommitCheck.Kind.CONSOLE.text(), color = c.warn, size = 12.sp)
            Label(file, lines = 2, size = 12.sp)
            WrapRow {
                for (location in locations) {
                    Action(tr("Line ", "Строка ") + location.line(), Look.SOFT, small = true) {
                        w.editor.open(
                            (w.commits.tree?.root ?: w.base).resolve(file),
                            location.line(),
                        )
                    }
                }
            }
        }
        if (w.commits.findings.size > 8)
            Note(
                tr(
                    "and ${w.commits.findings.size - 8} more",
                    "и ещё ${w.commits.findings.size - 8}",
                )
            )
        WrapRow {
            Action(tr("Commit anyway", "Всё равно закоммитить"), small = true) {
                w.commits.commit(true)
            }
            Action(tr("Go back", "Вернуться"), small = true) { w.commits.forgetFindings() }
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
        Action(tr("Open terminal", "Открыть терминал")) { app.bottom = Bottom.TERMINAL }
    }
}
