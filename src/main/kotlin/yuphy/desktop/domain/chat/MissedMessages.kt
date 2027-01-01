// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.chat

import yuphy.desktop.common.tr

/**
 * Several assistants may answer in one chat, and each keeps a memory of its own. This tells one of
 * them what the others have said.
 *
 * @param from so many messages it knows already
 * @param own answers it has given itself
 */
fun missedMessages(messages: List<Message>, from: Int, own: (Message) -> Boolean): String {
    val told = ArrayList<String>()
    var i = from.coerceIn(0, messages.size)
    // a question and its answer go together
    if (i > 0 && messages.getOrNull(i - 1)?.role == "user") i--
    while (i < messages.size) {
        val u = messages[i++]
        if (u.role != "user") continue
        val a = messages.getOrNull(i)?.takeIf { it.role == "assistant" }?.also { i++ }
        if (a?.analysis == true || u.analysis) continue
        if (a != null && (own(a) || a.plain.isEmpty() && a.edited.isEmpty() && a.made.isEmpty()))
            continue
        val files =
            (a?.edited?.filter { !it.undone }?.map { it.path } ?: emptyList()) +
                (a?.made?.map { it.name } ?: emptyList())
        told.add(
            tr("User: ", "Пользователь: ") +
                cut(u.text) +
                (if (u.files.isEmpty()) ""
                else "\n" + tr("Attached: ", "Прикреплено: ") + u.files.joinToString(", ")) +
                (if (a == null) ""
                else
                    "\n\n" +
                        tr("Assistant", "Ассистент") +
                        (if (a.by.isEmpty()) "" else " (${a.by})") +
                        ": " +
                        cut(a.plain)) +
                if (files.isEmpty()) ""
                else
                    "\n" +
                        tr("Changed or made files: ", "Изменил или создал файлы: ") +
                        files.take(30).joinToString(", ")
        )
    }
    if (told.isEmpty()) return ""
    var size = 0
    val kept =
        told
            .asReversed()
            .takeWhile { t ->
                size += t.length
                size <= 40_000
            }
            .ifEmpty { listOf(told.last()) }
            .asReversed()
    return (if (from <= 0)
        tr(
            "The conversation before you, with another assistant:",
            "Разговор до вас, с другим ассистентом:",
        )
    else
        tr(
            "Meanwhile this conversation went on with another assistant:",
            "Тем временем этот разговор шёл с другим ассистентом:",
        )) +
        (if (kept.size < told.size) "\n" + tr("(the beginning is left out)", "(начало опущено)")
        else "") +
        "\n\n" +
        kept.joinToString("\n\n") +
        "\n\n---\n" +
        tr("Now the user writes to you:", "Теперь пользователь пишет вам:") +
        "\n\n"
}

private fun cut(t: String): String =
    t.trim().let { if (it.length <= 6000) it else it.take(4000) + "\n…\n" + it.takeLast(1500) }
