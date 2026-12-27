// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.spec

import yuphy.desktop.common.tr
import yuphy.engine.common.Lang

/** Unknown sections and fenced blocks are data. Checkbox state never confers approval. */
internal object TaskMarkdown {
    private val sections =
        listOf(
            Lang.both("Goal", "Цель"),
            Lang.both("Description", "Описание"),
            Lang.both("Requirements", "Требования"),
            Lang.both("Constraints", "Ограничения"),
            Lang.both("Context", "Контекст"),
            Lang.both("Dependencies", "Зависимости"),
            Lang.both("Expected result", "Ожидаемый результат"),
            Lang.both("Acceptance criteria", "Критерии приёмки"),
            Lang.both("Verification", "Способы проверки"),
        )
    private val row =
        Regex("""^[-*+]\s+(?:\[[ xX]]\s*)?(?:(REQ-\d+|AC-\d+)\s*(?:—|:|–|-)\s*)?(.*)""")
    private val counter = Regex("""<!-- task-ids (\d{1,8}) (\d{1,8}) -->""")
    private val invalid
        get() =
            tr(
                "Check the headings and lists in TASK.md. Your text is still available.",
                "Проверьте заголовки и списки в TASK.md. Исходный текст сохранён.",
            )

    private fun String.wrap() = replace("\\", "\\\\").replace("\n", "\\n")

    private fun String.unwrap() =
        replace(Regex("""\\([\\n])""")) { if (it.groupValues[1] == "n") "\n" else "\\" }

    fun render(spec: Specification) =
        with(spec) {
            buildString {
                appendLine("# " + title)
                appendLine("<!-- task-ids " + lastRequirement + " " + lastCriterion + " -->")
                fun section(index: Int, text: String) {
                    if (text.isEmpty()) return
                    appendLine()
                    appendLine("## " + Lang.pick(sections[index]))
                    appendLine()
                    appendLine(text)
                }
                section(0, goal)
                section(1, description)
                section(
                    2,
                    requirements.joinToString("\n") { r ->
                        "- " +
                            r.id +
                            " — " +
                            r.text.wrap() +
                            "\n  priority: " +
                            r.priority.name +
                            if (r.group.isNotEmpty()) "\n  group: " + r.group.wrap() else ""
                    },
                )
                section(3, limits)
                section(4, context)
                section(5, dependencies)
                section(6, result)
                section(
                    7,
                    criteria.joinToString("\n") { c ->
                        buildString {
                            append("- [ ] " + c.id + " — " + c.expected.wrap())
                            fun prop(key: String, value: String) {
                                if (value.isNotEmpty()) append("\n  " + key + ": " + value.wrap())
                            }
                            prop("links", c.links.joinToString(", "))
                            prop("method", c.method.name)
                            prop("required", c.required.toString())
                            prop("integration", c.integration.toString())
                            prop("given", c.given)
                            prop("action", c.action)
                            prop("verify", c.verify)
                            prop("command", c.command)
                        }
                    },
                )
                if (extra.isNotBlank()) appendLine("\n" + extra)
            }
        }

