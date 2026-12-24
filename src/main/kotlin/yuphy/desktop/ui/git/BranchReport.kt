// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.day
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** What is going on, how it has ended and what is left unfinished. */
@Composable
internal fun BranchReport(app: App, w: Workspace) {
    app.live()
    val p = c
    val b = w.branches
    val doing = b.doing
    val problem = b.problem
    val done = b.done
    val back = b.deleted
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 5.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (doing != null)
            Row(
                Modifier.fillMaxWidth().padding(top = 7.dp, start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(doing, Modifier.weight(1f), color = p.accent, lines = 1)
                Action(tr("Stop", "Остановить"), Look.QUIET, small = true) { b.stop() }
            }
        if (problem != null)
            Column(
                Modifier.padding(top = 7.dp, start = 4.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Label(problem, color = p.bad, size = 12.5.sp)
                if (b.outdated)
                    Action(tr("Update the branch", "Обновить ветку"), Look.SOFT, small = true) {
                        b.sync.update()
                    }
            }
        if (done != null)
            Label(done, Modifier.padding(top = 7.dp, start = 4.dp), color = p.ok, size = 12.5.sp)
        if (back != null && doing == null)
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Note(
                    tr("${back.first} was deleted.", "Ветка ${back.first} удалена."),
                    Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Action(tr("Bring it back", "Вернуть"), small = true) { b.restore() }
            }
        Box(Modifier.padding(top = 4.dp)) { UnfinishedMerge(app, w) }
        val shelf = b.shelved
        if (shelf != null)
            Card(p.line) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        tr(
                            "Changes were put aside on this branch",
                            "В этой ветке отложены правки",
                        ) + ", " + day(shelf.time * 1000),
                        Modifier.weight(1f),
                    )
                    Action(
                        tr("Return them", "Вернуть"),
                        Look.SOFT,
                        small = true,
                        enabled = doing == null,
                    ) {
                        b.unshelve()
                    }
                }
            }
    }
}

private fun joinName(what: String) =
    when (what) {
        "merge" -> tr("A merge is not finished", "Слияние не закончено")
        "rebase" -> tr("A rebase is not finished", "Перенос коммитов (rebase) не закончен")
        else -> tr("$what is not finished", "$what не закончен")
    }

/** A merge or a rebase has stopped at conflicts. */
@Composable
fun UnfinishedMerge(app: App, w: Workspace) {
    app.live()
    val g = w.commits.tree ?: return
    val conflicts = g.changes.count { it.isConflict }
    val what = g.going
    if (what == null && conflicts == 0) return
    val b = w.branches
    val free = b.doing == null && w.commits.doing == null
    Card(c.warn) {
        Label(
            what?.let { joinName(it) } ?: tr("There are conflicts", "Есть конфликты"),
            weight = FontWeight.SemiBold,
        )
        Note(
            if (conflicts == 0) tr("All conflicts are resolved.", "Все конфликты разрешены.")
            else
                count(
                    conflicts,
                    "file has a conflict",
                    "files have conflicts",
                    "файл с конфликтом",
                    "файла с конфликтами",
                    "файлов с конфликтами",
                )
        )
        WrapRow {
            if (conflicts > 0)
                Action(
                    tr("Resolve with the agent", "Разобрать с агентом"),
                    Look.SOFT,
                    small = true,
                    enabled = free && w.selection.hasLocalModel,
                ) {
                    app.showBranches(false)
                    w.answers.submitToLocalModel("/conflicts")
                }
            if (what != null) {
                Action(
                    tr("Finish", "Завершить"),
                    if (conflicts == 0) Look.SOFT else Look.OUTLINE,
                    small = true,
                    enabled = free,
                ) {
                    if (w.editor.current !is Tab.GitFlow) app.showBranches(true)
                    b.proceed(what)
                }
                Action(tr("Cancel it", "Отменить"), small = true, enabled = free) {
                    if (w.editor.current !is Tab.GitFlow) app.showBranches(true)
                    b.askToAbort(what)
                }
            }
        }
    }
}
