// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.Revision
import yuphy.desktop.application.spec.SpecStore
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.api.*
import yuphy.engine.common.Cancel

internal fun interface DispatchCheck {
    fun verify(
        task: WorkTask,
        version: Revision?,
        worker: String,
        team: String,
        approved: Boolean,
        stamp: String?,
    )
}

/** Snapshot shared by the lead and every member, even if the settings change mid-answer. */
internal class TaskProvider(
    private val app: AppServices,
    private val shared: SharedSnapshot? = null,
    private val steps: StepPause? = null,
) : Host by app {
    private val settings = app.settings.value

    override fun beforeStep(cancel: Cancel) = steps?.admit(cancel) ?: cancel.check()

    override fun taskWorkspace(project: ProjectInfo) = true

    override fun toolPolicy(project: ProjectInfo) =
        CapabilityPolicy.current(app, project).let {
            if (it.manualServers()) CapabilityPolicy.TASK else it
        }

    override fun gitEnabled(project: ProjectInfo) = app.gitEnabled(project)

    override fun supportsUserQuestions() = app.supportsUserQuestions()

    override fun remembers() = settings.memory

    override fun gitStyle() = settings.gitStyle()

    override fun commandOutput(project: ProjectInfo, text: String) =
        app.commandOutput(project, text)

    override fun projectChanged(project: ProjectInfo) = app.projectChanged(project)

    override fun attention(project: ProjectInfo, text: String) = app.attention(project, text)

    override fun connection(id: String?): ModelConnection {
        val c = settings.connection(id)
        return ModelConnection(settings.config(c)) {
            app.providerKeys.keyFor(c, settings.connections())
        }
    }

    override fun outside(
        project: ProjectInfo,
        chat: Path,
        role: Role,
        access: Access,
        title: String,
        rules: String,
        memory: Path?,
    ): OutsideAgent? = null

    override fun sharedTaskContext(): String {
        val snapshot = shared ?: return ""
        return if (
            snapshot.fresh() && ContextPreference(app, snapshot.task).read() == snapshot.preference
        )
            snapshot.json
        else ""
    }

    private var worker = ""
    private var reviewer = ""

    override fun taskBrief(review: Boolean) = if (review) reviewer else worker

    fun verify(
        scope: ProjectScope,
        chat: String,
        recipient: String = "",
        team: String = "",
        expected: yuphy.desktop.application.spec.Revision? = null,
        head: String = "",
        planStamp: String? = null,
        guard: DispatchCheck,
    ) {
        verifyRoot(
            scope.base,
            chat,
            recipient,
            team,
            expected,
            head,
            planStamp,
            guard,
            TaskTrees(app),
        )
    }

    fun verifyRoot(
        root: Path,
        chat: String,
        recipient: String,
        team: String,
        expected: Revision?,
        head: String,
        planStamp: String?,
        guard: DispatchCheck,
        trees: TaskTrees,
    ) {
        try {
            val task = trees.read(chat)
            check(task.dir == root) { tr("Wrong task folder", "Неверная папка задачи") }
            trees.verify(task)
            val active = SpecStore(app, task.origin).current(task)
            guard.verify(task, active, recipient, team, expected != null, planStamp)
            if (expected != null) {
                check(active == expected && trees.head(task.dir) == head) {
                    yuphy.desktop.application.spec.changedSpec
                }
                trees.clean(task.dir)
            }
            active?.let { version ->
                val target = version.outline
                check(
                    (target.worker.isBlank() || target.worker == recipient) &&
                        (target.team.isBlank() || target.team == team)
                ) {
                    tr(
                        "Choose the model and team approved for this task.",
                        "Выберите модель и команду, утверждённые для этой задачи.",
                    )
                }
                worker = version.brief(false)
                reviewer = version.brief(true)
            }
            check(shared == null || (shared.task == task && sharedTaskContext().isNotEmpty())) {
                tr(
                    "Sharing is off or the preview expired. Review again.",
                    "Общий контекст выключен или снимок устарел. Проверьте его заново.",
                )
            }
        } catch (e: Exception) {
            throw TaskFailure(
                tr("Task cannot start", "Задачу не удалось запустить") + ": " + e.message
            )
        }
    }
}

internal class ApprovedRequest(
    val version: yuphy.desktop.application.spec.Revision,
    val head: String,
    val prompt: String,
    val access: Access,
    val planStamp: String? = null,
    val steps: StepPause? = null,
)

/** A single approved run owns the barrier. Stop wakes the wait through the call's cancellation. */
internal class StepPause {
    @Volatile var held = false

    fun admit(cancel: Cancel) {
        while (held) cancel.sleep(50)
        cancel.check()
    }
}

internal class TaskFailure(text: String) : IOException(text)

internal fun ProjectScope.canRun(chat: Chat, approved: Boolean = false): Boolean {
    val problem = taskProblem(chat, approved) ?: return true
    flash(problem)
    return false
}

internal fun ProjectScope.chatProblem(chat: Chat): String? {
    if (taskId == null) return null
    if (taskId in services.diagnosticTasks)
        return tr(
            "Finish the diagnostic step in this task first.",
            "Сначала завершите исправление по диагностике в этой задаче.",
        )
    if (chat.id != taskId)
        return tr("Reopen the chat for this task.", "Откройте заново чат этой задачи.")
    if (chat.messages.any { it.bbTask?.open == true })
        return tr(
            "Check the previous bb task in Details first.",
            "Сначала проверьте прежнюю задачу bb в подробностях.",
        )
    return null
}

internal fun ProjectScope.taskProblem(chat: Chat, approved: Boolean): String? {
    if (taskId == null) return null
    chatProblem(chat)?.let {
        return it
    }
    val now = services.settings.value
    if (now.connections().none { it.id == chat.connection && it.ready })
        return tr(
            "Choose a local agent for chat. Start bb from Tasks → Details.",
            "Для чата выберите местного агента. Запуск bb доступен в разделе «Задачи → Подробности».",
        )
    if (chat.alone || !now.team) return null
    return now.teamIssue(chat.teamId, approved)?.message
}
