// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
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
