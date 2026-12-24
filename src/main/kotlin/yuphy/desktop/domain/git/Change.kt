// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/**
 * A changed file. [path] is relative to the root of the repository; [code] is what git status
 * prints.
 */
data class Change(val path: String, val old: String?, val code: String) {
    val isNew
        get() = code == "??" || code.startsWith("A")

    val isDeleted
        get() = code.contains('D')

    val isConflict
        get() = code in setOf("DD", "AU", "UD", "UA", "DU", "AA", "UU")

    val mark
        get() =
            when {
                isConflict -> "!"
                isNew -> "+"
                isDeleted -> "−"
                old != null -> "→"
                else -> "•"
            }
}
