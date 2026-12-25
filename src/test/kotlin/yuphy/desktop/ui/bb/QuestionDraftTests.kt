// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import com.google.gson.JsonObject
import yuphy.desktop.testing.*

internal fun questionDraftTests() {
    test("choices, custom text and native bb restrictions") {
        val q = JsonObject().apply { addProperty("id", "data") }
        val second =
            JsonObject().apply {
                addProperty("id", "extra")
                addProperty("required", false)
                addProperty("multiSelect", true)
                addProperty("allowFreeText", false)
            }
        val draft = QuestionDraft(listOf(q, second))
        yes(!draft.ready)
        draft.choose(q, "first")
        draft.choose(q, "second")
        same(listOf("second"), draft.selected(q))
        draft.write(q, " Alternative ")
        yes(draft.ready && draft.selected(q).isEmpty())
        same("Alternative", draft.replies().single().words)
        draft.choose(q, "first")
        same("", draft.written(q))
        draft.choose(second, "one")
        draft.choose(second, "two")
        draft.write(second, "Other")
        same(listOf("one", "two"), draft.selected(second))
        same("", draft.written(second))
        draft.choose(q, "first")
        yes(!draft.ready && !QuestionDraft(emptyList()).ready)
    }
}
