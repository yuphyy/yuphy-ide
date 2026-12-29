// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.ui.system

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.*
import javax.swing.plaf.basic.BasicFileChooserUI
import yuphy.desktop.common.tr

/** FileSystemView caches the OS language, even after switching languages in the app. */
internal fun newProjectFolder(parent: Path, name: String): Path {
    require(
        name.isNotBlank() &&
            name != "." &&
            name != ".." &&
            parent.resolve(name).parent == parent &&
            name == parent.resolve(name).fileName.toString()
    )
    for (index in 1..1000) {
        val target = parent.resolve(if (index == 1) name else "$name ($index)")
        try {
            return Files.createDirectory(target)
        } catch (_: FileAlreadyExistsException) {
            continue
        }
    }
    throw FileAlreadyExistsException(name)
}

private fun folderButton(dialog: JFileChooser) =
    JButton(tr("New folder", "Новая папка")).apply {
        addActionListener {
            val dir = dialog.currentDirectory ?: return@addActionListener
            val name = tr("New folder", "Новая папка")
            isEnabled = false
            object : SwingWorker<Path, Unit>() {
                    override fun doInBackground() = newProjectFolder(dir.toPath(), name)

                    override fun done() {
                        isEnabled = true
                        if (!dialog.isShowing || dir != dialog.currentDirectory) return
                        val created = runCatching { get() }.getOrNull()
                        if (created == null) {
                            JOptionPane.showMessageDialog(
                                dialog,
                                tr(
                                    "Cannot create a folder here. Check permissions or choose another location.",
                                    "Не удалось создать папку. Проверьте права или выберите другое место.",
                                ),
                            )
                            return
                        }
                        dialog.rescanCurrentDirectory()
                        dialog.selectedFile = created.toFile()
                        dialog.ensureFileIsVisible(created.toFile())
                    }
                }
                .execute()
        }
    }

/** Swing reads these strings while constructing its UI. Keep overrides local to the chooser. */
internal fun projectChooser(near: Path?, title: String, folders: Boolean): JFileChooser {
    val labels =
        mapOf(
            "lookInLabelText" to tr("Look in", "Папка"),
            "fileNameLabelText" to tr("File name", "Имя файла"),
            "folderNameLabelText" to tr("Folder name", "Имя папки"),
            "filesOfTypeLabelText" to tr("Files of type", "Тип файлов"),
            "acceptAllFileFilterText" to tr("All files", "Все файлы"),
            "openButtonText" to tr("Open", "Открыть"),
            "openButtonToolTipText" to tr("Open selection", "Открыть выбранное"),
            "directoryOpenButtonText" to tr("Open", "Открыть"),
            "directoryOpenButtonToolTipText" to tr("Open folder", "Открыть папку"),
            "cancelButtonText" to tr("Cancel", "Отмена"),
            "cancelButtonToolTipText" to tr("Cancel", "Отмена"),
            "newFolderActionLabelText" to tr("New folder", "Новая папка"),
            "newFolderToolTipText" to tr("Create new folder", "Создать папку"),
            "newFolderAccessibleName" to tr("New folder", "Новая папка"),
            "upFolderToolTipText" to tr("Up one level", "На уровень выше"),
            "homeFolderToolTipText" to tr("Home", "Домашняя папка"),
            "listViewButtonToolTipText" to tr("List", "Список"),
            "detailsViewButtonToolTipText" to tr("Details", "Таблица"),
            "viewMenuButtonToolTipText" to tr("View", "Вид"),
            "viewMenuLabelText" to tr("View", "Вид"),
            "refreshActionLabelText" to tr("Refresh", "Обновить"),
            "listViewActionLabelText" to tr("List", "Список"),
            "detailsViewActionLabelText" to tr("Details", "Таблица"),
            "fileNameHeaderText" to tr("Name", "Имя"),
            "fileSizeHeaderText" to tr("Size", "Размер"),
            "fileTypeHeaderText" to tr("Type", "Тип"),
            "fileDateHeaderText" to tr("Modified", "Дата изменения"),
            "fileAttrHeaderText" to tr("Attributes", "Атрибуты"),
        )
    val previous =
        labels
            .mapKeys { "FileChooser." + it.key }
            .mapValues { (key, value) -> UIManager.put(key, value) }
    return try {
        val dialog = JFileChooser(near?.toFile() ?: File(System.getProperty("user.home")))
        dialog.dialogTitle = title
        // The default filter resolves its description again after the dialog is shown.
        val description = if (folders) tr("Folders", "Папки") else tr("All files", "Все файлы")
        dialog.isAcceptAllFileFilterUsed = false
        dialog.fileFilter =
            object : javax.swing.filechooser.FileFilter() {
                override fun accept(file: File) = !folders || file.isDirectory

                override fun getDescription() = description
            }
        val ui = dialog.ui as? BasicFileChooserUI
        if (folders) {
            dialog.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialog.accessory = JPanel().apply { add(folderButton(dialog)) }
        } else {
            dialog.isMultiSelectionEnabled = true
            // F2 in the Swing file pane publishes the renamed selection via setSelectedFiles.
            dialog.addPropertyChangeListener(JFileChooser.SELECTED_FILES_CHANGED_PROPERTY) {
                val selected = dialog.selectedFiles
                if (selected.isNotEmpty() && selected.all { file -> file.isFile })
                    ui?.fileName =
                        if (selected.size == 1) selected.single().name
                        else selected.joinToString(" ") { file -> "\"" + file.name + "\"" }
            }
        }
        dialog
    } finally {
        previous.forEach { (key, value) -> UIManager.put(key, value) }
    }
}

internal fun selectedAttachments(dialog: JFileChooser): List<Path> {
    val files = dialog.selectedFiles.toList().ifEmpty { listOfNotNull(dialog.selectedFile) }
    return if (files.isEmpty() || files.any { !it.isFile }) emptyList()
    else files.map { it.toPath() }
}
