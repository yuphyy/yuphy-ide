// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.common.tr
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.process.Shell

internal enum class TrialCheckState {
    NOT_RUN,
    RUNNING,
    EXITED,
    TIMEOUT,
    CANCELLED,
    ERROR;

    fun label() =
        when (this) {
            NOT_RUN -> tr("Not run", "Не запускалась")
            RUNNING -> tr("Running", "Выполняется")
            EXITED -> tr("Finished", "Завершена")
            TIMEOUT -> tr("Timed out", "Таймаут")
            CANCELLED -> tr("Cancelled", "Отменена")
            ERROR -> tr("No exit code", "Нет кода выхода")
        }
}

internal data class CommandCheck(
    val command: String,
    val state: TrialCheckState = TrialCheckState.NOT_RUN,
    val exitCode: Int? = null,
    val milliseconds: Long? = null,
    val output: String = "",
) {
    val passed
        get() = state == TrialCheckState.EXITED && exitCode == 0
}

internal data class GateReport(
    val id: String,
    val started: String,
    val seconds: Int,
    val commands: List<CommandCheck>,
    val verified: Boolean = false,
    val acceptedAt: String? = null,
) {
    val passed
        get() = verified && commands.isNotEmpty() && commands.all { it.passed }

    fun matches(input: CheckInput) =
        seconds == input.seconds && commands.map { it.command } == input.commands
}

internal data class CheckInput(val commands: List<String>, val seconds: Int) {
    val valid
        get() =
            seconds in 1..3600 &&
                commands.size in 1..12 &&
                commands.all {
                    it.isNotBlank() &&
                        it.length <= 2000 &&
                        it.none { ch -> ch.isISOControl() || ch.category == CharCategory.FORMAT }
                }
}

/** This authority exists only in the process which performed the tests, never in trial.json. */
internal class CheckedTrial private constructor(val result: TrialResult) {
    private var used = false
    private var reviewed = false

    fun review() {
        check(!used && result.state == TrialState.READY && result.checks?.passed == true)
        reviewed = true
    }

    fun invalidate() {
        used = true
    }

    fun consume(input: CheckInput, confirmed: Boolean): TrialResult {
        check(confirmed && !used && reviewed) {
            tr(
                "Review and confirm this exact candidate first.",
                "Сначала проверьте и подтвердите именно этот кандидат.",
            )
        }
        used = true
        check(result.checks?.matches(input) == true) {
            tr(
                "The required checks changed. Rebuild the candidate.",
                "Обязательные проверки изменились. Соберите кандидат заново.",
            )
        }
        return result
    }

    companion object {
        fun run(
            app: AppServices,
            owner: Path,
            trial: TrialResult,
            input: CheckInput,
            confirmed: Boolean,
            cancel: Cancel = Cancel(),
            progress: (GateReport) -> Unit = {},
        ): CheckedTrial {
            check(confirmed && input.valid) {
                tr(
                    "Confirm the required commands first.",
                    "Сначала подтвердите обязательные команды.",
                )
            }
            return CheckedTrial(
                TrialChecks(app, owner, cancel)
                    .run(trial, input.copy(commands = input.commands.toList()), progress)
            )
        }
    }
}

internal fun AppServices.checkAccess(override: String = "") =
    Access.of(override.ifBlank { settings.value.access })?.mayRun() == true

internal fun AppServices.requireTrialAccess(owner: Path, run: TrialResult) {
    check(
        gitEnabled(projects.describe(owner)) &&
            checkAccess() &&
            run.plan.sources.all {
                val task = TaskTrees(this, localOnly = true).read(it.id)
                task.origin == owner &&
                    checkAccess(
                        TaskCatalog(this).history(task).chats.singleOrNull()?.access.orEmpty()
                    )
            }
    ) {
        tr(
            "Enable Git and allow commands for the project and each selected task.",
            "Включите Git и разрешите команды в проекте и каждой выбранной задаче.",
        )
    }
}

