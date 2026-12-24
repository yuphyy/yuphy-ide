// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.common.writeAtomically

/**
 * How a second start asks the program that is already open to show a folder: through a small file.
 */
class StartRequests(home: Path) {
    private val file = home.resolve("open-request")

    /** An empty folder only brings the window to the front. */
    fun send(folder: String) = writeAtomically(file, folder)

    /** The folder that was asked for, or null when nobody has asked. */
    fun take(): String? =
        try {
            if (!Files.exists(file)) null
            else Files.readString(file).trim().also { Files.deleteIfExists(file) }
        } catch (e: IOException) {
            null // it is being written or read right now: the next look will find it
        }
}
