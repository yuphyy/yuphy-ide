// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** Two programs would overwrite each other's chats, so only the first one works. */
class InstanceLock(home: Path) {
    /** Is held until the program ends. */
    private val lock: FileLock? =
        FileChannel.open(
                Files.createDirectories(home).resolve("lock"),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
            )
            .tryLock()

    /** False when another program is open already. */
    val first: Boolean
        get() = lock != null
}
