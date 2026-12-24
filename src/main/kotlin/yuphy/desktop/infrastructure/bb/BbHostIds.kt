// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path

/**
 * The ids under which servers of bb know this computer. A bb that runs here keeps its id in ~/.bb;
 * every server elsewhere this computer was added to as a machine has a folder in ~/.bb-machines.
 */
internal object BbHostIds {
    fun read(home: Path): Set<String> {
        val machines = home.resolve(".bb-machines")
        val folders =
            if (Files.isDirectory(machines)) Files.list(machines).use { it.toList() }
            else emptyList()
        return (listOf(home.resolve(".bb")) + folders).mapNotNullTo(HashSet()) { idIn(it) }
    }

    private fun idIn(folder: Path): String? =
        folder
            .resolve("host-id")
            .takeIf(Files::isRegularFile)
            ?.let { runCatching { Files.readString(it).trim() }.getOrNull() }
            ?.ifEmpty { null }
}
