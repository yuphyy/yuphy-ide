// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import com.google.gson.JsonObject
import java.util.Base64
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.flag
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.engine.common.Product

/**
 * Runs scripts in a terminal of bb on the computer of a task. A terminal changes special characters
 * and may lose the last words of a program that ends at once, so everything goes packed.
 *
 * @param bb runs a command of bb for so many seconds
 * @param read the content of a file on a computer of bb
 * @param answer the answer of bb whatever the exit code is
 */
internal class BbTerminal(
    private val bb: (List<String>, Int) -> BbClient.Output,
    private val read: (file: String, computer: String) -> String,
    private val answer: (BbClient.Output) -> JsonObject,
) {
    /**
     * @param at arguments for bb that tell where to run
     * @param computer the one the script runs on, when bb does not tell it
     */
    fun run(at: List<String>, script: String, computer: () -> String): BbClient.Output =
        attempt(at, script, 1, computer)
            ?: attempt(at, script, 4, computer)
            ?: throw BbException(
                tr("The terminal of bb gave no answer.", "Терминал bb не дал ответа.")
            )

    /** The program waits for [wait] seconds before its end. Null when the end is lost anyway. */
    private fun attempt(
        at: List<String>,
        script: String,
        wait: Int,
        computer: () -> String,
    ): BbClient.Output? {
        val mark = Product.ID + "-" + System.nanoTime().toString(36)
        val packed = Base64.getEncoder().encodeToString(wrap(script, mark, wait).toByteArray())
        val out =
            bb(
                listOf("terminal", "run") +
                    at +
                    listOf(
                        "--title",
                        Product.NAME,
                        "--cols",
                        "500",
                        "--timeout",
                        "180s",
                        "--max-output-bytes",
                        "4194304",
                        "--json",
                        "--",
                        "sh",
                        "-c",
                        "echo $packed|base64 -d|sh",
                    ),
                240,
            )
        // the command ends with the code of the script, so only its answer tells whether it has
        // worked
        val got = answer(out)
        if (got.flag("truncated")) throw BbException(tooBig())
        val said = got.text("output")
        val first = said.indexOf(mark)
        val end =
            (if (first < 0) null
            else Regex(Regex.escape(mark) + "-(\\d+)-(\\d+)-end").find(said, first + mark.length))
                ?: return null
        val (code, size) = end.destructured
        val words = said.substring(0, first)
        val packs =
            if (words.trim().startsWith(BIG))
                takeFile(
                    words.trim().removePrefix(BIG),
                    at,
                    got.text("hostId").ifEmpty { computer() },
                )
            else words
        val bytes = unpack(packs)?.takeIf { it.size == size.toInt() } ?: return null
        return BbClient.Output(
            code.toInt(),
            bytes,
            String(
                unpack(said.substring(first + mark.length, end.range.first)) ?: ByteArray(0),
                Charsets.UTF_8,
            ),
        )
    }

    private fun wrap(script: String, mark: String, wait: Int) =
        "o=${'$'}(mktemp); e=${'$'}(mktemp)\n(\n$script\n) >\"${'$'}o\" 2>\"${'$'}e\" </dev/null\nc=${'$'}?\nif [ ${'$'}(wc -c <\"${'$'}o\") -gt $MAX_WORDS ]; then base64 <\"${'$'}o\" >\"${'$'}o.b64\"; echo \"$BIG${'$'}o.b64\"; else base64 <\"${'$'}o\"; fi; echo $mark; base64 <\"${'$'}e\"; echo $mark-${'$'}c-${'$'}(wc -c <\"${'$'}o\" | tr -d ' ')-end; rm -f \"${'$'}o\" \"${'$'}e\"; sleep $wait\n"

    /** Too much for a terminal: it waits in a file of its own. */
    private fun takeFile(file: String, at: List<String>, computer: String): String =
        try {
            read(file, computer)
        } finally {
            runCatching {
                bb(listOf("terminal", "run") + at + listOf("--json", "--", "rm", "-f", file), 60)
            }
        }

    private fun unpack(words: String): ByteArray? =
        try {
            Base64.getMimeDecoder().decode(words)
        } catch (e: IllegalArgumentException) {
            null
        }

    private companion object {
        const val BIG = "BIG "
        /** Bytes that go through a terminal at once. */
        const val MAX_WORDS = 2_500_000

        fun tooBig() =
            tr(
                "The work is too big for this way. Ask the agent in this chat to commit and push it.",
                "Работа слишком большая для такого способа. Попросите агента в этом чате сделать коммит и отправить её.",
            )
    }
}
