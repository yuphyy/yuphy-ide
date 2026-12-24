// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

/**
 * Java does not escape quotes for a program on Windows, so an argument with them comes ready: Java
 * leaves a quoted one as it is.
 */
internal fun quotedForWindows(s: String): String {
    if ('"' !in s) return s
    val out = StringBuilder("\"")
    var slashes = 0
    for (ch in s) {
        if (ch == '\\') {
            slashes++
            continue
        }
        // backslashes mean something only before a quote
        repeat(if (ch == '"') slashes * 2 + 1 else slashes) { out.append('\\') }
        slashes = 0
        out.append(ch)
    }
    repeat(slashes * 2) { out.append('\\') }
    return out.append('"').toString()
}
