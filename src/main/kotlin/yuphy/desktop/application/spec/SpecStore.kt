// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.spec

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.spec.*

internal fun fingerprint(value: Any): String =
    HexFormat.of()
        .formatHex(MessageDigest.getInstance("SHA-256").digest(Gson().toJson(value).toByteArray()))

internal data class Revision(
    val task: WorkTask,
    val number: Int,
    val outline: Outline,
    val time: String,
    val key: String,
) {
    fun brief(review: Boolean) = outline.brief(task.id, number, review)

    fun stamp(head: String) = key + "@" + head
}

private fun Outline.brief(id: String, number: Int, review: Boolean): String =
    Gson()
        .toJson(
            mapOf(
                "taskId" to id,
                "revision" to number,
                "specification" to spec,
                "materials" to
                    resources
                        .filter { it.audience.includes(review) }
                        .map { mapOf("name" to it.name, "skill" to it.skill, "text" to it.text) },
            )
        )

internal data class Notebook(
    val draft: SpecDraft? = null,
    val versions: List<Revision> = emptyList(),
    val proofs: List<Proof> = emptyList(),
) {
    val active
        get() = versions.lastOrNull()
}

/** Execution preferences are keyed to the exact recipient, outside the approved outline. */
internal data class RunLevel(val recipient: String, val level: String)

internal data class Recipients(
    val worker: String = "",
    val reviewer: String = "",
    val team: String = "alone",
    val workerLevel: RunLevel? = null,
    val reviewerLevel: RunLevel? = null,
)

internal data class RunBook(
    val recipients: Recipients = Recipients(),
    val options: Automation? = null,
    val sessions: List<Development> = emptyList(),
)

internal data class Presets(
    val templates: Map<String, Specification> = emptyMap(),
    val profiles: Map<String, List<Resource>> = emptyMap(),
)

internal val changedSpec
    get() =
        tr(
            "Check the approved task version and refresh.",
            "Проверьте утверждённую версию задачи и обновите данные.",
        )

