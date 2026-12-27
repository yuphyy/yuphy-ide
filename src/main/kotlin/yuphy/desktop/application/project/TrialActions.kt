// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Instant
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.common.Secrecy

/** Receipts contain no executable configuration, AI text, command output or authorization. */
internal data class TrialReceipt(
    val trial: String,
    val run: String?,
    val time: String,
    val target: String,
    val commit: String?,
    val sources: List<String>,
    val state: TrialState,
    val verified: Boolean,
    val results: List<String>,
    val labels: List<String>? = null,
)

internal class TrialHistory(private val file: Path, private val app: AppServices) {
    private val invalid
        get() =
            tr(
                "Check trial-history.json before continuing.",
                "Проверьте trial-history.json перед продолжением.",
            )

    fun read(): List<TrialReceipt> {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return emptyList()
        check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) < 1_000_000) { invalid }
        val entries = runCatching {
            Gson()
                .fromJson(Files.readString(file), Array<TrialReceipt>::class.java)
                .toList()
                .onEach {
                    check(
                        it.state in TrialState.entries &&
                            it.target.isNotBlank() &&
                            it.time.isNotBlank()
                    )
                    check(it.sources.all(String::isNotBlank) && it.results.all(String::isNotBlank))
                }
        }
        return checkNotNull(entries.getOrNull()) { invalid }
    }

    fun remember(previous: TrialResult) {
        val checks = previous.checks
        val filter = ContextFilter(app)
        val entry =
            TrialReceipt(
                previous.id,
                checks?.id,
                previous.returnedAt ?: checks?.acceptedAt ?: checks?.started ?: previous.created,
                previous.plan.target.head,
                previous.steps.lastOrNull()?.commit.takeIf {
                    previous.steps.size == previous.plan.sources.size
                },
                previous.plan.sources.map { it.head },
                previous.state,
                checks?.passed == true,
                checks?.commands.orEmpty().map { item ->
                    item.exitCode?.toString()?.takeIf { item.state == TrialCheckState.EXITED }
                        ?: item.state.name
                },
                checks?.commands?.map { item ->
                    if (item.state == TrialCheckState.NOT_RUN) ""
                    else filter.field(item.command, 160)
                },
            )
        val past = read().filterNot { it.trial == entry.trial && it.run == entry.run }
        val json = Gson().toJson(listOf(entry) + past.take(19))
        check(json.toByteArray().size < 1_000_000) { invalid }
        writeAtomically(file, json)
    }
}

internal fun TrialIntegration.returnForChanges(run: TrialResult, confirmed: Boolean): TrialResult =
    storage.exclusive {
        check(confirmed) { tr("Confirm the decision first.", "Сначала подтвердите решение.") }
        verifyCandidate(run)
        token.check()
        storage.save(run.copy(state = TrialState.RETURNED, returnedAt = Instant.now().toString()))
    }

/** Only tasks included before or at the failed step can receive a conflict question. */
internal fun TrialResult.participants() =
    if (state == TrialState.CONFLICT) plan.sources.take(steps.size + 1) else plan.sources

internal fun TrialIntegration.clarification(run: TrialResult, task: WorkTask): String =
    storage.exclusive {
        check(
            run.state in listOf(TrialState.CONFLICT, TrialState.READY, TrialState.RETURNED) &&
                task.origin == origin &&
                task.common == run.plan.common &&
                run.participants().any { it.id == task.id && it.branch == task.branch } &&
                app.gitEnabled(app.projects.describe(origin)) &&
                git.read(task.id) == task &&
                storage.read() == run
        ) {
            tr(
                "Refresh the trial and choose a source task.",
                "Обновите проверку и выберите исходную задачу.",
            )
        }
        if (run.state == TrialState.READY) verifyCandidate(run) else verify(run.plan)
        val filter = ContextFilter(app)
        val conflict = run.state == TrialState.CONFLICT
        val sides = listOf(run.plan.target.branch) + run.participants().map { it.branch }
        val message = buildString {
            appendLine(
                if (conflict)
                    tr(
                        "The changes conflict. Check the following paths in your task.",
                        "Изменения конфликтуют. Проверь следующие пути в своей задаче.",
                    )
                else
                    tr(
                        "Check how your changes work with the other tasks.",
                        "Проверь совместимость своих изменений с остальными задачами.",
                    )
            )
            appendLine(sides.joinToString(" + ") { filter.field(it, 120) }.take(800))
            if (conflict) {
                val paths = filter.paths(run.paths).take(12)
                paths.forEach { appendLine("• " + it) }
                if (paths.size != run.paths.size)
                    appendLine(tr("Some paths omitted.", "Часть путей скрыта."))
            }
            append(
                tr(
                    "Propose a fix for this task only. Wait for confirmation before editing.",
                    "Предложи исправление только для этой задачи. До подтверждения ничего не меняй.",
                )
            )
        }
        check(ReviewPrivacy(app).safe(message)) {
            tr("Check the data for secrets.", "Проверьте данные на наличие секретов.")
        }
        token.check()
        message
    }

internal fun TrialIntegration.localDiff(run: TrialResult): CandidateEvidence =
    storage.exclusive {
        check(app.gitEnabled(app.projects.describe(origin)))
        verifyCandidate(run)
        CandidateDiff(this, ReviewPrivacy(app)).collect(run).also { token.check() }
    }

/** A non-authoritative hint for the UI. The final merge still rechecks every input under lock. */
internal data class TargetCheck(val stale: Boolean = false, val blocker: String? = null)

internal fun TrialIntegration.availability(run: TrialResult): TargetCheck {
    if (run.state !in listOf(TrialState.READY, TrialState.CONFLICT)) return TargetCheck()
    try {
        check(run == storage.read() && run.plan.target in targets())
        if (run.state == TrialState.CONFLICT) return TargetCheck()
        storage.checkTree(run, allowIgnored = run.checks != null)
    } catch (e: Exception) {
        // An unreadable trial cannot authorize a merge.
        token.check()
        return TargetCheck(stale = true)
    }
    val blocker =
        runCatching {
                check(git.branch(origin) == run.plan.target.branch) {
                    tr(
                        "Open the target branch in the original project.",
                        "Откройте целевую ветку в исходном проекте.",
                    )
                }
                git.idle(origin)
                git.clean(origin)
            }
            .exceptionOrNull()
    token.check()
    return TargetCheck(
        blocker =
            blocker?.let {
                Secrecy.mask(
                    it.message ?: tr("Check the target folder.", "Проверьте целевую папку.")
                )
            }
    )
}
