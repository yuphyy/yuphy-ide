// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicLong
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.common.Secrecy

internal class SpecDesk(val app: App, val board: TaskBoard) {
    var editor by mutableStateOf<SpecEditor?>(null)
    var info by mutableStateOf<Map<String, SpecSummary>>(emptyMap())
    var trialBlock by mutableStateOf<String?>(null)
    var trialMatrices by mutableStateOf<List<Matrix>>(emptyList())
    var reading by mutableStateOf(false)
    private var generation = 0

    fun reset() {
        editor = null
        info = emptyMap()
        observe(null)
    }

    fun load(trees: TaskTrees, task: WorkTask): SpecSummary {
        return runCatching {
                val store = SpecStore(app.services, task.origin)
                val updated = store.changeTime(task)
                val book = store.read(task)
                if (book.active == null)
                    return SpecSummary(
                        if (book.draft == null) "" else tr("Draft", "Черновик"),
                        "",
                        true,
                        updated = updated,
                    )
                val m = checkNotNull(SpecificationChecks(app.services, trees).matrix(task))
                val issue =
                    if (m.dirty) tr("Commit changes", "Сохраните изменения в коммите")
                    else m.rows.filter { it.blocks }.joinToString { it.criterion.id }
                SpecSummary(
                    "v" + m.revision.number + " · " + m.progress,
                    issue,
                    !m.dirty && m.blocker.isEmpty(),
                    m.revision.outline.copy(spec = Specification(), resources = emptyList()),
                    m.dirty,
                    store
                        .runs(task)
                        .let { if (it.options == null) store.runs(null) else it }
                        .copy(sessions = emptyList()),
                    m.evidence(),
                    updated,
                )
            }
            .getOrElse {
                SpecSummary(
                    tr("Check specification", "Проверьте ТЗ"),
                    Secrecy.mask(it.message ?: changedSpec),
                    false,
                )
            }
    }

    fun observe(run: TrialResult?) {
        val mark = ++generation
        trialMatrices = emptyList()
        reading = false
        trialBlock = null
        if (run == null || run.state != TrialState.READY || run.plan.specifications.isNullOrEmpty())
            return
        reading = true
        trialBlock = tr("Checking criteria…", "Проверяю критерии…")
        app.background {
            val list = runCatching {
                TrialIntegration(app.services, Path.of(run.plan.repository)).matrices(run)
            }
            app.ui {
                if (generation == mark) {
                    reading = false
                    trialMatrices = list.getOrDefault(emptyList())
                    trialBlock =
                        if (list.isFailure) changedSpec
                        else
                            trialMatrices
                                .filter { it.blocker.isNotEmpty() }
                                .joinToString(" · ") {
                                    it.revision.task.title + " " + it.blocker.joinToString()
                                }
                                .ifBlank { null }
                }
            }
        }
    }

    fun open(
        task: WorkTask?,
        tab: SpecTab = SpecTab.EDITOR,
        trial: TrialResult? = null,
        plan: TaskPlan? = null,
        then: (SpecEditor) -> Unit = {},
    ) {
        val owner = board.repository ?: return
        board.work({ trees ->
            if (task != null) {
                check(task.origin == owner)
                trees.verify(task)
            }
            if (plan != null)
                check(
                    task == null &&
                        !plan.bound &&
                        DependencyStore(app.services, owner).read().plans[plan.id] == plan
                ) {
                    changedSpec
                }
            val store = SpecStore(app.services, owner, plan?.id)
            val book = store.read(task)
            val presets = store.presets()
            val draft =
                book.draft
                    ?: SpecDraft(
                        book.active?.outline
                            ?: Outline(
                                Specification(
                                    task?.title ?: plan?.title.orEmpty(),
                                    task?.goal ?: plan?.goal.orEmpty(),
                                ),
                                presets.profiles["project"].orEmpty(),
                            )
                    )
            val instance =
                SpecEditor(
                    this,
                    task,
                    owner,
                    book,
                    draft,
                    presets,
                    Materials(app.services, owner).skills(),
                    trial,
                    plan,
                )
            instance.runSettings.load(store)
            if (task != null && book.active != null) instance.refresh(trees)
            instance
        }) {
            it.tab = tab
            editor = it
            then(it)
        }
    }

