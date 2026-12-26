// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.io.IOException
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbUsage

/**
 * What servers of bb have told about their limits. The state belongs to the thread of the
 * interface.
 */
class BbUsageStore(
    private val app: AppServices,
    private val background: (() -> Unit) -> Unit,
    private val ui: (() -> Unit) -> Unit,
    private val changed: () -> Unit,
) {
    private val known = HashMap<String, BbUsage>()
    private val asked = HashMap<String, Long>()
    private val wrong = HashMap<String, String>()
    private val busy = HashSet<String>()

    fun of(b: BbServer): BbUsage? = known[b.id]

    fun busy(b: BbServer): Boolean = b.id in busy

    fun problem(b: BbServer): String? = wrong[b.id]

    /**
     * Asks when the last answer is old. [force] asks at once and tells bb to ask the providers
     * themselves.
     */
    fun refresh(b: BbServer, force: Boolean = false) {
        if (!b.ready || b.id in busy) return
        if (!force && System.currentTimeMillis() - (asked[b.id] ?: 0) < OLD) return
        asked[b.id] = System.currentTimeMillis()
        busy.add(b.id)
        changed()
        background {
            var got: BbUsage? = null
            var problem: String? = null
            try {
                got = app.bb.connect(b).use { it.usage(force) }
            } catch (e: IOException) {
                problem = bbProblem(e.message ?: e.toString())
            } catch (e: RuntimeException) {
                app.log("Usage of bb was not read", e)
                problem =
                    tr(
                        "bb gave an answer the program does not understand.",
                        "bb прислал непонятный ответ.",
                    )
            }
            ui {
                busy.remove(b.id)
                if (got != null) known[b.id] = got
                if (problem == null) wrong.remove(b.id) else wrong[b.id] = problem
                changed()
            }
        }
    }

    companion object {
        private const val OLD = 5 * 60_000L
    }
}
