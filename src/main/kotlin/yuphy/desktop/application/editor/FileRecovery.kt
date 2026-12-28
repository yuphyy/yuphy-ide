// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.common.tr

private data class OpenPath(val tab: Tab.OpenFile, val path: Path, val revision: Int) {
    fun current(editor: EditorTabs) =
        tab in editor.tabs && tab.file == path && tab.revision == revision
}

private fun EditorTabs.paths() =
    tabs
        .filterIsInstance<Tab.OpenFile>()
        .filter { it.file.startsWith(scope.base) && !it.missing }
        .map { OpenPath(it, it.file, it.revision) }

internal fun EditorTabs.checkMissing() {
    val open = paths()
    if (open.isEmpty()) return
    scope.background {
        val gone = open.filter { Files.notExists(it.path, NOFOLLOW_LINKS) }
        if (gone.isNotEmpty())
            scope.ui {
                for (item in gone) if (item.current(this)) item.tab.missing = true
                scope.changed()
            }
    }
}

// A picker can move a file twice, even when the selection is eventually cancelled.
internal fun EditorTabs.aroundPicker(show: () -> Unit, refresh: () -> Unit) {
    val open = paths()
    if (open.isEmpty()) return show()
    scope.background {
        val keys = open.associateWith { identity(it.path) }
        scope.ui {
            try {
                show()
            } finally {
                scope.background({ refresh() }) {
                    val gone = open.filter { Files.notExists(it.path, NOFOLLOW_LINKS) }
                    val matches =
                        gone
                            .groupBy { it.path.parent }
                            .flatMap { (parent, items) ->
                                val wanted = items.mapNotNull { keys[it] }.toSet()
                                val paths =
                                    if (wanted.isEmpty()) emptyMap()
                                    else
                                        Files.list(parent).use { entries ->
                                            val candidates =
                                                entries.limit(MAX_SIBLINGS + 1L).toList()
                                            if (candidates.size > MAX_SIBLINGS) emptyMap()
                                            else
                                                candidates
                                                    .mapNotNull { candidate ->
                                                        identity(candidate)
                                                            ?.takeIf { it in wanted }
                                                            ?.let { it to candidate }
                                                    }
                                                    .groupBy({ it.first }, { it.second })
                                        }
                                items.map { item ->
                                    val target =
                                        paths[keys[item]]?.singleOrNull()?.takeIf {
                                            scope.services.editorStorage.writable(scope.base, it)
                                        }
                                    item to target
                                }
                            }
                    scope.ui {
                        for ((item, target) in matches) {
                            if (item.tab !in tabs || item.tab.file != item.path) continue
                            if (target == null || item.tab.draft?.saving == true)
                                item.tab.missing = true
                            else relocate(item.path, target)
                        }
                        refresh()
                    }
                }
            }
        }
    }
}

private const val MAX_SIBLINGS = 10000

private fun EditorTabs.identity(path: Path) = scope.services.editorStorage.fileIdentity(path)

internal fun EditorTabs.recover(tab: Tab.OpenFile, path: Path, copy: Boolean) {
    if (!tab.missing || tab !in tabs || tab.draft?.saving == true) return
    val source = tab.draft?.source ?: content(tab)?.editSource
    val text = tab.draft?.text
    val original = tab.file
    val target = path.toAbsolutePath().normalize()
    if (tabs.any { it !== tab && it.key == Tab.OpenFile.keyOf(target) })
        return scope.flash(tr("That file is already open.", "Этот файл уже открыт."))
    scope.background({
        scope.flash(
            tr(
                "Choose an available project file or save to a new name.",
                "Выберите доступный файл проекта или сохраните под новым именем.",
            )
        )
    }) {
        if (copy) {
            require(source != null)
            scope.services.editorStorage.saveDocument(
                target,
                if (text != null) source.encode(text) else source.bytes,
            )
            scope.ui {
                scope.flash(
                    tr(
                        "Copy saved. The original tab stays open.",
                        "Копия сохранена. Исходная вкладка остаётся открытой.",
                    )
                )
            }
        } else {
            require(scope.services.editorStorage.writable(scope.base, target))
            if (source != null)
                require(
                    Files.newInputStream(target, NOFOLLOW_LINKS)
                        .use { it.readNBytes(source.bytes.size + 1) }
                        .contentEquals(source.bytes)
                )
            scope.ui {
                if (tab in tabs && tab.file == original && tab.missing) {
                    if (original == target) tab.missing = false else relocate(original, target)
                    reload()
                    scope.changed()
                }
            }
        }
    }
}
