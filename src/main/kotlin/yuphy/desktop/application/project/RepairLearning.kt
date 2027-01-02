// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.engine.llm.ProviderProfile

internal enum class Observation {
    FORMAT,
    ARGUMENTS,
    API,
    SCOPE,
    REPEATED,
    FAILED,
    PASSED;

    fun label() =
        when (this) {
            FORMAT -> tr("Invalid format", "Неверный формат")
            ARGUMENTS -> tr("Invalid tool arguments", "Неверные аргументы инструмента")
            API -> tr("Unverified API", "Неподтверждённый API")
            SCOPE -> tr("Outside the selection", "За пределами выбора")
            REPEATED -> tr("Repeated failure", "Повтор сбоя")
            FAILED -> tr("Test failed", "Тест не пройден")
            PASSED -> tr("Tests passed", "Тесты пройдены")
        }
}

internal data class Comparison(
    val key: String,
    val generation: Long,
    val enabled: Boolean,
    val size: Int,
    val reason: Observation?,
    val failures: Int,
    val sample: Int,
    val successes: Int,
) {
    val limited
        get() = enabled && reason != null

    val canRestore
        get() = limited && successes >= 3
}

/**
 * Session only. Store opaque fingerprints and structured outcomes, never prompts or provider data.
 */
internal class RepairLearning {
    private class Window(val generation: Long) {
        val tasks = linkedMapOf<String, Observation>()
        var reason: Observation? = null
        var failures = 0
        var sample = 0
        var successes = 0
    }

    private var generation = 0L
    private val windows = mutableMapOf<String, Window>()

    fun key(
        project: String,
        identity: ProviderProfile.Identity,
        profile: String?,
        operation: String,
        format: String,
    ): String? {
        if (
            identity.delegated() ||
                !Regex("""-\d{4}-\d{2}-\d{2}$""").containsMatchIn(identity.model())
        )
            return null
        return fingerprint(listOf(project, identity, profile, operation, format))
    }

    @Synchronized
    fun read(key: String): Comparison {
        val window = windows[key]
        val values = window?.tasks?.values.orEmpty().toList()
        return Comparison(
            key,
            window?.generation ?: 0L,
            window != null,
            values.size,
            window?.reason,
            window?.failures ?: 0,
            window?.sample ?: 0,
            window?.successes ?: 0,
        )
    }

    @Synchronized
    fun reset(key: String, enabled: Boolean): Comparison {
        if (enabled) windows[key] = Window(++generation) else windows.remove(key)
        return read(key)
    }

    @Synchronized
    fun record(previous: Comparison, task: String, observation: Observation?) {
        val window = windows[previous.key] ?: return
        if (!previous.enabled || window.generation != previous.generation || observation == null)
            return
        val tasks = window.tasks
        val id = fingerprint(task)
        if (id in tasks) return
        tasks[id] = observation
        if (tasks.size > 5) tasks.remove(tasks.keys.first())
        if (window.reason != null) {
            window.successes =
                if (observation == Observation.PASSED) minOf(3, window.successes + 1) else 0
            return
        }
        if (tasks.size < 3) return
        val group = tasks.values.filter { it != Observation.PASSED }.groupingBy { it }.eachCount()
        val error = group.maxByOrNull { it.value } ?: return
        if (error.value >= 2) {
            window.reason = error.key
            window.failures = error.value
            window.sample = tasks.size
        }
    }

    @Synchronized
    fun restore(shown: Comparison): Comparison {
        val current = read(shown.key)
        if (current != shown || !current.canRestore) return current
        return reset(shown.key, true)
    }
}
