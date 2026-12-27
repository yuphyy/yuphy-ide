// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.spec

import yuphy.desktop.common.tr

internal enum class Priority {
    MUST,
    SHOULD,
    COULD;

    fun label() =
        when (this) {
            MUST -> tr("Required", "Обязательно")
            SHOULD -> tr("Desired", "Желательно")
            COULD -> tr("Optional", "Дополнительно")
        }
}

internal enum class Method {
    MANUAL,
    TEST,
    REVIEW,
    COMBINED;

    fun label() =
        when (this) {
            MANUAL -> tr("Manual", "Вручную")
            TEST -> tr("Automated test", "Автотест")
            REVIEW -> tr("Reviewer", "Ревьюер")
            COMBINED -> tr("Test + review + person", "Тест, ревью и человек")
        }
}

internal enum class Audience {
    WORK,
    REVIEW,
    BOTH;

    fun label() =
        when (this) {
            WORK -> tr("Worker", "Исполнитель")
            REVIEW -> tr("Reviewer", "Ревьюер")
            BOTH -> tr("Both", "Обоим")
        }

    fun includes(review: Boolean) = this == BOTH || (this == REVIEW) == review
}

internal data class Requirement(
    val id: String = "",
    val text: String = "",
    val group: String = "",
    val priority: Priority = Priority.MUST,
)

internal data class Criterion(
    val id: String = "",
    val expected: String = "",
    val given: String = "",
    val action: String = "",
    val verify: String = "",
    val links: List<String> = emptyList(),
    val method: Method = Method.MANUAL,
    val required: Boolean = true,
    val integration: Boolean = false,
    val command: String = "",
)

internal data class Specification(
    val title: String = "",
    val goal: String = "",
    val description: String = "",
    val limits: String = "",
    val context: String = "",
    val result: String = "",
    val dependencies: String = "",
    val extra: String = "",
    val requirements: List<Requirement> = emptyList(),
    val criteria: List<Criterion> = emptyList(),
    val lastRequirement: Int = 0,
    val lastCriterion: Int = 0,
) {
    fun uncovered() = requirements.filter { r -> criteria.none { r.id in it.links } }

    fun issue(approval: Boolean = false): String? {
        if (title.isBlank() || title.length > 120)
            return tr("Enter a title of up to 120 characters.", "Введите название до 120 знаков.")
        if (approval && goal.isBlank()) return tr("Enter the goal first.", "Укажите цель.")
        if (approval && criteria.isEmpty())
            return tr("Add an acceptance criterion.", "Добавьте критерий приёмки.")
        if (requirements.size > 100 || criteria.size > 100)
            return tr(
                "Use up to 100 requirements and 100 criteria.",
                "Допускается до 100 требований и 100 критериев.",
            )
        val ids = mutableSetOf<String>()
        for (r in requirements) {
            if (!validId("REQ", r.id) || !ids.add(r.id) || r.text.isBlank())
                return tr(
                    "Empty or repeated requirement, or invalid ID",
                    "Пустое или повторное требование либо неверный ID",
                ) + " · " + r.id
        }
        for (c in criteria) {
            if (!validId("AC", c.id) || !ids.add(c.id) || c.expected.isBlank())
                return tr(
                    "Empty or repeated criterion, or invalid ID",
                    "Пустой или повторный критерий либо неверный ID",
                ) + " · " + c.id
            if (
                c.links.distinct() != c.links ||
                    c.links.any { key -> requirements.none { it.id == key } }
            )
                return tr("Check requirement links", "Проверьте связи с требованиями") +
                    " · " +
                    c.id
            if (
                approval &&
                    c.integration &&
                    c.method in listOf(Method.COMBINED, Method.TEST) &&
                    c.command.isBlank()
            )
                return tr(
                    "Specify the matching candidate command.",
                    "Укажите команду проверки кандидата.",
                ) + " · " + c.id
            if (c.command.contains('\n') || c.command.contains('\r') || c.command.length > 2000)
                return tr("Use one command per criterion.", "Укажите одну команду на критерий.") +
                    " · " +
                    c.id
        }
        if (approval && uncovered().any { it.priority == Priority.MUST })
            return tr(
                "Link every required item to a criterion.",
                "Свяжите обязательные требования с критериями.",
            )
        if (
            approval &&
                requirements.any { r ->
                    r.priority == Priority.MUST && criteria.none { it.required && r.id in it.links }
                }
        )
            return tr(
                "Required items need a required criterion.",
                "Обязательным требованиям нужен обязательный критерий.",
            )
        return null
    }

    fun addRequirement(r: Requirement = Requirement()): Specification {
        val n = maxOf(lastRequirement, requirements.maxOfOrNull { number(it.id) } ?: 0) + 1
        return copy(requirements = requirements + r.copy(id = id("REQ", n)), lastRequirement = n)
    }

    fun addCriterion(c: Criterion = Criterion()): Specification {
        val n = maxOf(lastCriterion, criteria.maxOfOrNull { number(it.id) } ?: 0) + 1
        return copy(criteria = criteria + c.copy(id = id("AC", n)), lastCriterion = n)
    }

    fun withTemplate(template: Specification): Specification {
        var result =
            template.copy(
                requirements = emptyList(),
                criteria = emptyList(),
                lastRequirement = lastRequirement,
                lastCriterion = lastCriterion,
            )
        val links = mutableMapOf<String, String>()
        for (r in template.requirements) {
            result = result.addRequirement(r)
            links[r.id] = result.requirements.last().id
        }
        for (item in template.criteria) result =
            result.addCriterion(item.copy(links = item.links.map { links.getValue(it) }))
        return result
    }

    fun removeRequirement(key: String) =
        copy(
            requirements = requirements.filterNot { it.id == key },
            criteria = criteria.map { it.copy(links = it.links - key) },
        )

    private fun validId(prefix: String, key: String) =
        key.matches(Regex("$prefix-[0-9]{2,8}")) && number(key) > 0

    private fun id(prefix: String, n: Int) = prefix + "-" + n.toString().padStart(2, '0')
}

