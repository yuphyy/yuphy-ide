// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.spec.SpecPrivacy
import yuphy.desktop.common.tr

internal val invalidProcedure
    get() =
        tr(
            "Enter a single command without secrets, 1–16 distinct test IDs and only allowed outputs.",
            "Укажите одну команду без секретов, от 1 до 16 разных ID тестов и только допустимые выходные файлы.",
        )

internal enum class WorkingFinding {
    ENVIRONMENT,
    COMPILER,
    TEST,
    PROCESS,
    PARTIAL,
    INCONCLUSIVE,
    PASSED;

    fun label() =
        when (this) {
            ENVIRONMENT ->
                tr(
                    "Check the SDK, dependencies and environment.",
                    "Проверьте SDK, зависимости и окружение.",
                )
            COMPILER ->
                tr(
                    "Check the compiler error and the actual declaration.",
                    "Сверьте ошибку компилятора с реальным объявлением.",
                )
            TEST ->
                tr("A test failed. Review the failed case.", "Тест упал. Проверьте этот случай.")
            PROCESS -> tr("Command failed. Inspect the output.", "Ошибка команды. Проверьте вывод.")
            PARTIAL ->
                tr(
                    "Some tests are unconfirmed. Check the runner.",
                    "Выполнение части тестов не подтверждено. Проверьте запуск.",
                )
            INCONCLUSIVE ->
                tr(
                    "No reliable result. Review before retrying.",
                    "Достоверного результата нет. Проверьте перед повтором.",
                )
            PASSED ->
                tr(
                    "Selected tests passed for this snapshot.",
                    "Выбранные тесты пройдены для этого снимка.",
                )
        }
}

internal data class WorkingNote(
    val criterion: String,
    val version: String,
    val address: String?,
    val symbol: String?,
    val problem: WorkingFinding,
    val exit: Int?,
    val tests: Map<String, TestObservation>,
)

internal class WorkingResult(
    val id: UUID,
    val time: String,
    val criterion: String,
    val version: WorkingVersion,
    val checked: WorkingVersion?,
    val command: CommandCheck,
    val tests: Map<String, TestObservation>,
    val baseline: Boolean,
    val environment: Boolean,
    val compiler: Boolean,
) {
    val verified
        get() = checked != null && version.sameInputs(checked)

    val finding
        get() =
            when {
                !verified || command.state != TrialCheckState.EXITED || command.exitCode == null ->
                    WorkingFinding.INCONCLUSIVE
                !command.passed && environment -> WorkingFinding.ENVIRONMENT
                !command.passed && compiler -> WorkingFinding.COMPILER
                tests.values.any { it.state == TestSignal.FAILED } -> WorkingFinding.TEST
                !command.passed -> WorkingFinding.PROCESS
                tests.isEmpty() || tests.values.any { it.state != TestSignal.PASSED } ->
                    WorkingFinding.PARTIAL
                else -> WorkingFinding.PASSED
            }

    fun comparable(previous: WorkingResult) =
        previous.verified &&
            previous.version.profile == version.profile &&
            previous.version.head == version.head &&
            previous.version.candidate == version.candidate &&
            previous.version.runner == version.runner &&
            previous.version.controls == version.controls &&
            previous.version.shell == version.shell

    fun difference(name: String, origin: WorkingResult?): String {
        if (baseline) return tr("Baseline", "До правки")
        if (origin == null || !origin.baseline || !comparable(origin))
            return tr("No matching baseline", "Нет исходного прогона")
        val initial = origin.tests[name]
        val current = tests[name]
        return when {
            !verified ||
                initial == null ||
                current == null ||
                listOf(initial.state, current.state).any {
                    it == TestSignal.SKIPPED || it == TestSignal.UNKNOWN
                } -> tr("Origin unknown", "Причина не установлена")
            origin.version.inputs == version.inputs && initial != current ->
                tr("Inconsistent results", "Результаты расходятся")
            initial.state == TestSignal.FAILED && current.state == TestSignal.PASSED ->
                tr("Now passing", "Теперь проходит")
            initial.state == TestSignal.FAILED && initial == current ->
                tr("Failed before too", "Падал и до правки")
            initial.state == TestSignal.FAILED -> tr("Different failure", "Сбой изменился")
            current.state == TestSignal.FAILED -> tr("New failure", "Новый сбой")
            else -> tr("Passed before too", "Проходил и до правки")
        }
    }
}