internal class SpecStore(
    private val app: AppServices,
    owner: Path,
    private val plannedId: String? = null,
) {
    init {
        if (plannedId != null) require(java.util.UUID.fromString(plannedId).toString() == plannedId)
    }

    private val root = owner.toRealPath()
    private val home =
        app.dataDir().resolve(app.projects.describe(root).key()).resolve("specifications")
    private val materials = Materials(app, root)
    private val gson = Gson()
    private val privacy by lazy { SpecPrivacy(app) }

    companion object {
        val lock = Any()
    }

    private fun path(task: WorkTask?): Path {
        if (task != null)
            check(task.origin == root && task.id.matches(Regex("[A-Za-z0-9_-]+"))) { changedSpec }
        check(!Files.isSymbolicLink(home) && !Files.isSymbolicLink(home.parent)) { changedSpec }
        return home.resolve((task?.id ?: plannedId ?: "new") + ".json")
    }

    private fun <T : Any> load(file: Path, empty: T): T {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return empty
        check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) <= 8_000_000) {
            changedSpec
        }
        return checkNotNull(gson.fromJson(Files.readString(file), empty.javaClass)) { changedSpec }
    }

    private fun save(file: Path, data: Any) {
        val text = gson.toJson(data)
        check(text.toByteArray().size <= 8_000_000) {
            tr(
                "Specification storage is full. Export the document.",
                "Хранилище заполнено. Экспортируйте документ.",
            )
        }
        check(!Files.isSymbolicLink(file)) { changedSpec }
        writeAtomically(file, text)
    }

    private fun records(task: WorkTask?) =
        path(task).let { it.resolveSibling("runs-" + it.fileName) }

    fun changeTime(task: WorkTask): String =
        path(task).let {
            if (Files.notExists(it, NOFOLLOW_LINKS)) ""
            else Files.getLastModifiedTime(it, NOFOLLOW_LINKS).toString()
        }

    /** Latest explicit bookmark only. It cannot authorize or resume an action. */
    data class Bookmark(
        val id: String = "",
        val revision: String = "",
        val head: String = "",
        val digest: String = "",
        val time: String = "",
    )

    private fun bookmarkFile(task: WorkTask) = path(task).resolveSibling(task.id + ".preview.json")

    fun bookmark(task: WorkTask): Bookmark? =
        synchronized(lock) { load(bookmarkFile(task), Bookmark()).takeIf { it.id.isNotEmpty() } }

    fun mark(version: Revision, value: Bookmark) =
        synchronized(lock) {
            check(value.revision == version.key && current(version.task) == version) { changedSpec }
            save(bookmarkFile(version.task), value)
        }

    fun runs(task: WorkTask?): RunBook =
        synchronized(lock) {
            val history = load(records(task), RunBook())
            check(
                history.options?.valid != false &&
                    history.sessions.all { it.options.valid && it.turns.isNotEmpty() }
            ) {
                changedSpec
            }
            history
        }

    fun options(task: WorkTask?, value: Automation, recipients: Recipients = Recipients()) =
        synchronized(lock) {
            check(value.valid && privacy.safe(recipients.toString())) { changedSpec }
            save(records(task), runs(task).copy(options = value, recipients = recipients))
        }

    fun journal(task: WorkTask, before: Development?, next: Development, recipients: Recipients) =
        synchronized(lock) {
            val history = runs(task)
            check(
                next.options.valid &&
                    next.turns.isNotEmpty() &&
                    (before == null || history.sessions.lastOrNull() == before)
            ) {
                changedSpec
            }
            check(
                privacy.safe(recipients.toString()) &&
                    next.turns.all { privacy.safe(it.note) && privacy.safe(it.model) }
            ) {
                changedSpec
            }
            val sessions = if (before == null) history.sessions else history.sessions.dropLast(1)
            save(
                records(task),
                history.copy(
                    options =
                        if (before == null || history.options == before.options) next.options
                        else history.options,
                    recipients = if (before == null) recipients else history.recipients,
                    sessions = sessions + next,
                ),
            )
        }

    fun presets(): Presets =
        synchronized(lock) { load(path(null).resolveSibling("presets.json"), Presets()) }

    fun template(name: String, spec: Specification) =
        synchronized(lock) {
            val current = presets()
            spec.issue()?.let { error(it) }
            check(
                name.isNotBlank() &&
                    name !in current.templates &&
                    privacy.safe(gson.toJson(spec)) &&
                    privacy.safe(name)
            ) {
                changedSpec
            }
            save(
                path(null).resolveSibling("presets.json"),
                current.copy(templates = current.templates + (name to spec)),
            )
        }

    fun profile(key: String, skills: List<Resource>) =
        synchronized(lock) {
            val current = presets()
            check(skills.all { it.skill })
            materials.checkCurrent(skills)
            save(
                path(null).resolveSibling("presets.json"),
                current.copy(
                    profiles = current.profiles + (key to skills.map { it.copy(inherited = key) })
                ),
            )
        }

    fun read(task: WorkTask?): Notebook =
        synchronized(lock) {
            val book = load(path(task), Notebook())
            val active = book.active
            if (active != null)
                check(
                    active.task == task &&
                        active.number == book.versions.size &&
                        active.key ==
                            fingerprint(listOf(task, active.outline, active.time, active.number))
                ) {
                    changedSpec
                }
            book
        }

    fun draft(task: WorkTask?, draft: SpecDraft?) =
        synchronized(lock) {
            val book = read(task)
            check(
                draft == null || privacy.safe(gson.toJson(draft)) && privacy.safe(draft.toString())
            ) {
                tr("Remove private data before saving.", "Уберите секреты перед сохранением.")
            }
            save(path(task), book.copy(draft = draft))
        }

    fun validate(outline: Outline, id: String = "0".repeat(36), number: Int = 1) {
        val spec = outline.spec
        spec.issue(true)?.let { error(it) }
        check(TaskMarkdown.parse(TaskMarkdown.render(spec)) == spec) {
            tr(
                "Review the Markdown conversion before approval.",
                "Проверьте преобразование Markdown до утверждения.",
            )
        }
        materials.checkCurrent(outline.resources)
        for (role in listOf(false, true)) {
            val brief = outline.brief(id, number, role)
            check(
                brief.length <= 24000 && privacy.safe(brief) && privacy.safe(outline.toString())
            ) {
                tr(
                    "Remove secrets or shorten each role’s preview to 24,000 characters.",
                    "Удалите секреты или сократите данные для каждой роли до 24 000 знаков.",
                )
            }
        }
    }

    fun approve(task: WorkTask, outline: Outline, prior: String?, confirmed: Boolean): Revision =
        synchronized(lock) {
            check(confirmed) { changedSpec }
            val book = read(task)
            check(book.active?.key == prior && book.draft?.raw == null) { changedSpec }
            TaskTrees(app, localOnly = true).verify(task)
            validate(outline, task.id, book.versions.size + 1)
            val time = Instant.now().toString()
            val number = book.versions.size + 1
            val version =
                Revision(
                    task,
                    number,
                    outline,
                    time,
                    fingerprint(listOf(task, outline, time, number)),
                )
            save(
                path(task),
                book.copy(
                    versions = book.versions + version,
                    draft = book.draft?.copy(outline = outline) ?: SpecDraft(outline),
                ),
            )
            version
        }

    fun current(task: WorkTask): Revision? {
        val book = read(task)
        val revision = book.active ?: return null
        materials.checkCurrent(revision.outline.resources)
        check(
            privacy.safe(revision.outline.toString()) &&
                privacy.safe(revision.brief(false)) &&
                privacy.safe(revision.brief(true))
        ) {
            changedSpec
        }
        return revision
    }

    fun record(version: Revision, items: List<Proof>): Notebook =
        synchronized(lock) {
            val task = version.task
            check(
                current(task) == version &&
                    items.all { item ->
                        item.task == task.id &&
                            item.stamp.startsWith(version.key + "@") &&
                            version.outline.spec.criteria.any { it.id == item.criterion } &&
                            item.detail.isNotBlank() &&
                            privacy.safe(item.detail) &&
                            privacy.safe(item.source)
                    }
            ) {
                changedSpec
            }
            val book = read(task)
            val next = book.copy(proofs = book.proofs + items)
            save(path(task), next)
            next
        }

    fun status(task: WorkTask, head: String): List<Assessment> {
        val version = current(task) ?: return emptyList()
        val history = read(task).proofs
        return version.outline.spec.criteria.map {
            assess(it, history, version.stamp(head), it.integration)
        }
    }

    fun requireReady(task: WorkTask, head: String, preliminary: Boolean) {
        val missing =
            status(task, head).filter { it.blocks && (!preliminary || !it.criterion.integration) }
        check(missing.isEmpty()) {
            tr("Confirm these criteria first", "Сначала подтвердите критерии") +
                " · " +
                missing.joinToString { it.criterion.id }
        }
    }
}
