// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path

/**
 * The ids under which servers of bb know this computer. A bb that runs here keeps its id in ~/.bb;
 * every server elsewhere this computer was added to as a machine has a folder in ~/.bb-machines.
 */
internal object BbHostIds {
    /**
     * Stronger than the candidates used by ordinary chat. Reject links and duplicate registrations.
     */
    fun registered(home: Path, id: String): Boolean {
        val root = home.toRealPath()
        fun matches(folder: Path): Boolean {
            val file = folder.resolve("host-id")
            return Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                file.toRealPath() == file &&
                Files.size(file) in 1..256 &&
                idIn(folder) == id
        }
        val machines = root.resolve(".bb-machines")
        val direct = matches(root.resolve(".bb"))
        if (!Files.isDirectory(machines)) return direct
        if (machines.toRealPath() != machines) return false
        val count = Files.list(machines).use { paths -> paths.filter(::matches).limit(2).count() }
        return if (direct) count == 0L else count == 1L
    }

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
