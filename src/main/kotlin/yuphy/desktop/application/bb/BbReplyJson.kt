// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbReply

/** Answers of the user to the questions of an agent as JSON. */
object BbReplyJson {
    /** The form the question plugin of bb expects. */
    fun forPlugin(answers: List<BbReply>): String =
        JsonObject()
            .apply {
                add(
                    "answers",
                    JsonObject().apply {
                        for (a in answers) add(
                            a.question,
                            JsonObject().apply {
                                add("selected", JsonArray().apply { a.chosen.forEach(::add) })
                                if (a.words.isNotBlank()) addProperty("freeText", a.words.trim())
                            },
                        )
                    },
                )
            }
            .toString()

    /** The form that goes through the engine to a member of the team, see [read]. */
    fun write(answers: List<BbReply>): String =
        JsonArray()
            .apply {
                for (a in answers) add(
                    JsonObject().apply {
                        addProperty("question", a.question)
                        add("chosen", JsonArray().apply { a.chosen.forEach(::add) })
                        addProperty("words", a.words)
                    }
                )
            }
            .toString()

    fun read(json: String): List<BbReply> =
        JsonParser.parseString(json).objects().map { o ->
            BbReply(
                o.text("question"),
                o.getAsJsonArray("chosen").map { it.asString },
                o.text("words"),
            )
        }
}
