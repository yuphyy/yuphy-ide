// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.port.DiskChange
import yuphy.desktop.common.tr
import yuphy.engine.change.FileJournal
import yuphy.engine.file.TextFile

/** The original bytes include details that the editor does not display, such as a BOM. */
internal class EditSource(val bytes: ByteArray, val format: TextFile, val previous: ByteArray?) {
    fun encode(input: String): ByteArray {
        val normalized = input.replace("\r\n", "\n").replace('\r', '\n')
        val text =
            when {
                format.text().endsWith('\n') && !normalized.endsWith('\n') -> normalized + "\n"
                !format.text().endsWith('\n') -> normalized.trimEnd('\n')
                else -> normalized
            }
        if (text.any(::unsupported) || !Charsets.UTF_8.newEncoder().canEncode(text))
            throw IOException(
                tr("The edit contains invalid text.", "В правке есть недопустимые символы.")
            )
        val result = format.encode(text)
        if (result.size > TabContent.MAX_TEXT)
            throw IOException(
                tr(
                    "The file would exceed 4 MB. Shorten the text.",
                    "Файл превысит 4 МБ. Сократите текст.",
                )
            )
        return result
    }

    companion object {
        private fun unsupported(char: Char) = char.isISOControl() && char != '\n' && char != '\t'

        fun read(scope: ProjectScope, file: Path, bytes: ByteArray, format: TextFile): EditSource? {
            if (
                scope.talk || format.charset() != Charsets.UTF_8 || format.text().any(::unsupported)
            )
                return null
            // Mixed line endings would be silently rewritten by normalization.
            val windows = bytes.count { it == '\r'.code.toByte() }
            if (windows != 0 && windows != format.text().count { it == '\n' }) return null
            if (!scope.services.editorStorage.writable(scope.base, file)) return null
            return EditSource(
                bytes,
                format,
                FileJournal.previousEdit(scope.dataDir, file, bytes, TabContent.MAX_TEXT.toInt()),
            )
        }
    }
}

/**
 * One tab's unsaved text survives switching projects, reloading the tree and changing languages.
 */
internal class FileDraft(source: EditSource) {
    var source = source
        private set

    var text = source.format.text()
        private set

    var dirty = false
        private set

    var saving = false
        private set

    var conflict: DiskChange? = null
        private set

    var problem: String? = null
        private set

    var caret = 0

    fun change(value: String) {
        if (saving || text == value) return
        text = value
        dirty = value != source.format.text()
        problem = null
    }

    fun save(scope: ProjectScope, file: Path, undo: Boolean, done: (Boolean) -> Unit) {
        if (saving || undo && (dirty || source.previous == null)) return
        val original = source
        val input = text
        saving = true
        problem = null
        scope.changed()
        scope.background({ message ->
            saving = false
            problem = message
            scope.changed()
            done(false)
        }) {
            val bytes = if (undo) requireNotNull(original.previous) else original.encode(input)
            val result =
                if (original.bytes.contentEquals(bytes))
                    EditSource(bytes, original.format, original.previous)
                else EditSource(bytes, requireNotNull(TextFile.decode(bytes)), original.bytes)
            val changed =
                try {
                    scope.services.editorStorage.replace(
                        scope.base,
                        scope.dataDir,
                        file,
                        original.bytes,
                        bytes,
                    )
                } catch (e: IOException) {
                    throw IOException(
                        tr(
                            "Could not save. Check write access and free space, then try again.",
                            "Не удалось сохранить файл. Проверьте права на запись и свободное место, затем повторите попытку.",
                        ),
                        e,
                    )
                }
            scope.ui {
                saving = false
                conflict = changed
                if (changed == null) {
                    source = result
                    text = result.format.text()
                    dirty = false
                }
                scope.changed()
                done(changed == null)
            }
        }
    }
}
