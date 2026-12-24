// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import yuphy.desktop.common.text

/** Collects the last message of an agent of bb and how its work has ended. */
internal class LastWords {
    private val said = StringBuilder()
    private var fresh = true
    var problem: String? = null
        private set

    var stopped = false
        private set

    val text: String
        get() = said.toString()

    fun take(e: JsonObject) {
        when (e.text("type")) {
            "turn" -> fresh = true
            "text" -> {
                if (fresh) said.clear()
                fresh = false
                said.append(e.text("text"))
            }
            "error" -> problem = e.text("message")
            "stopped" -> stopped = true
        }
    }
}
