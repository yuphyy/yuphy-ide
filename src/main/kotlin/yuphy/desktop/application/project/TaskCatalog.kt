// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.*

internal enum class TaskStatus {
    READY,
    RUNNING,
    WAITING,
    DONE,
    FAILED,
    STOPPED;

    fun label() =
        when (this) {
            READY -> tr("Ready", "Готова к запуску")
            RUNNING -> tr("Running", "Выполняется")
            WAITING -> tr("Needs a decision", "Ожидает решения")
            DONE -> tr("Completed", "Завершена")
            FAILED -> tr("Error", "Ошибка")
            STOPPED -> tr("Stopped", "Остановлена")
        }
}

internal fun AnswerPart.failedCommand() =
    command && state !in listOf("run", "wait") && (timedOut || exitCode != 0 || state != "ok")

internal class TaskRow(
    val task: WorkTask,
    val saved: Chat?,
    val problem: String? = null,
    val pulls: List<PullLink> = emptyList(),
    val session: yuphy.desktop.domain.spec.Development? = null,
    val manual: List<LocalPull> = emptyList(),
    val head: String? = null,
) {
    fun status(chat: Chat?, busy: Boolean, waiting: Boolean) =
        taskStatus(chat, busy, waiting, problem)
}

internal fun taskStatus(
    chat: Chat?,
    busy: Boolean,
    waiting: Boolean,
    problem: String?,
): TaskStatus {
    val last = chat?.messages?.lastOrNull { it.workReply }
    return when {
        waiting -> TaskStatus.WAITING
        busy -> TaskStatus.RUNNING
        last?.bbTask?.open == true -> TaskStatus.WAITING
        problem != null -> TaskStatus.FAILED
        last == null -> TaskStatus.READY
        last.stopped || !last.done -> TaskStatus.STOPPED
        last.error != null || last.parts.any { it.failedCommand() } -> TaskStatus.FAILED
        else -> TaskStatus.DONE
    }
}

/** The board has no history store. Closed projects are read without registering them as open. */
internal class TaskCatalog(private val app: AppServices) {
    fun historyPath(task: WorkTask): Path =
        app.dataDir().resolve(app.projects.describe(task.dir).key()).resolve("state.json")

    fun requireFinished(task: WorkTask) {
        check(history(task).chats.none { chat -> chat.messages.any { it.bbTask?.open == true } }) {
            tr(
                "Check the unfinished bb run in the task chat first.",
                "Сначала проверьте незавершённый запуск bb в чате задачи.",
            )
        }
    }

    fun history(task: WorkTask): ChatState {
        val file = historyPath(task)
        if (Files.notExists(file)) return ChatState()
        val state = ChatJson.read(Files.readString(file))
        check(state.chats.all { it.id == task.id } && state.chats.size <= 1) {
            tr(
                "Unexpected task history. Check the project folder.",
                "Неожиданная история задачи. Проверьте папку проекта.",
            )
        }
        return state
    }

    fun rows(trees: TaskTrees, repository: Path, only: Set<String>? = null): List<TaskRow> {
        val links = runCatching { PullLinks(app, repository).read() }.getOrDefault(emptyList())
        val manual =
            runCatching { PlatformRepository(app, repository, trees.cancel).manualLinks() }
                .getOrDefault(emptyList())
        val repos by lazy { PullWorkspace(app, repository, trees.cancel).remotes().map { it.repo } }
        val servers by lazy {
            PlatformRepository(app, repository, trees.cancel).servers().map { it.identity }
        }
        return trees
            .list(repository)
            .filter { only == null || it.id in only }
            .map { task ->
                val head by lazy { trees.head(task.dir) }
                val history = runCatching { history(task).chats.singleOrNull() }
                val failure =
                    history.exceptionOrNull()
                        ?: runCatching { trees.verify(task) }.exceptionOrNull()
                TaskRow(
                    task,
                    history.getOrNull(),
                    failure?.message,
                    links.filter { link ->
                        failure == null &&
                            !link.stale &&
                            link.belongsTo(task) &&
                            runCatching {
                                    val revision = link.revision
                                    head == revision.head &&
                                        revision.repo in repos &&
                                        revision.source in repos
                                }
                                .getOrDefault(false)
                    },
                    runCatching {
                            yuphy.desktop.application.spec
                                .SpecStore(app, repository)
                                .runs(task)
                                .sessions
                                .lastOrNull()
                        }
                        .getOrNull(),
                    manual.filter { item ->
                        failure == null &&
                            item.task == task.id &&
                            item.branch == task.branch &&
                            runCatching { item.head == head && item.identity in servers }
                                .getOrDefault(false)
                    },
                    if (failure == null) runCatching { head }.getOrNull() else null,
                )
            }
    }
}

internal val Workspace.inUse: Boolean
    get() =
        developing ||
            answers.anyBusy ||
            console.busy ||
            commits.doing != null ||
            branches.doing != null ||
            editor.tabs.filterIsInstance<Tab.OpenFile>().any {
                it.draft?.let { draft -> draft.dirty || draft.saving } == true
            }