    fun back() {
        val e = editor ?: return
        board.work({ trees ->
            if (e.modified) e.flush()
            e.task?.let { load(trees, it) }
        }) {
            editor = null
            if (it != null && e.task != null) {
                info = info + (e.task.id to it)
            }
            if (e.trial != null) {
                if (board.dashboard.shown && !board.trials.shown) board.dashboard.open()
                else observe(e.trial)
            }
            board.overlaps.start()
        }
    }
}

internal class SpecEditor(
    val desk: SpecDesk,
    val task: WorkTask?,
    val owner: Path,
    book: Notebook,
    initial: SpecDraft,
    presets: Presets,
    val skills: List<Resource>,
    val trial: TrialResult?,
    val plan: TaskPlan? = null,
) {
    val app = desk.app
    val board = desk.board
    val runSettings = RunSettings(this)
    val workingHistory = mutableStateListOf<WorkingResult>()
    val services = app.services
    private val store = SpecStore(services, owner, plan?.id)
    private val materials = Materials(services, owner)
    var book by mutableStateOf(book)
    var presets by mutableStateOf(presets)
    var draft by mutableStateOf(initial)
        private set

    val outline
        get() = draft.outline

    val doc
        get() = outline.spec

    var tab by mutableStateOf(SpecTab.EDITOR)
    var entry by
        mutableStateOf(
            if (initial.raw != null) Entry.MARKDOWN
            else if (initial.outline.spec.title.isBlank()) Entry.WORDS else Entry.FORM
        )
    var modified = false
    var saving by mutableStateOf(false)
    var draftSaved by mutableStateOf(false)
        private set

    private val sequence = AtomicLong()
    var approving by mutableStateOf(false)
    var matrix by mutableStateOf<Matrix?>(null)
    var warning by mutableStateOf<String?>(null)
    var offer by mutableStateOf<SpecPreview?>(null)
    var proposals by mutableStateOf<List<Proposal>>(emptyList())
    var model by mutableStateOf<Reviewer?>(null)
    val choices
        get() = app.settings.reviewersForTrial()

    val busy
        get() = task?.let { board.development.busy(it) || board.live(it)?.inUse == true } == true

    fun refresh(trees: TaskTrees) {
        val job = task ?: return
        val result = runCatching { SpecificationChecks(services, trees).matrix(job, trial) }
        matrix = result.getOrNull()
        warning = result.exceptionOrNull()?.message
    }

    fun change(value: SpecDraft) {
        if (board.busy) return
        modified = true
        draft = value
        approving = false
        offer = null
        board.error = null
        val number = sequence.incrementAndGet()
        draftSaved = false
        saving = true
        app.background {
            val saved = runCatching {
                synchronized(SpecStore.lock) {
                    if (sequence.get() == number) store.draft(task, value)
                }
            }
            app.ui {
                if (sequence.get() == number && desk.editor === this) {
                    saving = false
                    draftSaved = saved.isSuccess
                    saved.exceptionOrNull()?.let {
                        board.error = Secrecy.mask(it.message ?: changedSpec)
                    }
                }
            }
        }
    }

    fun leaveWithoutSaving() {
        sequence.incrementAndGet()
        modified = false
        desk.back()
    }

    fun flush() {
        synchronized(SpecStore.lock) {
            sequence.incrementAndGet()
            if (
                task != null &&
                    book.active == null &&
                    book.draft == null &&
                    draft == SpecDraft(Outline(Specification(task.title, task.goal)))
            )
                return
            store.draft(task, draft)
        }
    }

    fun set(outline: Outline) = change(draft.copy(outline = outline))

    fun edit(spec: Specification) =
        change(draft.copy(outline = outline.copy(spec = spec), raw = null))

    fun parse() {
        runCatching {
                val value = TaskMarkdown.parse(checkNotNull(draft.raw))
                val parsed =
                    value.copy(
                        lastRequirement = maxOf(doc.lastRequirement, value.lastRequirement),
                        lastCriterion = maxOf(doc.lastCriterion, value.lastCriterion),
                    )
                check(TaskMarkdown.parse(TaskMarkdown.render(parsed)) == parsed) { changedSpec }
                edit(parsed)
                entry = Entry.FORM
            }
            .onFailure {
                board.error =
                    if (it is IllegalArgumentException)
                        tr(
                            "Check the document, IDs and criteria. Original retained.",
                            "Проверьте документ, ID и критерии. Оригинал сохранён.",
                        )
                    else it.message ?: changedSpec
            }
    }

    fun importTask(path: Path) {
        board.work({ materials.importTask(path) }) {
            change(draft.copy(raw = it))
            entry = Entry.MARKDOWN
        }
    }

    fun export(path: Path) {
        val text = draft.raw ?: TaskMarkdown.render(doc)
        board.work({ materials.export(path, text) }) {
            app.flash(tr("Saved a copy", "Копия сохранена"))
        }
    }

    fun attach(path: Path) {
        board.work({ materials.file(path) }) { add(it) }
    }

    fun add(r: Resource) = set(outline.copy(resources = outline.resources + r))

    fun template(name: String) {
        val spec = doc
        board.work({
            store.template(name, spec)
            store.presets()
        }) {
            presets = it
        }
    }

    fun profile(key: String) {
        val current = outline.resources.filter { it.skill }
        board.work({
            store.profile(key, current)
            store.presets()
        }) {
            presets = it
        }
    }

    fun approve(start: Assignment? = null) {
        if (plan != null || board.busy || busy || !approving || draft.raw != null || trial != null)
            return
        if (runSettings.teamIssue(outline) != null) return
        val newTask = task == null
        val branch = board.branch
        val base = board.base
        val scope = board.scope
        val data = outline
        val options = runSettings.options
        val recipients = runSettings.recipients()
        board.work({ trees ->
            flush()
            if (newTask) store.validate(data)
            val job =
                task ?: trees.create(owner, base, data.spec.title, data.spec.goal, branch, scope)
            if (newTask) store.draft(job, draft)
            store.approve(job, data, book.active?.key, true)
            if (options.valid) store.options(job, options, recipients)
            if (newTask) store.draft(null, null)
            job
        }) { job ->
            approving = false
            desk.editor = null
            board.creating = false
            board.review = null
            board.approved(job, newTask)
            desk.open(job, SpecTab.RUN) { editor ->
                if (start != null) {
                    editor.runSettings.worker = start.worker
                    editor.runSettings.reviewer = start.reviewer
                    editor.runSettings.team = start.team
                    editor.runSettings.start(start)
                }
            }
        }
    }

    fun preview(planning: Boolean = false, worker: Boolean = false) {
        val target = model ?: return
        val text = draft.request
        val spec = doc
        val current = matrix
        board.work({
            val client = SpecAssistant(services, it)
            if (planning) client.plan(target, text, spec)
            else client.review(target, checkNotNull(current), worker)
        }) {
            offer = it
        }
    }

    fun send() {
        val preview = offer ?: return
        offer = null
        board.work({ trees -> runCatching { SpecAssistant(services, trees).send(preview) } }) {
            outcome ->
            outcome.fold(
                { proposals = it.suggestions },
                { board.error = Secrecy.mask(it.message ?: changedSpec) },
            )
            if (preview.matrix != null) reload()
        }
    }

    fun reload() {
        val job = task ?: return
        val error = board.error
        board.work({ trees ->
            runSettings.refresh(store) to
                (store.read(job) to SpecificationChecks(services, trees).matrix(job, trial))
        }) { (history, it) ->
            runSettings.history = history
            book = it.first
            matrix = it.second
            board.error = error
            desk.observe(trial)
        }
    }

    fun manual(c: Criterion, pass: Boolean, note: String) {
        val current = matrix ?: return
        if (busy) return
        board.work({ SpecificationChecks(services, it).manual(current, c, pass, note) }) {
            reload()
        }
    }

    fun execute(c: Criterion, command: String) {
        val current = matrix ?: return
        val job = task ?: return
        if (busy) return
        val access = board.live(job)?.selection?.access.orEmpty()
        board.work({ SpecificationChecks(services, it).test(current, c, command, access, true) }) {
            reload()
        }
    }
}
