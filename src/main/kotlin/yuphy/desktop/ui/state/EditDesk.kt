// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.changedSpec
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.Control
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.llm.LlmException

private fun SpecEditor.openBuffers() =
    task
        ?.let { board.live(it) }
        ?.editor
        ?.tabs
        ?.filterIsInstance<Tab.OpenFile>()
        ?.map { listOf(it, it.file, it.draft, it.draft?.revision, it.draft?.source) }
        .orEmpty()

/** UI state stays on the window thread. Each effect rechecks the live window before proceeding. */
internal class EditDesk(
    private val editor: SpecEditor,
    private val request: CodeRequest,
    private val remembered: MutableState<EditReport?>,
) {
    private val task = request.version.task
    private val app = editor.app
    private val board = editor.board
    private val draft = editor.draft
    private val settings = app.settings
    private val credentials = editor.services.providerKeys.revision
    private var buffers = editor.openBuffers()
    private var token: Cancel? by mutableStateOf(null)
    val busy
        get() = token != null

    var input: Procedure? = null
    private var repair: DiagnosticRepair? = null
    var summary by mutableStateOf<RepairSummary?>(null)
        private set

    val lastRepair
        get() = board.development.lastRepair(request)

    val repairing
        get() = summary?.phase?.let { it != RepairPhase.DONE } == true

    private fun updateRepair() {
        val run = repair ?: return
        summary = run.snapshot()
        if (summary?.phase == RepairPhase.DONE) {
            finished = true
            proposal = null
            board.development.finishRepair(request, run)
        }
    }

    fun nextRepair() {
        val run = repair ?: return
        val format = summary?.phase == RepairPhase.FORMAT
        perform({ run.next(it, format) }) {
            offer = it
            finished = false
        }
    }

    fun previewCheck(input: Procedure, baseline: Boolean, done: (WorkingCheck) -> Unit) {
        val run = repair.takeIf { repairing }
        perform({ run?.preview(it) ?: WorkingCheck.prepare(it, input, baseline) }, done)
    }

    fun runCheck(review: WorkingCheck, done: (WorkingResult) -> Unit) {
        val run = repair.takeIf { repairing }
        perform({ run?.run(it, review, true) ?: review.run(it, true) }, done)
    }

    var offer by mutableStateOf<EditOffer?>(null)
        private set

    var proposal by mutableStateOf<EditProposal?>(null)
        private set

    var report by remembered
        private set

    var note by mutableStateOf("")
        private set

    var finished by mutableStateOf(false)
        private set

    private val readOnly
        get() =
            request.choice.readOnly ||
                request.choice.control == Control.RESTRICTED ||
                request.agent?.profile?.control == Control.RESTRICTED ||
                request.agent?.profile?.edit == false ||
                request.agent?.profile?.role?.let { it != "work" } == true ||
                request.agent?.profile?.maxSteps == 1 ||
                settings.config().maxSteps() <= 1 ||
                !request.access.mayEdit()

    val canRestore
        get() = !readOnly && report?.canUndo == true && !editor.busy && !board.busy

    private fun valid() =
        board.specs.editor === editor &&
            editor.book.active == request.version &&
            !editor.busy &&
            !board.busy &&
            editor.draft == draft &&
            app.settings == settings &&
            board.repository == task.origin &&
            editor.services.providerKeys.revision == credentials &&
            editor.openBuffers() == buffers &&
            !board.unresolved(task) &&
            request.recipients == editor.runSettings.recipients() &&
            request.options == editor.runSettings.options &&
            request.access == editor.runSettings.access &&
            task.id !in board.dependencyReport().blocked

    internal fun <T> perform(run: (EditSession) -> T, done: (T) -> Unit) {
        if (editor.busy || (task.id in editor.services.diagnosticTasks && !repairing)) {
            note =
                tr(
                    "Save drafts and finish running work in this task first.",
                    "Сохраните черновики и завершите текущую работу в этой задаче.",
                )
            return
        }
        if (busy || !valid()) {
            if (!busy && repairing) stop()
            note = changedSpec
            return
        }
        val cancellation = Cancel()
        token = cancellation
        note = ""
        val progress = board.jobs.associate { it.task.id to board.progress(it) }
        val session =
            EditSession(editor.services, request, progress, cancellation) {
                val fresh = CompletableFuture<Boolean>()
                app.ui { fresh.complete(token === cancellation && valid()) }
                fresh.get(10, TimeUnit.SECONDS)
            }
        app.background {
            val outcome = runCatching { run(session) }
            app.ui {
                if (token === cancellation) {
                    token = null
                    if (cancellation.isCancelled || !valid()) repair?.stop()
                    outcome
                        .onSuccess {
                            if (
                                it is EditReport ||
                                    it is WorkingResult ||
                                    valid() && !cancellation.isCancelled
                            )
                                done(it)
                            else {
                                repair?.stop(staleEdit)
                                note = staleEdit
                            }
                        }
                        .onFailure {
                            note =
                                when {
                                    cancellation.isCancelled ->
                                        tr(
                                            "Stopped. Recheck the last edit.",
                                            "Остановлено. Сверьте последнюю правку.",
                                        )
                                    it is IllegalStateException ->
                                        Secrecy.mask(it.message ?: staleEdit)
                                    it is LlmException ->
                                        tr(
                                            "The provider did not complete the request. Review the connection and budget.",
                                            "Провайдер не завершил запрос. Проверьте подключение и бюджет.",
                                        )
                                    else -> staleEdit
                                }
                        }
                    updateRepair()
                }
            }
        }
    }

    fun stop() {
        token?.cancel()
        repair?.stop()
        if (!busy) updateRepair()
    }

    fun prepare(
        plan: CodingPreview,
        format: EditFormat,
        groups: List<List<CodeEvidence>>,
        diagnostic: Boolean = false,
    ) {
        if (repairing) return
        val procedure = input
        perform({ session ->
            val ready = session.prepare(plan, format, groups)
            val run =
                if (diagnostic)
                    DiagnosticRepair(session, ready, checkNotNull(procedure) { repairScope })
                else null
            ready to run
        }) { (ready, run) ->
            if (run != null && !editor.services.diagnosticTasks.add(task.id)) {
                note = staleEdit
            } else {
                offer = ready
                repair = run
            }
        }
    }

    fun submit(text: String?) {
        val pending = offer ?: return
        val run = repair
        perform({ run?.submit(it, pending, text) ?: pending.submit(it, text) }) { proposal = it }
    }

    fun reject() {
        proposal?.reject()
        repair?.stop()
        updateRepair()
        proposal = null
        finished = true
        note = tr("Declined. Files unchanged.", "Отклонено. Файлы не изменены.")
    }

    private fun show(value: EditReport) {
        report = value
        finished = true
        note = value.message.orEmpty()
        board.live(task)?.let { w ->
            w.editor.tabs.filterIsInstance<Tab.OpenFile>().forEach { tab ->
                if (
                    value.states.keys.any { task.dir.resolve(it) == tab.file } &&
                        tab.draft?.let { !it.dirty && !it.saving } == true
                )
                    w.editor.finishEditing(tab)
            }
            w.filesChanged()
        }
        // Refreshing our own clean tabs closes their drafts. Undo starts a new checked action.
        buffers = editor.openBuffers()
    }

    fun apply() {
        val accepted = proposal ?: return
        proposal = null
        finished = true
        val run = repair
        perform(
            { run?.apply(it, accepted, accepted.diff) ?: accepted.apply(it, accepted.diff) },
            ::show,
        )
    }

    fun checkLast() {
        if (busy || repairing || proposal != null) return
        buffers = editor.openBuffers()
        perform({ EditLedger(it.app, task, it.cancel, it.current).inspect() }) {
            report = it
            if (it == null)
                note =
                    tr("No recorded edit for this task.", "В этой задаче нет сохранённой правки.")
        }
    }

    fun restore() {
        val shown = report ?: return
        if (repairing || !canRestore) return
        perform(
            { session ->
                EditLedger(
                        session.app,
                        task,
                        session.cancel,
                        { session.current() && session.currentProfile() },
                    )
                    .undo(shown, request.access)
            },
            ::show,
        )
    }
}
