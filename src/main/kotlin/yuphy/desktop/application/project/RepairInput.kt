// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.util.concurrent.TimeUnit
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.engine.file.TextFile

internal val repairLimit
    get() =
        tr(
            "Not enough budget for another step and its check. Review the files.",
            "Не хватает лимита на следующий шаг и его проверку. Сверьте файлы.",
        )

internal val noProgress
    get() =
        tr(
            "The same failure or file version appeared again. Compare the changes.",
            "Повторилась причина сбоя или версия файла. Сравните изменения.",
        )

internal val repairScope
    get() =
        tr(
            "Select one implementation line, a single worker and a test command with {run}. Check edit and command access.",
            "Выберите одну строку реализации, одного исполнителя и команду теста с {run}. Проверьте права на запись и запуск.",
        )

internal data class RepairLimits(
    val sends: Int = 6,
    val commands: Int = 5,
    val corrections: Int = 2,
    val seconds: Int = 600,
) {
    init {
        require(sends in 1..6 && commands in 1..5 && corrections in 0..2 && seconds in 1..600)
    }

    val nanos
        get() = TimeUnit.SECONDS.toNanos(seconds.toLong())
}

/** A diagnostic is evidence about one exact version, never authority to write. */
internal class RepairInput(
    val receipt: EditReceipt,
    val note: WorkingNote,
    private val result: WorkingResult,
    private val procedure: Procedure,
) {
    fun verify(session: EditSession, plan: CodingPreview): SourceImage {
        val record = receipt.records.single()
        val source = record.original
        check(
            session.active(plan) &&
                session.currentProfile() &&
                session.request.version.key == receipt.base.revision &&
                session.request.criterion == receipt.criterion &&
                note.address == source.path &&
                WorkingCheck.note(session, procedure, result) == note
        ) {
            staleCheck
        }
        val tree = EditTree(session.app, session.task, session.cancel)
        tree.verify(receipt.base, session.request.access, setOf(source.path))
        tree.tracked(listOf(source.path))
        val latest =
            EditLedger(session.app, session.task, session.cancel, session.current).inspect()
        val image = tree.image(source.path)
        check(
            latest?.receipt == receipt &&
                latest.states.values.single() == EditState.CHANGED &&
                image.stamp == source.copy(id = record.installed, digest = record.expected)
        ) {
            staleEdit
        }
        return image
    }

    fun offer(session: EditSession, original: EditOffer): EditOffer {
        val image = verify(session, original.plan)
        val block = original.envelope.blocks.single()
        val source = ExactSource(image.bytes, block.first, block.first)
        val text = TextFile.decode(image.bytes).text()
        ProtectedLines.checkLines(text, source, text)
        val updated =
            block.copy(version = "V" + image.stamp.digest.take(20), before = source.selection)
        return EditOffer(
            session,
            receipt.base,
            original.plan,
            listOf(ApprovedBlock(image, source, updated)),
            EditEnvelope(EditFormat.MARKERS, listOf(updated)),
            this,
        )
    }
}

internal enum class RepairPhase {
    CHECK,
    SEND,
    REVIEW,
    NEXT,
    FORMAT,
    DONE,
}

internal data class RepairStep(
    val version: String,
    val finding: WorkingFinding,
    val exit: Int?,
    val failures: Map<String, TestObservation>,
)

internal data class RepairSummary(
    val phase: RepairPhase,
    val sends: Int,
    val limit: Int,
    val commands: Int,
    val tokens: Long?,
    val milliseconds: Long,
    val changes: Int,
    val history: List<RepairStep>,
    val message: String,
    val repairs: Int,
    val formats: Int,
    val pasted: Int,
    val cost: Double?,
)

/** Compare only stable, structured evidence. A different compiler line number proves nothing. */
internal fun WorkingNote.failureKey(output: String): String? =
    when {
        exit == null || exit == 0 -> null
        problem == WorkingFinding.COMPILER -> compilerKey(output)
        problem == WorkingFinding.TEST &&
            tests.isNotEmpty() &&
            tests.values.all { it.state in setOf(TestSignal.FAILED, TestSignal.PASSED) } ->
            fingerprint(tests.filterValues { it.state == TestSignal.FAILED }.toSortedMap())
        else -> null
    }

/**
 * Ignore line numbers and temporary prefixes. Never send raw compiler output or trust other files.
 */
private fun WorkingNote.compilerKey(output: String): String? {
    val file = address ?: return null
    val diagnostic =
        Regex(
            """(?i)^(.+?):\d+(?::\d+)?:\s*(?:error:\s*)?(cannot find symbol|unresolved reference)\b(.*)$"""
        )
    val symbolLine = Regex("""(?i)^\s*symbol:\s*(.+)$""")
    val lines = output.replace('\\', '/').lines()
    val failures = sortedSetOf<String>()
    for ((index, line) in lines.withIndex()) {
        val found = diagnostic.matchEntire(line) ?: continue
        val name = found.groupValues[1]
        if (name != file && !name.endsWith("/" + file)) return null
        val signature =
            lines.drop(index + 1).take(4).firstNotNullOfOrNull {
                symbolLine.matchEntire(it)?.groupValues?.get(1)
            }
        failures +=
            fingerprint(
                listOf(found.groupValues[2].lowercase(), found.groupValues[3].trim(), signature)
            )
    }
    return if (failures.isEmpty()) null else fingerprint(failures)
}
