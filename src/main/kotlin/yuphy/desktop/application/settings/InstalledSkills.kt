// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.settings

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.common.tr
import yuphy.engine.file.Folders
import yuphy.engine.skill.Skill
import yuphy.engine.skill.Skills

/** Skills of the user: adding them from archives and removing them. */
class InstalledSkills(private val root: Path) {
    /** @param good false when one of the archives could not be used */
    class Outcome(val text: String, val good: Boolean)

    fun list(): List<Skill> = Skills.list(root)

    /** Installs everything the archives have. A bad archive does not stop the others. Slow. */
    fun add(archives: List<Path>): Outcome {
        val names = ArrayList<String>()
        var problem: String? = null
        for (archive in archives) try {
            names += install(archive)
        } catch (e: IOException) {
            problem = "${archive.fileName}: ${e.message}"
        }
        return problem?.let { Outcome(it, false) }
            ?: Outcome(tr("Added: ", "Добавлено: ") + names.joinToString(), true)
    }

    private fun install(archive: Path): List<String> {
        val staging = Files.createTempDirectory("skills")
        try {
            return Skills.unpack(archive, staging).map { skill ->
                Skills.install(skill, root)
                skill.name()
            }
        } finally {
            runCatching { Folders.delete(staging) }
        }
    }

    /** @return null, or why it could not be removed */
    fun remove(name: String): String? =
        runCatching { Skills.remove(root, name) }.exceptionOrNull()?.let { it.message ?: "" }
}