internal class TrialChecks(private val app: AppServices, owner: Path, private val cancel: Cancel) {
    private val origin = owner.toRealPath()
    private val storage = TrialStorage(app, origin)
    private val service = TrialIntegration(app, origin, cancel)
    private val keys by lazy {
        val connections = app.settings.value.connections()
        connections
            .map { app.providerKeys.keyFor(it, connections) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun safe(value: String, stream: Secrecy.Masker = Secrecy.Masker()): String {
        val masked = keys.fold(stream.mask(value)) { text, key -> Secrecy.mask(text, key) }
        return masked.replace(
            Regex(
                """(?i)\b(?:password|passwd|bearer|authorization|secret|token|api[ _-]?key)\b\s*[:= ]\s*\S+"""
            ),
            "***",
        )
    }

    internal fun allowed(text: String) = !Secrecy.hasSecret(text) && safe(text) == text

    fun run(trial: TrialResult, input: CheckInput, progress: (GateReport) -> Unit): TrialResult =
        storage.exclusive {
            check(trial.checks?.matches(input) != false) {
                tr(
                    "The required checks changed. Rebuild the candidate.",
                    "Обязательные проверки изменились. Соберите кандидат заново.",
                )
            }
            check(input.commands.all(::allowed)) {
                tr(
                    "Remove secrets from the commands before running.",
                    "Уберите секреты из команд перед запуском.",
                )
            }
            app.requireTrialAccess(origin, trial)
            service.verifyCandidate(trial)
            val folder = Path.of(checkNotNull(trial.folder))
            val items = input.commands.map { CommandCheck(it) }.toMutableList()
            val initial =
                GateReport(
                    UUID.randomUUID().toString(),
                    Instant.now().toString(),
                    input.seconds,
                    items.toList(),
                )
            if (trial.checks != null) storage.history.remember(trial)
            var current = trial
            fun save(verified: Boolean = false) {
                check(storage.read() == current) {
                    tr("Trial record changed.", "Запись проверки изменилась.")
                }
                val report = initial.copy(commands = items.toList(), verified = verified)
                current = storage.save(trial.copy(checks = report))
                progress(report)
            }
            for ((index, check) in items.withIndex()) {
                if (cancel.isCancelled) break
                items[index] = check.copy(state = TrialCheckState.RUNNING)
                save()
                val result = execute(check, folder, input.seconds)
                items[index] = result
                save()
                if (!result.passed) break
                try {
                    service.verifyCandidate(current)
                    app.requireTrialAccess(origin, current)
                } catch (e: Exception) {
                    if (!cancel.isCancelled) {
                        check(storage.read() == current)
                        current = storage.save(current.copy(state = TrialState.STALE))
                    }
                    break
                }
                if (index == items.lastIndex && !cancel.isCancelled) save(verified = true)
            }
            // A cancellation before dispatch must not inherit an earlier successful record.
            if (cancel.isCancelled && current.checks?.id != initial.id) save()
            current
        }

    internal fun execute(
        item: CommandCheck,
        folder: Path,
        seconds: Int,
        observe: ((String) -> Unit)? = null,
    ): CommandCheck {
        val start = System.nanoTime()
        return try {
            val stream = Secrecy.Masker()
            val shell = Shell(app)
            val result =
                shell.run(
                    item.command,
                    folder,
                    app.home.resolve("trial-scripts"),
                    seconds,
                    cancel,
                    null,
                ) {
                    val masked = safe(it, stream)
                    if (observe == null) masked
                    else {
                        observe(masked)
                        ""
                    }
                }
            if (!shell.outputComplete()) observe?.invoke("[…]")
            val timedOut = result.code() == Shell.STOPPED
            item.copy(
                state = if (timedOut) TrialCheckState.TIMEOUT else TrialCheckState.EXITED,
                exitCode = result.code().takeUnless { timedOut },
                milliseconds = result.millis(),
                output = result.text().takeLast(3000),
            )
        } catch (e: Exception) {
            item.copy(
                state =
                    if (cancel.isCancelled || e is Cancel.Cancelled) TrialCheckState.CANCELLED
                    else TrialCheckState.ERROR,
                milliseconds = (System.nanoTime() - start) / 1_000_000,
            )
        }
    }
}