internal fun number(key: String) = key.substringAfter('-').toIntOrNull() ?: 0

internal data class Resource(
    val name: String = "",
    val text: String = "",
    val audience: Audience = Audience.BOTH,
    val file: String = "",
    val skill: Boolean = false,
    val inherited: String = "",
)

internal data class Outline(
    val spec: Specification = Specification(),
    val resources: List<Resource> = emptyList(),
    val worker: String = "",
    val reviewer: String = "",
    val team: String = "",
    val disabled: List<String> = emptyList(),
)

internal data class SpecDraft(
    val outline: Outline = Outline(),
    val raw: String? = null,
    val request: String = "",
    val paste: String = "",
)

internal enum class Status {
    PENDING,
    RUNNING,
    PASS,
    FAIL,
    UNKNOWN,
    MANUAL,
    STALE,
    BLOCKED;

    fun label() =
        when (this) {
            PENDING -> tr("Not checked", "Не проверено")
            RUNNING -> tr("Running", "Выполняется")
            PASS -> tr("Verified", "Подтверждено")
            FAIL -> tr("Not met", "Не выполнено")
            UNKNOWN -> tr("Insufficient evidence", "Недостаточно данных")
            MANUAL -> tr("Needs a person", "Нужна ручная проверка")
            STALE -> tr("Out of date", "Устарело")
            BLOCKED -> tr("Blocked", "Заблокировано")
        }
}

internal data class Proof(
    val task: String = "",
    val criterion: String = "",
    val stamp: String = "",
    val kind: String = "",
    val status: Status = Status.UNKNOWN,
    val detail: String = "",
    val time: String = "",
    val source: String = "",
)

internal data class Assessment(
    val criterion: Criterion,
    val status: Status,
    val manual: Proof?,
    val review: Proof?,
    val test: Proof?,
    val report: Proof?,
) {
    val blocks
        get() = criterion.required && status != Status.PASS
}

internal fun assess(
    c: Criterion,
    history: List<Proof>,
    stamp: String,
    blocked: Boolean = false,
): Assessment {
    val records = history.filter { it.criterion == c.id }
    fun latest(kind: String) = records.lastOrNull { it.stamp == stamp && it.kind == kind }
    val manual = latest("human")
    val review = latest("review")
    val test = latest("test")
    val required =
        when (c.method) {
            Method.MANUAL -> listOf(manual)
            Method.TEST -> listOf(test)
            Method.REVIEW -> listOf(review)
            Method.COMBINED -> listOf(test, review, manual)
        }
    val status =
        when {
            blocked -> Status.BLOCKED
            listOf(test, manual, review).any { it?.status == Status.FAIL } -> Status.FAIL
            required.all { it?.status == Status.PASS } -> Status.PASS
            required.any { it?.status == Status.RUNNING } -> Status.RUNNING
            required.any { it?.status == Status.UNKNOWN } -> Status.UNKNOWN
            records.isNotEmpty() && records.none { it.stamp == stamp } -> Status.STALE
            manual == null && (c.method == Method.MANUAL || c.method == Method.COMBINED) ->
                Status.MANUAL
            else -> Status.PENDING
        }
    return Assessment(c, status, manual, review, test, latest("worker"))
}
