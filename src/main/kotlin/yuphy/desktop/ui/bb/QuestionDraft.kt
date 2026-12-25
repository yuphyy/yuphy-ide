// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.runtime.mutableStateMapOf
import com.google.gson.JsonObject
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbReply

/** A single-choice question accepts one option or a written alternative, never both. */
internal class QuestionDraft(private val questions: List<JsonObject>) {
    private val chosen = mutableStateMapOf<String, List<String>>()
    private val words = mutableStateMapOf<String, String>()

    private fun id(q: JsonObject) = q.text("id")

    private fun many(q: JsonObject) = q.get("multiSelect")?.asBoolean == true

    fun selected(q: JsonObject) = chosen[id(q)].orEmpty()

    fun written(q: JsonObject) = words[id(q)].orEmpty()

    fun choose(q: JsonObject, value: String) {
        val previous = selected(q)
        if (!many(q)) words.remove(id(q))
        chosen[id(q)] =
            when {
                value in previous -> previous - value
                many(q) -> previous + value
                else -> listOf(value)
            }
    }

    fun write(q: JsonObject, text: String) {
        if (q.get("allowFreeText")?.asBoolean == false) return
        if (!many(q) && text.isNotBlank()) chosen.remove(id(q))
        words[id(q)] = text.take(MAX_TEXT)
    }

    private fun answered(q: JsonObject) = selected(q).isNotEmpty() || written(q).isNotBlank()

    val ready
        get() =
            questions.isNotEmpty() &&
                questions.all { answered(it) || it.get("required")?.asBoolean == false }

    fun replies() =
        questions.filter(::answered).map { BbReply(id(it), selected(it), written(it).trim()) }

    private companion object {
        const val MAX_TEXT = 4000
    }
}
