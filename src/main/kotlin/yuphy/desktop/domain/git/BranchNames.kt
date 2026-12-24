// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import yuphy.engine.git.GitStyle

/** Makes names of branches from the words of the user. */
object BranchNames {
    /**
     * Turns "SHOP-7 оплата картой" into a name by the template of the team; a ready name stays as
     * it is.
     */
    fun nameFor(text: String, style: GitStyle, kind: BranchKind? = null): String {
        val raw = text.trim()
        if (raw.isEmpty()) return ""
        val template = style.branch()
        if (template.isBlank() || kind == null && readyName(raw))
            return clean(latin(raw).replace(Regex("\\s+"), "-"))
        val usesTask = "{task}" in template
        val usesSlug = "{slug}" in template
        val task = if (usesTask) taskNumber(raw, style) else ""
        var rest =
            if (task.isEmpty()) raw
            else raw.replaceFirst(Regex(Regex.escape(task), RegexOption.IGNORE_CASE), " ").trim()
        val first = rest.substringBefore(' ').lowercase().trim(':')
        val type = kind?.id ?: KINDS[first]
        if (kind == null && type != null && "{type}" in template)
            rest = rest.substringAfter(' ', "")
        val slug = if (usesSlug) slug(rest) else ""
        // A trailing slash would be cleaned away, turning the branch prefix into its name.
        if ((usesTask || usesSlug) && task.isEmpty() && slug.isEmpty()) return ""
        if (template.trimEnd('/') == "{type}") return ""
        return clean(
            template
                .replace("{type}", type ?: "feature")
                .replace("{task}", task)
                .replace("{slug}", slug)
        )
    }

    /** True when the template wants a number of a task and there is none in [text]. */
    fun lacksTask(text: String, style: GitStyle): Boolean =
        text.isNotBlank() &&
            "{task}" in style.branch() &&
            !readyName(text.trim()) &&
            taskNumber(text.trim(), style).isEmpty()

    private fun readyName(raw: String) = '/' in raw && raw.none { it.isWhitespace() }

    private fun taskNumber(raw: String, style: GitStyle) =
        style.taskInBranch(raw).ifEmpty { style.taskInBranch(raw.uppercase()) }

    private fun slug(text: String) =
        latin(text)
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
            .trim('-')
            .take(60)
            .trimEnd('-')

    private val KINDS =
        mapOf(
            "feature" to "feature",
            "feat" to "feature",
            "bugfix" to "bugfix",
            "fix" to "bugfix",
            "hotfix" to "hotfix",
            "refactor" to "refactor",
            "docs" to "docs",
            "test" to "test",
            "chore" to "chore",
        )

    /** Without what git does not allow in a name. */
    private fun clean(name: String): String {
        var s =
            name
                .replace(Regex("[\\x00-\\x20\\x7f~^:?*\\[\\\\]+"), "-")
                .replace("@{", "-")
                .replace(Regex("\\.{2,}"), ".")
                .replace(Regex("-{2,}"), "-")
                .replace(Regex("[-_.]*/[-_./]*"), "/")
        s = s.trim('-', '_', '.', '/')
        while (s.endsWith(".lock")) s = s.removeSuffix(".lock").trimEnd('-', '_', '.', '/')
        return s
    }

    private const val RU = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"

    private val EN =
        "a b v g d e e zh z i y k l m n o p r s t u f h ts ch sh sch _ y _ e yu ya".split(' ').map {
            if (it == "_") "" else it
        }

    /** Russian letters by sound: such names work in every terminal and on every server. */
    private fun latin(s: String): String = buildString {
        for (ch in s) {
            val i = RU.indexOf(ch.lowercaseChar())
            if (i < 0) append(ch)
            else append(if (ch.isUpperCase()) EN[i].replaceFirstChar { it.uppercase() } else EN[i])
        }
    }
}
