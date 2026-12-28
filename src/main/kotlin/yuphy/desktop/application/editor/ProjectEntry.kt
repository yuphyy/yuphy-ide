// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.common.tr

/** A single explicit operation by the user. A name is never interpreted as a path. */
internal data class ProjectEntry(
    val parent: Path,
    val folder: Boolean,
    val original: Path? = null,
) {
    fun apply(base: Path, name: String): Path {
        require(
            name.isNotBlank() &&
                name == name.trim() &&
                !name.endsWith('.') &&
                name.none { it.isISOControl() || it in "/\\:*?\"<>|" } &&
                !name.equals(".git", true) &&
                !reserved.matches(name.substringBefore('.').trimEnd())
        ) {
            tr("Enter one valid name, without a path.", "Введите допустимое имя без пути.")
        }
        require(
            parent.startsWith(base) &&
                parent == parent.normalize() &&
                base.relativize(parent).none { it.toString().equals(".git", true) } &&
                parent.toRealPath() == base.toRealPath().resolve(base.relativize(parent))
        ) {
            tr("Choose a folder inside this project.", "Выберите папку внутри этого проекта.")
        }
        val path = parent.resolve(name)
        try {
            if (Files.exists(path, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(name)
            if (original == null)
                return if (folder) Files.createDirectory(path) else Files.createFile(path)
            require(
                original.parent == parent &&
                    !original.fileName.toString().equals(".git", true) &&
                    original.toRealPath() == parent.toRealPath().resolve(original.fileName) &&
                    if (folder) Files.isDirectory(original, NOFOLLOW_LINKS)
                    else Files.isRegularFile(original, NOFOLLOW_LINKS)
            ) {
                tr(
                    "The item has changed. Refresh the project.",
                    "Объект изменился. Обновите дерево проекта.",
                )
            }
            return Files.move(original, path)
        } catch (e: FileAlreadyExistsException) {
            throw IOException(tr("This name is already taken.", "Это имя уже занято."), e)
        } catch (e: IOException) {
            throw IOException(
                tr(
                    "Could not save. Check the folder and permissions.",
                    "Сохранить не удалось. Проверьте папку и права доступа.",
                ),
                e,
            )
        }
    }

    private companion object {
        val reserved = Regex("(?i)con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³]")
    }
}
