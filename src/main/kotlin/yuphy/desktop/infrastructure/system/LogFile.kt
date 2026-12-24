// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import yuphy.engine.common.Secrecy

/** Mistakes of the program, for the one who looks for their reason. */
class LogFile(private val dir: Path) {
    private val file = dir.resolve("log.txt")

    fun write(message: String, error: Throwable?) {
        runCatching {
            Files.createDirectories(dir)
            if (Files.exists(file) && Files.size(file) > MAX_SIZE) Files.delete(file)
            Files.writeString(
                file,
                "${LocalDateTime.now()} " +
                    Secrecy.mask(message + (error?.let { "\n" + it.stackTraceToString() } ?: "")) +
                    "\n",
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND,
            )
        }
    }

    private companion object {
        const val MAX_SIZE = 2_000_000
    }
}
