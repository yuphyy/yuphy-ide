// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.RemovalPlan
import yuphy.desktop.application.project.inUse
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun TaskMenu(board: TaskBoard, task: WorkTask) {
    var open by remember { mutableStateOf(false) }
    val live = board.live(task)
    val archived = task.id in board.dependencies.archived
    Box {
        Action("⋯", Look.SOFT, enabled = !board.busy, small = true) { open = true }
        Menu(
            open && !board.busy,
            { open = false },
            buildList {
                add(
                    Choice(tr("Rename task", "Переименовать задачу")) {
                        board.manage(task, Management.RENAME)
                    }
                )
                if (board.development.busy(task))
                    add(
                        Choice(tr("Stop run", "Остановить запуск")) { board.development.stop(task) }
                    )
                else if (live?.answers?.anyBusy == true)
                    add(Choice(tr("Stop", "Остановить")) { live.answers.stop() })
                if (
                    live != null &&
                        !live.inUse &&
                        !board.unresolved(task) &&
                        !board.development.busy(task)
                )
                    add(
                        Choice(tr("Close task folder", "Закрыть папку задачи")) {
                            board.closeFolder(task)
                        }
                    )
                if (archived)
                    add(
                        Choice(tr("Restore task", "Восстановить задачу")) {
                            board.archive(task, false)
                        }
                    )
                else
                    add(
                        Choice(tr("Archive…", "В архив…")) {
                            board.manage(task, Management.ARCHIVE)
                        }
                    )
                add(
                    Choice(tr("Delete task…", "Удалить задачу…"), danger = true) {
                        board.manage(task, Management.DELETE)
                    }
                )
            },
            toRight = true,
            header = tr("Task actions", "Действия с задачей"),
        )
    }
}

@Composable
internal fun TaskManagement(board: TaskBoard, action: TaskAction) {
    val task = action.task
    val live = board.live(task)
    val plan = board.removal
    val title = board.name(task)
    Label(Secrecy.mask(title), weight = FontWeight.SemiBold)
    Label(task.branch + "  ·  " + task.id.take(8) + "\n" + task.path, color = c.mute)
    val dependents = board.dependencies.links.count { it.predecessor == task.id }
    if (action.kind != Management.RENAME && dependents > 0)
        Label(
            tr("Tasks that will be blocked", "Зависимых задач, которые останутся заблокированы") +
                " · " +
                dependents,
            color = c.warn,
        )
    when {
        action.kind == Management.RENAME -> {
            var name by remember(task) { mutableStateOf(title) }
            Label(
                tr(
                    "Task name on this board. The approved specification and chat stay unchanged.",
                    "Название на панели задач. Утверждённое ТЗ и чат сохранятся без изменений.",
                )
            )
            Field(
                name,
                { name = it.take(120) },
                Modifier.fillMaxWidth(),
                tr("Task name", "Название задачи"),
            )
            Action(
                tr("Save name", "Сохранить название"),
                Look.MAIN,
                enabled = !board.busy && name.isNotBlank(),
            ) {
                board.rename(task, name)
            }
        }
        live?.inUse == true || board.development.busy(task) ->
            Label(
                tr(
                    "Stop the run, finish pending operations and save edits first.",
                    "Остановите запуск, завершите операции и сохраните правки.",
                ),
                color = c.warn,
            )
        board.unresolved(task) ->
            Label(
                tr(
                    "Check the unfinished bb run in the task chat first.",
                    "Сначала проверьте незавершённый запуск bb в чате задачи.",
                ),
                color = c.warn,
            )
        live != null -> {
            Label(
                tr(
                    "Close the folder in the IDE to continue. Files stay on disk.",
                    "Чтобы продолжить, закройте папку в IDE. Файлы останутся на диске.",
                )
            )
            Action(
                tr("Close task folder", "Закрыть папку задачи"),
                Look.SOFT,
                enabled = !board.busy,
            ) {
                board.closeFolder(task)
            }
        }
        action.kind == Management.ARCHIVE -> ArchiveTask(board, task)
        plan != null -> DeleteTask(board, plan)
        !board.busy ->
            Action(tr("Check again", "Проверить ещё раз")) { board.manage(task, action.kind) }
    }
    Action(tr("Cancel", "Отмена"), enabled = !board.busy) { board.close() }
}

@Composable
private fun ArchiveTask(board: TaskBoard, task: WorkTask) {
    Label(
        tr(
            "Keep the folder, local branch and chat. You can restore this task from the board.",
            "Папка, локальная ветка и переписка сохранятся. Восстановить задачу можно на панели.",
        )
    )
    Action(tr("Archive task", "В архив"), Look.SOFT, enabled = !board.busy) {
        board.archive(task, true)
    }
}

@Composable
private fun DeleteTask(board: TaskBoard, plan: RemovalPlan) {
    val task = plan.task
    var branch by remember(plan) { mutableStateOf(false) }
    var chat by remember(plan) { mutableStateOf(false) }
    Label(
        tr(
            "Delete this task and its clean folder? This cannot be undone.",
            "Удалить задачу и её чистую папку? Это действие нельзя отменить.",
        ),
        color = c.warn,
    )
    Label(tr("Task commit", "Коммит задачи") + " · " + plan.head.take(12), color = c.mute)
    Tick(
        branch,
        tr("Also delete local branch", "Также удалить локальную ветку") + " " + task.branch,
        enabled = plan.merged && !board.busy,
    ) {
        branch = it
    }
    if (!plan.merged)
        Note(
            tr(
                "The original project needs a local branch containing these commits before you can delete this branch.",
                "Ветка останется. Для удаления откройте в исходном проекте другую локальную ветку с этими коммитами.",
            )
        )
    if (plan.history != null) {
        Tick(
            chat,
            tr("Also delete saved chat messages", "Также удалить сохранённую переписку"),
            enabled = !board.busy,
        ) {
            chat = it
        }
        Note(
            tr(
                "Attachments and specification records stay on disk. A retained chat stays on disk without a task card.",
                "Вложения и записи ТЗ останутся на диске. Сохранённая переписка останется на диске без карточки задачи.",
            )
        )
    }
    WrapRow {
        Action(tr("Delete task and folder", "Удалить задачу и папку"), enabled = !board.busy) {
            board.remove(plan, branch, chat)
        }
        if (task.id !in board.dependencies.archived)
            Action(
                tr("Keep folder and archive…", "Сохранить папку и отправить в архив…"),
                Look.SOFT,
                enabled = !board.busy,
            ) {
                board.manage(task, Management.ARCHIVE)
            }
    }
}
