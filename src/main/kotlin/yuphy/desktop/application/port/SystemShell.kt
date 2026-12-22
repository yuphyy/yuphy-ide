package yuphy.desktop.application.port

import java.nio.file.Path

/** Other programs of the user. Each action returns null or a message for the user. */
interface SystemShell {
    /** Opens a page in the browser. */
    fun browse(url: String): String?

    fun open(file: Path): String?

    /** Shows a file in the file manager. */
    fun reveal(file: Path): String?
}
