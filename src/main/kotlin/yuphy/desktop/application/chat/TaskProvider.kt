// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.spec.SpecStore
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.api.*

/** Snapshot shared by the lead and every member, even if the settings change mid-answer. */
internal class TaskProvider(
    private val app: AppServices,
    private val shared: SharedSnapshot? = null,
) : Host by app {
    private val settings = app.settings.value

    override fun taskWorkspace(project: ProjectInfo) = true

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
    ) {
        try {
            val trees = TaskTrees(app)
            val task = trees.read(chat)
            check(task.dir == scope.base) { tr("Wrong task folder", "Неверная папка задачи") }
            trees.verify(task)
            val active = SpecStore(app, task.origin).current(task)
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
)

internal class TaskFailure(text: String) : IOException(text)

internal fun ProjectScope.canRun(chat: Chat): Boolean {
    if (taskId == null) return true
    if (chat.messages.any { it.bbTask?.open == true }) {
        flash(
            tr(
                "Check the previous bb task in Details first.",
                "Сначала проверьте прежнюю задачу bb в подробностях.",
            )
        )
        return false
    }
    val now = services.settings.value
    val team = if (chat.alone) TeamSetup.NONE else now.team(chat.teamId)
    val local = now.connections().filter { it.ready }.map { it.id }
    if (
        chat.id == taskId &&
            chat.connection in local &&
            team.roles().all { it.connection().isEmpty() || it.connection() in local }
    )
        return true
    flash(
        tr(
            "Choose a local agent for chat. Start bb from Tasks → Details.",
            "Для чата выберите местного агента. Запуск bb доступен в разделе «Задачи → Подробности».",
        )
    )
    return false
}
