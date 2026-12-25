// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import yuphy.desktop.common.event
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr

/** Turns a question of an agent of bb into a card of the chat. */
internal class BbQuestionCard(
    private val short: (String) -> String,
    /** The log names a question of a plugin, but does not hold it: this asks bb for the rest. */
    private val lookup: (String) -> JsonObject?,
) {
    companion object {
        const val GUIDANCE =
            "When a decision depends on the user's preference, use your native user question tool if available. Ask in their language with two or three concrete choices, allow a free text answer and wait for it. Do not ask for secrets, permissions or routine decisions."
    }

    /** @param lastFile the file the agent has changed last, or null */
    fun of(id: String, question: JsonObject, payload: JsonObject, lastFile: String?): JsonObject =
        event("step") {
            addProperty("id", id)
            addProperty("tool", "Bb")
            when (payload.text("kind")) {
                "user_question" -> ask("bb-ask", payload.getAsJsonArray("questions") ?: JsonArray())
                "approval" ->
                    permission(
                        payload.getAsJsonObject("subject") ?: JsonObject(),
                        payload.text("reason"),
                        lastFile,
                    )
                else -> form(id, question, payload)
            }
        }

    private fun JsonObject.ask(kind: String, questions: JsonArray) {
        addProperty("kind", kind)
        addProperty("label", tr("Question", "Вопрос"))
        addProperty("target", questions.objects().joinToString("\n") { it.text("prompt") })
        addProperty("args", questions.toString())
    }

    private fun JsonObject.permission(subject: JsonObject, reason: String, lastFile: String?) {
        addProperty("kind", "bb")
        addProperty("label", tr("Permission", "Разрешение"))
        val ask =
            when (subject.text("kind")) {
                "command" -> {
                    addProperty("kind", "bb-run")
                    addProperty("target", short(BbStepText.unwrap(subject.text("command"))))
                    tr("Allow this command on the server?", "Разрешить команду на сервере?")
                }
                "file_change" -> {
                    addProperty(
                        "target",
                        short(subject.text("writeScope")).ifEmpty {
                            lastFile ?: tr("files of the task", "файлы задачи")
                        },
                    )
                    tr("Allow the change of files?", "Разрешить правку файлов?")
                }
                "plan" -> {
                    addProperty("target", subject.text("plan"))
                    tr("The plan is ready. Go on with it?", "План готов. Выполнять?")
                }
                "permission_grant" -> {
                    addProperty("kind", "bb-grant")
                    addProperty(
                        "target",
                        subject.text("toolName").ifEmpty { tr("access", "доступ") },
                    )
                    subject.get("permissions")?.let { addProperty("args", BbStepText.pretty(it)) }
                    tr("Give the agent more rights?", "Дать агенту больше прав?")
                }
                else -> {
                    addProperty("target", subject.text("tool"))
                    (subject.get("presentation") as? JsonObject)?.let { look ->
                        addProperty(
                            "args",
                            listOf(look.text("title"), look.text("detail"))
                                .filter { it.isNotEmpty() }
                                .joinToString("\n"),
                        )
                    }
                    tr("Allow this tool call?", "Разрешить вызов инструмента?")
                }
            }
        addProperty("description", if (reason.isEmpty()) ask else "$ask\n$reason")
    }

    /**
     * A form of a plugin: only bb itself can show it, apart from the questions of its own plugin.
     */
    private fun JsonObject.form(id: String, question: JsonObject, payload: JsonObject) {
        val plugin = (question.get("origin") as? JsonObject)?.text("pluginId") ?: ""
        val questions =
            if (plugin != "ask-user-question") null
            else
                runCatching {
                        lookup(id)
                            ?.getAsJsonObject("payload")
                            ?.getAsJsonObject("data")
                            ?.getAsJsonArray("questions")
                    }
                    .getOrNull()
                    ?.takeIf { !it.isEmpty }
        if (questions != null) return ask("bb-answer", questions)
        addProperty("kind", "bb-form")
        addProperty("label", tr("Question", "Вопрос"))
        addProperty("target", payload.text("title"))
    }
}
