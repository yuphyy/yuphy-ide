// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import java.net.URLEncoder
import yuphy.desktop.common.tr
import yuphy.engine.common.Product
import yuphy.engine.common.Secrecy

internal enum class FeedbackKind {
    BUG,
    IDEA,
}

internal data class Feedback(
    val kind: FeedbackKind,
    val title: String = "",
    val version: String = "",
    val system: String = "",
    val steps: String = "",
    val expected: String = "",
    val actual: String = "",
) {
    val ready: Boolean
        get() =
            listOf(title, steps, expected, actual).none { it.isBlank() } &&
                (kind == FeedbackKind.IDEA || version.isNotBlank() && system.isNotBlank())

    fun preview(): IssueDraft? {
        if (!ready) return null
        val sections =
            if (kind == FeedbackKind.BUG)
                listOf(
                    tr("Steps to reproduce", "Шаги для воспроизведения") to steps,
                    tr("Expected result", "Ожидаемый результат") to expected,
                    tr("Actual result", "Фактический результат") to actual,
                )
            else
                listOf(
                    tr("Task", "Задача") to steps,
                    tr("Proposed change", "Предлагаемое изменение") to expected,
                    tr("How to verify", "Как проверить") to actual,
                )
        val body = buildString {
            if (kind == FeedbackKind.BUG) {
                appendLine("## " + tr("Environment", "Окружение"))
                appendLine("- " + Product.NAME + " " + version.trim())
                appendLine("- " + system.trim())
                appendLine()
            }
            append(sections.joinToString("\n\n") { (name, value) -> "## $name\n\n" + value.trim() })
        }
        val subject = title.trim()
        if (Secrecy.mask(subject) != subject || Secrecy.mask(body) != body) return null
        return IssueDraft(subject, body)
    }
}

internal class IssueDraft(val title: String, val body: String) {
    // Long links can be rejected by the browser or truncated by the desktop launcher.
    private companion object {
        const val LINK_LIMIT = 2000
    }

    val form = Product.SOURCES + "/issues/new"
    val filledForm: String? =
        ("$form?title=" + encode(title) + "&body=" + encode(body)).takeIf {
            it.length <= LINK_LIMIT
        }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)
}
