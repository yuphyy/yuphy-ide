// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.util.UUID
import yuphy.desktop.common.tr
import yuphy.engine.file.TextFile

internal val invalidReplacement
    get() =
        tr(
            "Expected one complete answer in the selected format. Check the step and version.",
            "Нужен один полный ответ выбранного формата. Сверьте шаг и версию.",
        )
internal val outsideBlock
    get() =
        tr(
            "Select a unique, exact block of source code. Check spaces and overlapping matches.",
            "Выберите один точный участок кода. Проверьте пробелы и пересечения.",
        )
internal val protectedCode
    get() =
        tr(
            "Tests, entry points, public declarations and check configuration are protected. Select implementation lines only.",
            "Тесты, точка входа, публичные объявления и настройки проверок защищены. Выберите только строки реализации.",
        )
internal val unsupportedEncoding
    get() =
        tr(
            "The original encoding or line endings cannot be preserved. Edit manually.",
            "Не удаётся сохранить кодировку или окончания строк. Измените файл вручную.",
        )
internal val largeChange
    get() =
        tr(
            "Choose a smaller edit. Up to 3 files and 200 removed and added lines combined.",
            "Уменьшите правку. До 3 файлов и 200 удалённых и добавленных строк суммарно.",
        )

internal enum class EditFormat {
    MARKERS,
    JSON,
}

internal data class EditBlock(
    val file: String,
    val version: String,
    val first: Int,
    val before: String,
)

internal data class Replacement(
    val file: String,
    val version: String,
    val before: String,
    val after: String,
)

/** Fresh per request. Neither file names nor versions are resolved from a provider's paths. */
internal class EditEnvelope(val format: EditFormat, val blocks: List<EditBlock>) {
    val step = "S" + UUID.randomUUID().toString().replace("-", "")
    private val tag =
        generateSequence { UUID.randomUUID().toString().replace("-", "") }
            .first { value -> blocks.none { value in it.before } }
    val begin = "BEGIN_ACE_$tag"
    val end = "END_ACE_$tag"

    init {
        check(blocks.size in 1..3 && (format == EditFormat.JSON || blocks.size == 1)) {
            largeChange
        }
        check(blocks.map { it.file }.distinct().size == blocks.size) { outsideBlock }
    }

    fun read(raw: String, complete: Boolean = true): List<Replacement> {
        check(complete && raw.length <= 256000 && raw.toByteArray().size <= 256000) {
            invalidReplacement
        }
        if (raw == "NEED_CONTEXT")
            error(
                tr(
                    "More context needed. Refine the selection and build a new plan.",
                    "Недостаточно контекста. Уточните выбор и составьте новый план.",
                )
            )
        val rows =
            when (format) {
                EditFormat.MARKERS -> {
                    val b = blocks.single()
                    val text = raw.replace("\r\n", "\n")
                    check(
                        text.startsWith(begin + "\n") &&
                            text.endsWith("\n" + end) &&
                            text.length > begin.length + end.length + 2
                    ) {
                        invalidReplacement
                    }
                    val body = text.substring(begin.length + 1, text.length - end.length - 1)
                    check("BEGIN_ACE_" !in body && "END_ACE_" !in body) { invalidReplacement }
                    listOf(Replacement(b.file, b.version, b.before, body))
                }
                EditFormat.JSON ->
                    try {
                        json(raw)
                    } catch (e: Exception) {
                        // Never echo rejected input, including JSON parser diagnostics.
                        error(invalidReplacement)
                    }
            }
        check(rows.map { it.file }.toSet() == blocks.map { it.file }.toSet()) { invalidReplacement }
        for (row in rows) {
            check(blocks.single { it.file == row.file }.version == row.version) {
                invalidReplacement
            }
            check(row.before.isNotBlank() && row.after.isNotBlank() && row.before != row.after) {
                outsideBlock
            }
            check(
                listOf(row.before, row.after).all { s ->
                    '\r' !in s &&
                        "BEGIN_ACE_" !in s &&
                        "END_ACE_" !in s &&
                        Charsets.UTF_8.newEncoder().canEncode(s) &&
                        s.none {
                            it.isISOControl() && it != '\n' && it != '\t' ||
                                it.category == CharCategory.FORMAT
                        }
                }
            ) {
                invalidReplacement
            }
        }
        check(rows.sumOf { it.before.lines().size + it.after.lines().size } <= 200) { largeChange }
        return rows
    }

