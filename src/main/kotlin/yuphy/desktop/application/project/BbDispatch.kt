// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BoundThread
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel

/** A single worker, in an already registered worktree. No implicit chat or file context. */
internal class BbDispatch
private constructor(
    val binding: BbBinding,
    val server: BbServer,
    val revision: Revision,
    val access: Access,
    val prompt: String,
) {
    val job
        get() = revision.task

    val mode = server.permissionMode(access.id(), true)
    private val created = System.nanoTime()
    private val used = AtomicBoolean()

    fun claim() = System.nanoTime() - created < 300_000_000_000L && used.compareAndSet(false, true)

    fun receipt() =
        BbTask().also {
            it.worktree = job.id
            it.execution = UUID.randomUUID().toString()
            it.revision = revision.number
            it.server = server.id
            it.machine = binding.host
            it.project = binding.project
            it.environment = binding.environment
            it.path = binding.folder
            it.branch = job.branch
            it.base = job.base
            it.head = binding.head
            it.agent = server.agent
            it.pick = server.pick
            it.effort = server.effort
            it.access = access.id()
            it.mirror = true
            it.normalMode = mode
            it.evidence = stamp(it)
        }

    // Exclude only observation times. A new thread ID also requires a new receipt.
    fun stamp(task: BbTask) =
        fingerprint(
            listOf(
                binding.copy(checked = ""),
                revision,
                server,
                access,
                task.execution,
                task.thread,
                task.worktree,
                task.server,
                task.machine,
                task.project,
                task.environment,
                task.path,
                task.branch,
                task.base,
                task.head,
                task.agent,
                task.pick,
                task.effort,
                task.access,
                task.revision,
                task.mirror,
                task.normalMode,
            )
        )

    fun verify(app: AppServices, cancel: Cancel, starting: Boolean) {
        val trees = TaskTrees(app, cancel, localOnly = true)
        check(configured(app) && app.environment()["BB_THREAD_ID"].isNullOrBlank()) { changed }
        check(SpecStore(app, job.origin).current(job) == revision) { changedSpec }
        if (starting) {
            check(DependencyStore(app, job.origin).read().plans[job.id]?.staffing == null) {
                tr(
                    "This task has a local assignment. Clear it before choosing bb.",
                    "У задачи есть локальное назначение. Снимите его перед выбором bb.",
                )
            }
            val matrix = DevelopmentChecks(app, trees).inspect(revision, emptyMap())
            check(!matrix.dirty && matrix.head == binding.head) {
                tr(
                    "Review local edits or a changed commit before starting bb.",
                    "Перед запуском bb проверьте местные правки или смену коммита.",
                )
            }
        }
        BbWorkspace(app).requireCurrent(job, server, binding, cancel)
        check(configured(app) && SpecStore(app, job.origin).current(job) == revision) { changed }
        if (starting) trees.clean(job.dir)
    }

    fun configured(app: AppServices) =
        app.settings.value.bb.singleOrNull { it.id == server.id } == server

    companion object {
        val changed
            get() =
                tr(
                    "The task, access or bb connection changed. Verify the original settings.",
                    "Изменились задача, права или подключение bb. Проверьте исходные настройки.",
                )

        fun access(app: AppServices, chat: Chat?): Access? =
            Access.of(chat?.access.orEmpty().ifEmpty { app.settings.value.access })

        fun preview(
            app: AppServices,
            job: WorkTask,
            server: BbServer,
            binding: BbBinding,
            access: Access,
        ): BbDispatch {
            check(access.mayRun()) {
                tr(
                    "bb cannot guarantee read-only access or prohibit commands. Use a local model.",
                    "bb не гарантирует режим «Только чтение» или запрет команд. Выберите локальную модель.",
                )
            }
            check(
                server.mirror &&
                    server.ready &&
                    server.id == binding.connection &&
                    server.machine == binding.host &&
                    job.id == binding.task &&
                    BoundThread.validId(binding.project) &&
                    BoundThread.validId(binding.environment)
            ) {
                changed
            }
            check(
                BoundThread.validId(server.agent) &&
                    server.model.isNotBlank() &&
                    listOf(server.model, server.effort).all {
                        !it.startsWith("-") && it.none(Char::isISOControl) && it.trim() == it
                    }
            ) {
                tr(
                    "Select a specific agent and model in bb settings.",
                    "Выберите конкретного агента и модель в настройках bb.",
                )
            }
            val version =
                checkNotNull(SpecStore(app, job.origin).current(job)) {
                    tr(
                        "Approve the task specification before sending it to bb.",
                        "Перед отправкой в bb утвердите ТЗ задачи.",
                    )
                }
            val spec = version.outline
            check(
                spec.worker in listOf("", server.id + "/" + server.pick) &&
                    spec.team in listOf("", "alone")
            ) {
                tr(
                    "Check the worker in the approved specification. bb runs one agent here.",
                    "Проверьте исполнителя в утверждённом ТЗ. Здесь bb запускает одного агента.",
                )
            }
            check(spec.resources.none { it.audience.includes(false) && it.file.isNotBlank() }) {
                tr(
                    "File context cannot be sent in this mode. Check the specification.",
                    "Этот режим не поддерживает отправку файлового контекста. Проверьте ТЗ.",
                )
            }
            val prompt = version.instruction(0, "") + "\n" + version.brief(false)
            check(SpecPrivacy(app).safe(prompt)) { changedSpec }
            return BbDispatch(binding, server, version, access, prompt).also {
                check(it.configured(app)) { changed }
            }
        }

        fun restore(app: AppServices, task: BbTask, access: Access, cancel: Cancel): BbDispatch {
            check(
                task.open &&
                    task.dispatched &&
                    task.execution.isNotBlank() &&
                    BoundThread.validId(task.thread) &&
                    task.access == access.id() &&
                    !task.fullOnce
            ) {
                changed
            }
            val job = TaskTrees(app, cancel, localOnly = true).read(task.worktree)
            val binding = checkNotNull(BbWorkspace(app).previous(job)) { changed }
            val server =
                checkNotNull(app.settings.value.bb.singleOrNull { it.id == task.server }) {
                    changed
                }
            val plan = preview(app, job, server, binding, access)
            check(task.evidence == plan.stamp(task)) { changed }
            return plan
        }
    }
}
