// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import yuphy.desktop.application.port.ProjectRegistry
import yuphy.desktop.common.tr
import yuphy.engine.api.ProjectInfo

/** Gives every project a folder of its own for its chats. */
class OpenProjects(private val dataDir: Path) : ProjectRegistry {
    @Volatile private var open: List<ProjectInfo> = emptyList()

    override fun exists(dir: Path): Boolean = Files.isDirectory(dir)

    private val reserved = mutableSetOf<Path>()

    override fun whileClosed(dir: Path, action: () -> Unit) {
        synchronized(this) {
            check(open.none { it.base().startsWith(dir) } && reserved.add(dir)) {
                tr("Close the task first", "Сначала закройте задачу")
            }
        }
        try {
            action()
        } finally {
            synchronized(this) { reserved.remove(dir) }
        }
    }

    @Synchronized
    override fun open(dir: Path): ProjectInfo {
        val base = dir.toAbsolutePath().normalize()
        open
            .firstOrNull { it.base() == base }
            ?.let {
                return it
            }
        check(reserved.none { base.startsWith(it) }) { tr("Folder in use", "Папка занята") }
        return add(describe(base))
    }

    override fun describe(dir: Path): ProjectInfo {
        val base = dir.toAbsolutePath().normalize()
        val name = base.fileName?.toString() ?: base.toString()
        return ProjectInfo(keyOf(base, name), name, base)
    }

    /**
     * A name for the folder with the chats of the project: projects with the same name must not get
     * the same one.
     */
    private fun keyOf(base: Path, name: String): String {
        val hash =
            HexFormat.of()
                .formatHex(
                    MessageDigest.getInstance("SHA-1").digest(base.toString().toByteArray()),
                    0,
                    5,
                )
        return name.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(32).ifEmpty { "project" } +
            "-" +
            hash
    }

    override fun talk(): ProjectInfo {
        open
            .firstOrNull { it.talk() }
            ?.let {
                return it
            }
        val dir = Files.createDirectories(dataDir.resolve(ProjectInfo.TALK).resolve("files"))
        return add(ProjectInfo(ProjectInfo.TALK, tr("Chat", "Чат"), dir))
    }

    private fun add(project: ProjectInfo): ProjectInfo = project.also { open = open + it }

    override fun close(project: ProjectInfo) {
        open = open.filter { it.key() != project.key() }
    }
}
