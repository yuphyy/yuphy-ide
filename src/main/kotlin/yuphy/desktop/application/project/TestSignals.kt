// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.io.ByteArrayOutputStream
import java.util.UUID
import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy

internal data class Procedure(
    val command: String,
    val tests: List<String>,
    val outputs: List<String> = emptyList(),
    val seconds: Int = 120,
) {
    val valid
        get() =
            seconds in 1..120 &&
                CheckInput(listOf(command), seconds).valid &&
                tests.size in 1..16 &&
                tests.distinct().size == tests.size &&
                tests.all { it.matches(Regex("""[\p{L}\p{N}_.:#-]{1,100}""")) } &&
                outputs.size <= 16 &&
                outputs.distinct().size == outputs.size &&
                outputs.all {
                    it.length <= 240 &&
                        it.matches(
                            Regex(
                                """(?:build|target|out)/(?:[\p{L}\p{N}_-]+/)*[\p{L}\p{N}_.-]+\.(?:log|xml|txt|class)"""
                            )
                        ) &&
                        !Secrecy.isSecretFile(it)
                }

    fun expand(id: UUID) = command.replace("{run}", id.toString())
}

internal enum class TestSignal {
    PASSED,
    FAILED,
    SKIPPED,
    UNKNOWN;

    fun label() =
        when (this) {
            PASSED -> tr("Passed", "Пройден")
            FAILED -> tr("Failed", "Сбой")
            SKIPPED -> tr("Skipped", "Пропущен")
            UNKNOWN -> tr("Execution unconfirmed", "Выполнение не подтверждено")
        }
}

internal data class TestObservation(val state: TestSignal, val values: String = "")

private const val HALF = 1024 * 1024
private const val CUT = "\n[…]\n"

/**
 * Only freshly emitted records from the selected, trusted runner can identify a test. An echoed
 * command, an old report or a zero process exit is not a test event.
 */
internal class TestSignals(private val procedure: Procedure, private val id: UUID) {
    private val events = mutableMapOf<String, TestObservation>()
    private var uncertain = false
    private var closed = false
    private val head = ByteArrayOutputStream()
    private val tail = ByteArray(HALF)
    private var cursor = 0
    private var size = 0
    private var clipped = false
    private val record =
        Regex("""YUPHY_TEST $id (\S+) (PASS|FAIL|SKIP)( expected=-?\d{1,20} actual=-?\d{1,20})?""")

    @Synchronized
    fun observe(text: String) {
        if (closed) return
        val bytes = text.toByteArray()
        val prefix = minOf(bytes.size, HALF - head.size())
        head.write(bytes, 0, prefix)
        val rest = bytes.size - prefix
        if (rest + size > HALF) clipped = true
        val length = minOf(rest, HALF)
        val first = minOf(length, HALF - cursor)
        bytes.copyInto(tail, cursor, bytes.size - length, bytes.size - length + first)
        bytes.copyInto(tail, 0, bytes.size - length + first)
        size = minOf(HALF, size + length)
        cursor = (cursor + length) % HALF
        if (clipped || text.contains("[…]")) {
            uncertain = true
            return
        }
        for (line in text.lineSequence()) {
            if (!line.startsWith("YUPHY_TEST")) continue
            val match = record.matchEntire(line)
            if (
                match == null || "{run}" !in procedure.command || "YUPHY_TEST" in procedure.command
            ) {
                uncertain = true
                continue
            }
            val (name, result, values) = match.destructured
            val signal =
                when (result) {
                    "PASS" -> TestSignal.PASSED
                    "FAIL" -> TestSignal.FAILED
                    else -> TestSignal.SKIPPED
                }
            if (
                name !in procedure.tests ||
                    events.put(name, TestObservation(signal, values)) != null ||
                    (values.isNotBlank() && signal != TestSignal.FAILED)
            )
                uncertain = true
        }
    }

    @Synchronized
    fun finish(command: CommandCheck): Pair<CommandCheck, Map<String, TestObservation>> {
        closed = true
        val buffer = ByteArrayOutputStream()
        if (clipped) {
            buffer.write(CUT.toByteArray())
            buffer.write(tail, cursor, HALF - cursor)
        }
        buffer.write(tail, 0, if (clipped) cursor else size)
        val text = Secrecy.mask(head.toString(Charsets.UTF_8) + buffer.toString(Charsets.UTF_8))
        val snippet = if (text.length <= 3000) text else text.take(1400) + CUT + text.takeLast(1500)
        val observed =
            procedure.tests.associateWith { name ->
                events[name]?.takeIf {
                    !uncertain &&
                        command.state == TrialCheckState.EXITED &&
                        command.exitCode != null
                } ?: TestObservation(TestSignal.UNKNOWN)
            }
        return command.copy(output = snippet) to observed
    }
}
