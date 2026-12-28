// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.ui.system

import java.awt.Container
import java.nio.file.Files
import javax.swing.*
import javax.swing.plaf.basic.BasicFileChooserUI
import yuphy.desktop.testing.*
import yuphy.engine.common.Lang

internal fun projectChooserTests() {
    test("dialog language follows the IDE and both renamed attachments follow selection") {
        val dir = Files.createTempDirectory("Проект")
        val language = if (Lang.russian()) "ru" else "en"
        fun Container.buttons(): List<JButton> =
            components.filterIsInstance<JButton>() +
                components.filterIsInstance<Container>().flatMap { it.buttons() }
        SwingUtilities.invokeAndWait {
            val previous = UIManager.get("FileChooser.cancelButtonText")
            try {
                for (code in listOf("ru", "en")) {
                    Lang.set(code)
                    val dialog = projectChooser(dir, "Project", true)
                    val actions = dialog.buttons().map { it.text }
                    same(if (code == "ru") "Папки" else "Folders", dialog.fileFilter.description)
                    yes((if (code == "ru") "Новая папка" else "New folder") in actions)
                    yes((if (code == "ru") "Отмена" else "Cancel") in actions)
                    same(previous, UIManager.get("FileChooser.cancelButtonText"))
                }
                val files = projectChooser(dir, "Attach", false)
                var file = Files.writeString(dir.resolve("Как запустить.md"), "contents")
                files.selectedFiles = arrayOf(file.toFile())
                for (name in listOf("Запуск проекта.md", "Запуск приложения.md")) {
                    file = Files.move(file, dir.resolve(name))
                    files.selectedFiles = arrayOf(file.toFile())
                    same(name, (files.ui as BasicFileChooserUI).fileName)
                    same(listOf(file), selectedAttachments(files))
                }
                val other = Files.writeString(dir.resolve("Other.java"), "data")
                files.selectedFiles = arrayOf(file.toFile(), other.toFile())
                same(setOf(file, other), selectedAttachments(files).toSet())
                Files.delete(file)
                yes(selectedAttachments(files).isEmpty())
            } finally {
                Lang.set(language)
            }
        }
    }
}
