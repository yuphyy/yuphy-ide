// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.spec

import yuphy.desktop.common.tr

internal enum class Control {
    AUTO,
    AUTONOMOUS,
    ASSISTED,
    GUIDED,
    RESTRICTED;

    fun title() =
        when (this) {
            AUTO -> tr("Auto", "Авто")
            AUTONOMOUS -> tr("Autonomous", "Самостоятельно")
            ASSISTED -> tr("IDE-assisted", "С поддержкой IDE")
            GUIDED -> tr("Guided", "По шагам")
            RESTRICTED -> tr("Proposal only", "Только предложение")
        }
}

/** A request for limits, never a grant or a source of connection settings. */
internal data class CodingProfile(
    val id: String,
    val name: String,
    val body: String,
    val role: String = "help",
    val purpose: String = "",
    val model: String = "default",
    val temperature: Double? = null,
    val maxSteps: Int? = null,
    val control: Control = Control.AUTO,
    val tools: List<String> = listOf("Read", "Grep"),
    val skills: List<String> = emptyList(),
    val edit: Boolean = false,
    val terminal: Boolean = false,
) {
    companion object {
        val idPattern = Regex("[a-z][a-z0-9-]{0,63}")
        const val LIMIT = 65536
    }
}

/** Closed Markdown front matter grammar. No object loading, expansion or fallback on error. */
internal class ProfileReader(private val id: String) {
    private val fields = mutableMapOf<String, String>()
    private val lines = mutableMapOf<String, Int>()
    private val lists = mutableMapOf<String, MutableList<String>>()
    private val permissions = setOf("edit", "terminal", "delete_file", "git_push")
    private val scalars =
        setOf(
            "schemaVersion",
            "id",
            "name",
            "role",
            "purpose",
            "model",
            "temperature",
            "maxSteps",
            "control",
        )
    private val expected
        get() = tr("Use the v1 template.", "Сверьтесь с образцом v1.")

    private fun fail(key: String, reason: String = expected, line: Int = lines[key] ?: 1): Nothing {
        val file = if (CodingProfile.idPattern.matches(id)) id else "profile"
        error("$file.md · " + tr("line", "строка") + " $line · $key · $reason")
    }

    fun parse(text: String): CodingProfile {
        fields.clear()
        lines.clear()
        lists.clear()
        if (!CodingProfile.idPattern.matches(id)) fail("id", "[a-z][a-z0-9-]{0,63}")
        if (text.length > CodingProfile.LIMIT || text.toByteArray().size > CodingProfile.LIMIT)
            fail("Markdown", "64 KiB")
        val raw = text.removePrefix("\uFEFF")
        val clean = raw.replace("\r\n", "\n")
        if (clean.any { it.category == CharCategory.FORMAT || it.isISOControl() && it !in "\n\t" })
            fail("UTF-8")
        val rows = clean.lines()
        if (rows.first() != "---") {
            if (clean.isBlank() || rows.first().trim().startsWith("---")) fail("Markdown")
            val name = rows.firstOrNull { it.startsWith("# ") }?.drop(2)?.trim() ?: id
            if (name.length !in 1..80) fail("name", "1–80")
            return CodingProfile(id, name, clean)
        }
        val end =
            (1 until rows.size).firstOrNull { rows[it] == "---" }
                ?: fail("---", tr("Close the header with ---.", "Закройте заголовок строкой ---."))
        val header = raw.splitToSequence('\n').take(end + 1).sumOf { it.toByteArray().size + 1 }
        if (header > 8192) fail("---", "8 KiB")
        val body = rows.drop(end + 1).joinToString("\n")
        if (
            body.isBlank() ||
                Regex("""(?m)^---[ \t]*\n(?:[ \t]*\n)*[A-Za-z_][\w-]*:""").containsMatchIn(body)
        )
            fail("Markdown", line = end + 2)
        var parent = ""
        for (i in 1 until end) {
            val row = rows[i]
            if (row.isBlank()) continue
            val nested = row.startsWith("  ") && !row.startsWith("   ")
            if (nested && parent in lists && row.startsWith("  - ")) {
                lists.getValue(parent).add(scalar(row.drop(4).trim(), parent, i + 1))
                continue
            }
            val key = row.substringBefore(':').trim()
            if (
                ':' !in row ||
                    row.startsWith(" ") != nested ||
                    '\t' in row ||
                    (nested && (parent != "permissions" || key !in permissions)) ||
                    (!nested && key !in scalars && key !in setOf("permissions", "skills", "tools"))
            )
                fail("v1", line = i + 1)
            if (lines.put(key, i + 1) != null) fail(key, tr("Duplicate field.", "Поле повторено."))
            val value = row.substringAfter(':').trim()
            if (
                value.isEmpty() &&
                    rows.drop(i + 1).firstOrNull { it.isNotBlank() }?.startsWith("  ") != true
            )
                fail(key)
            if (!nested) parent = ""
            when (key) {
                "skills",
                "tools" -> {
                    val list = mutableListOf<String>()
                    lists[key] = list
                    if (value.isEmpty()) parent = key
                    else {
                        if (!value.startsWith("[") || !value.endsWith("]"))
                            fail(key, "[Read, Grep] / []")
                        val inside = value.drop(1).dropLast(1)
                        if (inside.isNotBlank())
                            inside.split(',').forEach { list.add(scalar(it.trim(), key, i + 1)) }
                    }
                }
                "permissions" -> {
                    if (value.isNotEmpty()) fail(key)
                    parent = key
                }
                "temperature",
                "maxSteps",
                "schemaVersion" -> fields[key] = value
                else -> fields[key] = scalar(value, key, i + 1)
            }
        }
        return build(body)
    }

