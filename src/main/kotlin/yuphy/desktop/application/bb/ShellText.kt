package yuphy.desktop.application.bb

/** Words of a script for sh. */
object ShellText {
    fun quote(s: String): String =
        if (s.isNotEmpty() && s.all { it.isLetterOrDigit() && it.code < 128 || it in "-_./:=,@+" })
            s
        else "'" + s.replace("'", "'\\''") + "'"
}
