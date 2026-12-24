// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.awt.Desktop
import java.net.URI
import java.nio.file.Path
import yuphy.desktop.application.port.SystemShell
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr

/** Opens pages, files and folders in other programs of the user. */
class DesktopShell : SystemShell {
    override fun browse(url: String): String? = attempt {
        require(url.startsWith("https://") || url.startsWith("http://")) { url }
        Desktop.getDesktop().browse(URI.create(url))
    }

    override fun open(file: Path): String? = attempt { Desktop.getDesktop().open(file.toFile()) }

    override fun reveal(file: Path): String? = attempt {
        when {
            WINDOWS -> ProcessBuilder("explorer.exe", "/select,", file.toString()).start()
            MAC -> ProcessBuilder("open", "-R", file.toString()).start()
            else -> Desktop.getDesktop().open(file.parent.toFile())
        }
    }

    private fun attempt(action: () -> Unit): String? =
        try {
            action()
            null
        } catch (e: Exception) {
            tr("Could not open: ", "Не удалось открыть: ") + (e.message ?: e.javaClass.simpleName)
        }
}
