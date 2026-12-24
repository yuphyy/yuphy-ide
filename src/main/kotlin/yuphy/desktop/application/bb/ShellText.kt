// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

/** Words of a script for sh. */
object ShellText {
    fun quote(s: String): String =
        if (s.isNotEmpty() && s.all { it.isLetterOrDigit() && it.code < 128 || it in "-_./:=,@+" })
            s
        else "'" + s.replace("'", "'\\''") + "'"
}