    private fun json(raw: String): List<Replacement> {
        val changes = mutableListOf<Replacement>()
        JsonReader(raw.reader()).use { reader ->
            reader.strictness = Strictness.STRICT
            val keys = mutableSetOf<String>()
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                check(keys.add(key))
                when (key) {
                    "step" ->
                        check(reader.peek() == JsonToken.STRING && reader.nextString() == step)
                    "changes" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            check(changes.size < 100)
                            reader.beginObject()
                            val item = mutableMapOf<String, String>()
                            while (reader.hasNext()) {
                                val field = reader.nextName()
                                check(
                                    field in setOf("file", "version", "before", "after") &&
                                        field !in item &&
                                        reader.peek() == JsonToken.STRING
                                )
                                item[field] = reader.nextString()
                            }
                            reader.endObject()
                            changes.add(
                                Replacement(
                                    item.getValue("file"),
                                    item.getValue("version"),
                                    item.getValue("before"),
                                    item.getValue("after"),
                                )
                            )
                        }
                        reader.endArray()
                    }
                    else -> error(invalidReplacement)
                }
            }
            reader.endObject()
            check(keys.size == 2 && changes.isNotEmpty() && reader.peek() == JsonToken.END_DOCUMENT)
        }
        return changes
    }
}

internal class ExactSource(val bytes: ByteArray, val first: Int, val last: Int) {
    private val format = checkNotNull(TextFile.decode(bytes)) { unsupportedEncoding }
    private val charset = format.charset()
    private val original = String(bytes, charset).removePrefix("\uFEFF")
    private val normalized = format.text()
    private val start: Int
    val selection: String

    init {
        check(
            0.toByte() !in bytes &&
                (!format.bom() || charset == Charsets.UTF_8) &&
                original.replace("\r\n", "\n") == normalized &&
                '\r' !in normalized
        ) {
            unsupportedEncoding
        }
        check(first > 0 && last >= first && last - first < 200) { largeChange }
        start = offset(first)
        val end =
            normalized.indexOf('\n', offset(last)).let { if (it < 0) normalized.length else it }
        selection = normalized.substring(start, end)
        check(selection.isNotBlank() && selection.toByteArray().size <= 128000) { outsideBlock }
    }

    private fun offset(line: Int): Int {
        var pos = 0
        repeat(line - 1) {
            pos = normalized.indexOf('\n', pos) + 1
            check(pos > 0 && pos < normalized.length) { outsideBlock }
        }
        return pos
    }

    /**
     * All offsets refer to the same input. Reuse each original separator, including mixed endings.
     */
    fun apply(changes: List<Replacement>): ByteArray {
        val parts =
            changes
                .map { item ->
                    val pos = selection.indexOf(item.before)
                    check(
                        item.before.isNotBlank() &&
                            item.after.isNotBlank() &&
                            pos >= 0 &&
                            selection.indexOf(item.before, pos + 1) < 0
                    ) {
                        outsideBlock
                    }
                    start + pos to item
                }
                .sortedBy { it.first }
        val result = StringBuilder()
        var raw = 0
        var cursor = 0
        fun copyTo(limit: Int) {
            check(limit >= cursor) { outsideBlock }
            val from = raw
            while (cursor < limit) {
                if (original[raw] == '\r') raw++
                raw++
                cursor++
            }
            result.append(original, from, raw)
        }
        for ((position, item) in parts) {
            copyTo(position)
            check(charset.newEncoder().canEncode(item.after)) { unsupportedEncoding }
            val ends = mutableListOf<String>()
            for (c in item.before) {
                if (c == '\n') ends += if (original[raw] == '\r') "\r\n" else "\n"
                if (original[raw] == '\r') raw++
                check(original[raw++] == c) { outsideBlock }
                cursor++
            }
            val next = original.indexOf('\n', raw)
            val fallback =
                if (next > 0) {
                    if (original[next - 1] == '\r') "\r\n" else "\n"
                } else if (format.crlf()) "\r\n" else "\n"
            var i = 0
            for (c in item.after) if (c == '\n') result.append(ends.getOrNull(i++) ?: fallback)
            else result.append(c)
        }
        copyTo(normalized.length)
        val text = result.toString()
        check(text != original && text.endsWith('\n') == original.endsWith('\n')) { outsideBlock }
        val output =
            (if (format.bom()) bytes.copyOf(3) else ByteArray(0)) + text.toByteArray(charset)
        val check = TextFile.decode(output)
        check(
            check != null &&
                check.bom() == format.bom() &&
                check.charset() == charset &&
                check.text() == text.replace("\r\n", "\n")
        ) {
            unsupportedEncoding
        }
        return output
    }
}
