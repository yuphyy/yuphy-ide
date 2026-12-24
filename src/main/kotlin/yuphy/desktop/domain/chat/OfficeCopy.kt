// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.chat

/**
 * The words of an office document that are kept beside it for models: they are not for the user.
 */
object OfficeCopy {
    private val NAME = Regex("""\.(docx|xlsx|pptx|docm|xlsm|pptm)\.txt$""", RegexOption.IGNORE_CASE)

    fun matches(name: String): Boolean = NAME.containsMatchIn(name)
}