    fun parse(raw: String): Specification {
        require(raw.length <= 120000 && '\u0000' !in raw) { invalid }
        val lines = raw.removePrefix("\uFEFF").replace("\r\n", "\n").trim().lines()
        require(lines.first().startsWith("# ")) { invalid }
        var spec = Specification(title = lines.first().drop(2).trim())
        val data = mutableMapOf<Int, MutableList<String>>()
        var index = 1
        var fence = ""
        for (line in lines.drop(1)) {
            val tick = line.trimStart().take(3)
            if (fence.isBlank() && (tick == "```" || tick == "~~~")) fence = tick
            else if (fence.isNotEmpty() && tick == fence) fence = ""
            else if (fence.isEmpty()) {
                val ids = counter.matchEntire(line)
                if (ids != null) {
                    spec =
                        spec.copy(
                            lastRequirement = ids.groupValues[1].toInt(),
                            lastCriterion = ids.groupValues[2].toInt(),
                        )
                    continue
                }
                if (line.startsWith("## ")) {
                    val heading = line.drop(3).trim()
                    index =
                        when {
                            Lang.matches(
                                Lang.both("Context and boundaries", "Контекст и границы"),
                                heading,
                            ) -> 4
                            Lang.matches(Lang.both("How to verify", "Как проверить"), heading) -> 8
                            else -> sections.indexOfFirst { Lang.matches(it, heading) }
                        }
                    if (index >= 0) {
                        require(data[index].isNullOrEmpty() || data[index]!!.all { it.isBlank() }) {
                            invalid
                        }
                        data[index] = mutableListOf()
                        continue
                    }
                }
            }
            data.getOrPut(index) { mutableListOf() }.add(line)
        }
        require(fence.isEmpty()) { invalid }
        fun block(i: Int) = data[i].orEmpty().joinToString("\n").trim('\n')
        spec =
            spec.copy(
                goal = block(0),
                description = block(1),
                limits = block(3),
                context = block(4),
                dependencies = block(5),
                result = block(6),
                extra = block(-1),
            )
        val canonical = lines.getOrNull(1)?.matches(counter) == true
        fun read(v: String) = if (canonical) v.unwrap() else v
        fun items(i: Int): List<Pair<String, Map<String, String>>> {
            val rows = mutableListOf<Pair<String, MutableMap<String, String>>>()
            for (line in block(i).lines()) {
                if (line.isBlank()) continue
                if (line.startsWith("  ") && ": " in line) {
                    val key = line.trimStart().substringBefore(": ")
                    val props = rows.lastOrNull()?.second
                    require(
                        props != null &&
                            key !in props &&
                            key in
                                (if (i == 2) listOf("group", "priority")
                                else
                                    listOf(
                                        "method",
                                        "required",
                                        "integration",
                                        "links",
                                        "given",
                                        "action",
                                        "verify",
                                        "command",
                                    ))
                    ) {
                        invalid
                    }
                    props[key] = read(line.substringAfter(": "))
                } else if (line.startsWith("  ") && rows.isNotEmpty()) {
                    rows[rows.lastIndex] =
                        (rows.last().first + "\n" + line.drop(2)) to rows.last().second
                } else {
                    val match = requireNotNull(row.matchEntire(line)) { invalid }
                    val id = match.groupValues[1]
                    val text = match.groupValues[2]
                    require(
                        text.isNotBlank() && !text.startsWith("AC-") && !text.startsWith("REQ-")
                    ) {
                        invalid
                    }
                    rows.add(read(text) to mutableMapOf("id" to id))
                }
            }
            return rows
        }
        for ((text, props) in items(2)) {
            val r =
                Requirement(
                    props.getValue("id"),
                    text,
                    props["group"].orEmpty(),
                    Priority.valueOf(props["priority"] ?: "MUST"),
                )
            spec =
                if (r.id.isBlank()) spec.addRequirement(r)
                else
                    spec.copy(
                        requirements = spec.requirements + r,
                        lastRequirement = maxOf(spec.lastRequirement, number(r.id)),
                    )
        }
        val ac = block(7)
        if (ac.startsWith("|")) {
            val table = ac.lines()
            require(table.size >= 3 && table[1].contains("---")) { invalid }
            for (line in table.drop(2)) {
                val cells = line.trim().removeSurrounding("|").split("|").map { it.trim() }
                require(cells.size in 2..4) { invalid }
                val c =
                    Criterion(
                        cells.first(),
                        if (cells.size == 2) cells[1] else cells[2],
                        given = if (cells.size >= 3) cells[1] else "",
                        verify = cells.getOrNull(3).orEmpty(),
                    )
                spec =
                    spec.copy(
                        criteria = spec.criteria + c,
                        lastCriterion = maxOf(spec.lastCriterion, number(c.id)),
                    )
            }
        } else
            for ((text, props) in items(7)) {
                val c =
                    Criterion(
                        props.getValue("id"),
                        text,
                        props["given"].orEmpty(),
                        props["action"].orEmpty(),
                        props["verify"].orEmpty(),
                        props["links"]?.split(",")?.map { it.trim() }.orEmpty(),
                        Method.valueOf(props["method"] ?: "MANUAL"),
                        props["required"]?.toBooleanStrict() ?: true,
                        props["integration"]?.toBooleanStrict() ?: false,
                        props["command"].orEmpty(),
                    )
                spec =
                    if (c.id.isBlank()) spec.addCriterion(c)
                    else
                        spec.copy(
                            criteria = spec.criteria + c,
                            lastCriterion = maxOf(spec.lastCriterion, number(c.id)),
                        )
            }
        for ((text, props) in items(8)) {
            val id = props.getValue("id")
            require(spec.criteria.any { it.id == id && it.verify.isEmpty() }) { invalid }
            spec =
                spec.copy(
                    criteria = spec.criteria.map { if (it.id == id) it.copy(verify = text) else it }
                )
        }
        spec.issue()?.let { error(it) }
        return spec
    }
}