    private fun scalar(s: String, k: String, line: Int): String {
        if (s.isEmpty() || "$" in s || "{{" in s || s.startsWith("!")) fail(k, line = line)
        if (s.first() in "'\"") {
            if (s.length < 2 || s.last() != s.first() || s.first() in s.drop(1).dropLast(1))
                fail(k, line = line)
            return s.drop(1).dropLast(1)
        }
        if (
            s.first() in "&*#@>|{}[]%`" ||
                ": " in s ||
                s.lowercase() in setOf("true", "false", "null", "~") ||
                s.toDoubleOrNull() != null
        )
            fail(k, line = line)
        return s
    }

    private fun build(body: String): CodingProfile {
        if (fields["schemaVersion"] != "1") fail("schemaVersion", "1")
        if (fields["id"] != id) fail("id", id)
        val name = fields["name"].orEmpty().trim()
        if (name.length !in 1..80) fail("name", "1–80")
        val role = fields["role"].orEmpty()
        if (role !in setOf("work", "review", "help")) fail("role", "work / review / help")
        val purpose = fields["purpose"].orEmpty()
        if (purpose.length > 240) fail("purpose", "0–240")
        val model = fields["model"] ?: "default"
        if (!model.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_./:+-]{0,159}")) || "://" in model)
            fail("model", "default")
        val temp =
            fields["temperature"]?.let { value ->
                if (!value.matches(Regex("""[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?""")))
                    fail("temperature", "0–2")
                val number = value.toBigDecimalOrNull() ?: fail("temperature", "0–2")
                if (number.signum() < 0 || number > 2.toBigDecimal()) fail("temperature", "0–2")
                number.toDouble()
            }
        val steps = fields["maxSteps"]?.toIntOrNull()?.takeIf { it > 0 }
        if ("maxSteps" in fields && steps == null) fail("maxSteps", "1…")
        val control =
            Control.entries.firstOrNull { it.name.lowercase() == (fields["control"] ?: "auto") }
                ?: fail("control", "auto / autonomous / assisted / guided / restricted")
        for ((key, values) in lists) {
            if (
                values.size != values.distinct().size ||
                    values.any { !it.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}")) }
            )
                fail(key)
        }
        for (key in permissions) {
            if (
                (fields[key] ?: "deny") != "deny" &&
                    !(key in setOf("edit", "terminal") && fields[key] == "ask" && role == "work")
            )
                fail(key, "deny")
        }
        val tools = lists["tools"].orEmpty()
        val allowed = mutableSetOf("Read", "Grep", "Glob")
        if (fields["edit"] == "ask") allowed.addAll(listOf("Edit", "Write"))
        if (fields["terminal"] == "ask") allowed.addAll(listOf("Bash", "PowerShell"))
        if (!allowed.containsAll(tools)) fail("tools", allowed.joinToString())
        return CodingProfile(
            id,
            name,
            body,
            role,
            purpose,
            model,
            temp,
            steps,
            control,
            tools.toList(),
            lists["skills"].orEmpty().toList(),
            fields["edit"] == "ask",
            fields["terminal"] == "ask",
        )
    }
}