/** A preview grants no authority. Consume the exact confirmed command once, even on denial. */
internal class WorkingCheck
private constructor(
    val procedure: Procedure,
    val baseline: Boolean,
    val id: UUID,
    private val request: CodeRequest,
    val version: WorkingVersion,
) {
    val command = procedure.expand(id)
    private val used = AtomicBoolean()

    private fun snapshot(session: EditSession): WorkingVersion {
        check(request == session.request) { staleCheck }
        return WorkingTree(session).snapshot(procedure)
    }

    fun run(session: EditSession, confirmed: Boolean, beforeStart: () -> Unit = {}): WorkingResult {
        check(used.compareAndSet(false, true) && confirmed) { checkDenied }
        val task = session.task
        val cancel = session.cancel
        val app = session.app
        return EditLedger(app, task, cancel, session.current).exclusive {
            val runner = TrialChecks(app, task.origin, cancel)
            val events = TestSignals(procedure, id)
            check(runner.allowed(command) && SpecPrivacy(app).safe(command)) { invalidProcedure }
            check(version == snapshot(session)) { staleCheck }
            val started = Instant.now().toString()
            cancel.check()
            beforeStart()
            val result =
                runner.execute(CommandCheck(command), task.dir, procedure.seconds, events::observe)
            val (process, tests) = events.finish(result)
            val after = runCatching { snapshot(session) }.getOrNull()
            val output = process.output
            WorkingResult(
                id,
                started,
                request.criterion,
                version,
                after,
                process,
                tests,
                baseline,
                process.exitCode in listOf(126, 127, 9009) || missing.containsMatchIn(output),
                compilation.containsMatchIn(output),
            )
        }
    }

    companion object {
        private val missing =
            Regex(
                """(?i)(?:command not found|is not recognized|not recognized as the name|no such file or directory|JAVA_HOME is not set|no JDK|SDK location not found|could not resolve (?:all|dependencies)|connection refused|permission denied)"""
            )
        private val compilation =
            Regex("""(?i)(?:cannot find symbol|unresolved reference|compilation failed)""")

        fun prepare(
            session: EditSession,
            input: Procedure,
            baseline: Boolean = false,
        ): WorkingCheck {
            val procedure =
                input.copy(tests = input.tests.toList(), outputs = input.outputs.toList())
            val id = UUID.randomUUID()
            val privacy = SpecPrivacy(session.app)
            check(
                procedure.valid &&
                    procedure.expand(id).length <= 2000 &&
                    (procedure.outputs + procedure.tests + procedure.command + procedure.expand(id))
                        .all(privacy::safe)
            ) {
                invalidProcedure
            }
            val version = WorkingTree(session).snapshot(procedure)
            check(!baseline || version.clean) {
                tr(
                    "Start the baseline on a clean tree.",
                    "Исходный прогон доступен на чистом дереве.",
                )
            }
            return WorkingCheck(procedure, baseline, id, session.request, version)
        }

        /**
         * Only selected IDs and bounded structured values, never command, logs or review material.
         */
        fun note(session: EditSession, input: Procedure, result: WorkingResult): WorkingNote? {
            if (
                !result.verified ||
                    !input.valid ||
                    result.criterion != session.request.criterion ||
                    result.checked != WorkingTree(session).snapshot(input)
            )
                return null
            val scope = session.request.scope
            val privacy = SpecPrivacy(session.app)
            val address =
                scope.path.takeIf { path ->
                    scope.valid &&
                        sourcePath(path) &&
                        privacy.safe(path) &&
                        TaskTrees(session.app, session.cancel, true)
                            .run(
                                session.task.dir,
                                "--literal-pathspecs",
                                "ls-files",
                                "-z",
                                "--",
                                path,
                            ) == path + "\u0000"
                }
            return WorkingNote(
                result.criterion,
                result.version.inputs,
                address,
                scope.symbol.takeIf { address != null && it.isNotBlank() && privacy.safe(it) },
                result.finding,
                result.command.exitCode,
                result.tests.toMap(),
            )
        }
    }
}
