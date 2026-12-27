// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.git.TaskDiff
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.c

@Composable
internal fun ReviewTask(app: App, view: TaskDiff) {
    val board = app.tasks
    val t = view.task
    val live = board.live(t)
    val chat = live?.chat ?: board.jobs.find { it.task == t }?.saved
    WrapRow {
        Action(tr("All tasks", "Все задачи"), Look.QUIET, enabled = !board.busy) {
            board.review = null
            board.error = null
        }
        Action(tr("Compare again", "Сравнить заново"), enabled = !board.busy) { board.inspect(t) }
    }
    Label(chat?.title ?: t.title, weight = FontWeight.Bold)
    Label(tr("Compared with base", "Сравнение с основой") + "  " + t.base, color = c.mute)
    val from = t.branch + "  (" + view.source.take(12) + ")"
    val to = view.targetBranch + "  (" + view.target.take(12) + ")"
    Card(c.line) {
        Label("$from   →   $to", weight = FontWeight.SemiBold)
        Label(t.repository, color = c.mute)
        when {
            view.dirty -> {
                Label(
                    tr(
                        "Changes are still in the task folder. Review and commit the files you want to keep.",
                        "Изменения пока в папке задачи. Проверьте их и сделайте коммит нужных файлов.",
                    )
                )
                Action(tr("Open Commit", "Открыть «Коммит»"), enabled = !board.busy) {
                    board.open(t) { app.side = Side.COMMIT }
                }
            }
            view.integrated -> {
                Label(
                    tr(
                        "Already merged. You can keep the folder or remove it separately if clean.",
                        "Изменения уже перенесены. Папку можно оставить или отдельно удалить, если она чистая.",
                    ),
                    color = c.accent,
                )
                if (live != null)
                    Action(tr("Close task folder", "Закрыть папку задачи"), enabled = !board.busy) {
                        board.close()
                        app.closeProject(live)
                    }
                else if (board.removing != t)
                    Action(tr("Remove folder…", "Удалить папку…"), enabled = !board.busy) {
                        board.removing = t
                    }
                else {
                    Label(
                        tr(
                            "Only this folder will be removed. The branch will remain.",
                            "Будет удалена только эта папка. Ветка сохранится.",
                        ) + "\n" + t.path,
                        color = c.warn,
                    )
                    WrapRow {
                        Action(
                            tr("Confirm removal", "Подтвердить удаление"),
                            enabled = !board.busy,
                        ) {
                            board.remove(t)
                        }
                        Action(tr("Cancel", "Отмена")) { board.removing = null }
                    }
                }
            }
            view.paths.isEmpty() -> Label(tr("No changes", "Изменений нет"))
            !board.specs.blockers[t.id].isNullOrEmpty() -> {
                Label(
                    tr("Open criteria before merging", "Перед переносом проверьте критерии") +
                        " · " +
                        board.specs.blockers[t.id],
                    color = c.warn,
                )
                Action(tr("Acceptance", "Приёмка"), enabled = !board.busy) {
                    board.specs.open(t, yuphy.desktop.ui.state.SpecTab.CHECKS)
                }
            }
            board.confirming -> {
                Label(
                    tr(
                        "Merge the reviewed commit into the original folder? The task folder stays in place.",
                        "Перенести проверенный коммит в исходную папку? Папка задачи останется на месте.",
                    ),
                    color = c.warn,
                )
                WrapRow {
                    Action(
                        tr("Confirm merge", "Подтвердить слияние"),
                        Look.MAIN,
                        enabled = !board.busy,
                    ) {
                        board.accept(view)
                    }
                    Action(tr("Cancel", "Отмена")) { board.confirming = false }
                }
            }
            else ->
                WrapRow {
                    Action(
                        tr("Merge into", "Перенести в") + " " + view.targetBranch,
                        Look.MAIN,
                        enabled = !board.busy,
                    ) {
                        board.confirming = true
                    }
                    Action(tr("Leave unmerged", "Оставить без слияния"), enabled = !board.busy) {
                        board.review = null
                    }
                }
        }
    }
    ReviewDecision(board, view)
    Label(tr("Files", "Файлы") + "  ·  " + view.paths.size, weight = FontWeight.SemiBold)
    for (path in view.paths) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label(path, Modifier.weight(1f))
            val change = chat?.pendingChanges?.lastOrNull { it.path == path }
            if (change != null)
                Action(tr("Agent edits", "Правки агента"), enabled = !board.busy, small = true) {
                    board.open(t) { w ->
                        val owner = w.chat ?: return@open
                        owner.pendingChanges
                            .firstOrNull { it.run == change.run && it.n == change.n }
                            ?.let { w.changes.compare(owner, it) }
                    }
                }
            Action(tr("Base diff", "От основы"), Look.SOFT, enabled = !board.busy, small = true) {
                board.compare(view, path)
            }
        }
    }
    Divider()
    Label(tr("Command results", "Результаты команд"), weight = FontWeight.SemiBold)
    CommandResults(chat)
}
