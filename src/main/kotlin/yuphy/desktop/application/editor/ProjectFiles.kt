package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.engine.file.FileIndex
import yuphy.engine.file.SkippedFolders

/** A line of the project tree. */
class TreeEntry(val path: Path, val folder: Boolean)

/** The tree of the project and the search for files. */
class ProjectFiles(private val scope: ProjectScope) {
    private val base = scope.base
    private val index = FileIndex()

    /** Grows when the tree may have changed. */
    var treeVersion = 0
        private set

    fun changed() {
        treeVersion++
    }

    fun children(dir: Path, then: (List<TreeEntry>) -> Unit) =
        scope.background {
            val list = list(dir)
            scope.ui { then(list) }
        }

    /** Folders first, then files. */
    private fun list(dir: Path): List<TreeEntry> =
        try {
            Files.list(dir)
                .use { s -> s.map { TreeEntry(it, Files.isDirectory(it)) }.toList() }
                .filter { !it.folder || it.path.fileName.toString() !in SkippedFolders.NAMES }
                .sortedWith(compareBy({ !it.folder }, { it.path.fileName.toString().lowercase() }))
        } catch (e: IOException) {
            emptyList()
        }

    fun find(query: String, then: (List<String>) -> Unit) =
        scope.background {
            val found = find(query)
            scope.ui { then(found) }
        }

    private fun find(query: String): List<String> = index.find(base, query, MAX_FOUND)

    /** A file by its path or only by its name. Slow. */
    fun locate(name: String): Path? {
        val direct = runCatching { base.resolve(name).normalize() }.getOrNull()
        if (direct != null && Files.isRegularFile(direct)) return direct
        return find(name.substringAfterLast('/').substringAfterLast('\\'))
            .firstOrNull { it == name || it.endsWith("/$name") }
            ?.let(base::resolve)
    }

    fun relative(file: Path): String =
        if (file.startsWith(base)) base.relativize(file).toString().replace('\\', '/')
        else file.toString()

    private companion object {
        const val MAX_FOUND = 40
    }
}
