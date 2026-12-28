// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.system

import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr

/** Windows of the system that choose files and folders. */
class FileDialogs(private val window: Frame?) {
    /** @param near where to begin */
    fun folder(near: Path?, title: String = tr("Open a project", "Открыть проект")): Path? {
        if (MAC) {
            System.setProperty(MAC_FOLDERS, "true")
            try {
                return show(FileDialog(window, title, FileDialog.LOAD)).firstOrNull()
            } finally {
                System.setProperty(MAC_FOLDERS, "false")
            }
        }
        return try {
            val dialog = projectChooser(near, title, true)
            if (dialog.showOpenDialog(window) == JFileChooser.APPROVE_OPTION)
                dialog.selectedFile?.toPath()
            else null
        } catch (_: InvalidPathException) {
            JOptionPane.showMessageDialog(
                window,
                tr(
                    "Cannot read this folder name. Check the system encoding and select the folder again.",
                    "Не удалось прочитать имя папки. Проверьте кодировку системы и выберите папку снова.",
                ),
            )
            null
        }
    }

    /** @param ending only files with it are offered, ".zip" */
    fun files(title: String, ending: String? = null): List<Path> {
        if (WINDOWS && ending == null) {
            val chooser = projectChooser(null, title, false)
            if (chooser.showOpenDialog(window) != JFileChooser.APPROVE_OPTION) return emptyList()
            val selection = selectedAttachments(chooser)
            if (selection.isEmpty())
                JOptionPane.showMessageDialog(
                    window,
                    tr(
                        "File no longer available. Select the files again.",
                        "Файл больше недоступен. Выберите файлы заново.",
                    ),
                )
            return selection
        }
        val dialog = FileDialog(window, title, FileDialog.LOAD)
        dialog.isMultipleMode = true
        if (ending != null) {
            if (WINDOWS) dialog.file = "*$ending"
            else dialog.setFilenameFilter { _, name -> name.lowercase().endsWith(ending) }
        }
        return show(dialog)
    }

    fun saveCopy(name: String): Path? {
        val dialog = FileDialog(window, tr("Save a copy", "Сохранить копию"), FileDialog.SAVE)
        dialog.file = name
        return try {
            show(dialog).firstOrNull()
        } finally {
            dialog.dispose()
        }
    }

    private fun show(dialog: FileDialog): List<Path> {
        dialog.isVisible = true
        return dialog.files.map { it.toPath() }
    }

    private companion object {
        const val MAC_FOLDERS = "apple.awt.fileDialogForDirectories"
    }
}
