// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import java.net.URI
import java.net.URLDecoder
import yuphy.desktop.testing.*
import yuphy.engine.common.Product

internal fun feedbackTests() {
    val bug =
        Feedback(
            FeedbackKind.BUG,
            "Search #2 & Сборка +",
            "1.2.1",
            "Windows",
            "1. Open\n2. Go",
            "A & B",
            "Missing? #4",
        )
    test("feedback: only the reviewed fields go into the issue URL") {
        val issue = requireNotNull(bug.preview())
        val url = URI.create(requireNotNull(issue.filledForm))
        same(Product.SOURCES + "/issues/new", url.toString().substringBefore('?'))
        val query =
            url.rawQuery.split("&").associate {
                it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), Charsets.UTF_8)
            }
        same(mapOf("title" to bug.title, "body" to issue.body), query)
        for (field in listOf(bug.steps, bug.system, bug.version, bug.expected, bug.actual)) yes(
            field in issue.body
        )
        val idea = requireNotNull(bug.copy(kind = FeedbackKind.IDEA).preview())
        yes("Proposed change" in idea.body && bug.version !in idea.body && bug.system !in idea.body)
    }
    test("feedback: empty fields and secrets cannot be submitted, long reports stay intact") {
        yes(bug.copy(title = " ").preview() == null)
        yes(bug.copy(steps = "").preview() == null)
        yes(bug.copy(system = "").preview() == null)
        val secret = "sk-" + "a".repeat(28)
        yes(bug.copy(title = secret).preview() == null)
        yes(bug.copy(steps = "start\n$secret\nend").preview() == null)
        val long = "Ещё один шаг\n".repeat(250)
        val issue = requireNotNull(bug.copy(steps = long).preview())
        yes(issue.filledForm == null && long.trim() in issue.body)
        same(Product.SOURCES + "/issues/new", issue.form)
    }
}
