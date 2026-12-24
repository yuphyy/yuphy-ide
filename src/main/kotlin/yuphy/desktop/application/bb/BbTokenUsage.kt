// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import yuphy.desktop.common.event
import yuphy.desktop.common.text

/**
 * bb reports thread counters repeatedly. The first last/total pair separates this answer from
 * history.
 */
internal class BbTokenUsage {
    private val base = HashMap<String, Long>()
    private var started = false
    private var partial = false

    fun read(usage: JsonObject, continued: Boolean): JsonObject? {
        val total = usage.get("total") as? JsonObject
        val last = usage.get("last") as? JsonObject
        fun delta(key: String): Long? {
            val cumulative = total?.counter(key)
            val recent = last?.counter(key)
            if (cumulative == null) {
                if (recent != null) partial = true
                return recent
            }
            // A thread total alone can include earlier answers. Never bill those to this one.
            if (key !in base) {
                if (recent == null && continued) return null
                if (started) partial = true
                base[key] = if (recent == null) 0 else (cumulative - recent).coerceAtLeast(0)
            }
            val difference = cumulative - base.getValue(key)
            if (difference >= 0) return difference
            partial = true
            return recent
        }
        val input = delta("inputTokens")
        val output = delta("outputTokens")
        // last.totalTokens may only describe context size. A complete split needs no fallback.
        val combined = if (input == null || output == null) delta("totalTokens") else null
        if (input == null && output == null && combined == null) return null
        started = true
        if (input == null || output == null) partial = true
        return event("usage") {
            addProperty("input", input ?: 0)
            addProperty("output", output ?: 0)
            addProperty("reported", maxOf(combined ?: 0, (input ?: 0) + (output ?: 0)))
            addProperty("partial", partial)
            addProperty("context", last?.counter("totalTokens") ?: 0)
            addProperty("window", usage.counter("modelContextWindow") ?: 0)
        }
    }

    private fun JsonObject.counter(key: String) =
        text(key).toLongOrNull()?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
}
