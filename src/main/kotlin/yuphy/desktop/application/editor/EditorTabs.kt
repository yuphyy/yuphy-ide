// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.port.EditRestriction
import yuphy.desktop.common.tr

internal enum class DocumentViewMode {
    ORIGINAL,
    SIMPLIFIED,
    TEXT,
}

/**
 * Open files and comparisons.
 *
 * @param onShown a tab that reads its content itself is shown
 */
class EditorTabs(
    internal val scope: ProjectScope,
    private val files: ProjectFiles,
    private val onSaved: () -> Unit = {},
    private val onShown: (Tab) -> Unit,
) {
    private val open = ArrayList<Tab>()
    private val contents = HashMap<String, TabContent>()
    val tabs: List<Tab>
        get() = open

    var current: Tab? = null
        private set

    var visible = false
        private set

    /** Zero hides the bar. Repeating Find puts the keyboard back in the same field. */
    var findRequest = 0
        private set(value) {
            field = value
            if (value == 0) findStart = null
        }

    internal class FindStart(val query: String, val line: Int)

    internal var findStart: FindStart? = null
        private set

    internal fun openMatch(match: ProjectMatch, query: String) {
        open(scope.base.resolve(match.path), match.line, selectLine = false)
        val editing = (current as? Tab.OpenFile)?.draft != null
        findStart = FindStart(if (editing) query else query.replace("\t", "    "), match.line)
        findRequest = 1
        scope.changed()
    }

    fun find(): Boolean {
        val tab = current ?: return false
        if (!visible || content(tab)?.rows.isNullOrEmpty()) return false
        if (tab is Tab.OpenFile) tab.view = DocumentViewMode.TEXT
        treeFocus = false
        findRequest++
        scope.changed()
        return true
    }

    fun closeFind(): Boolean {
        if (findRequest == 0) return false
        findRequest = 0
        scope.changed()
        return true
    }

    internal fun preview(tab: Tab.OpenFile, view: DocumentViewMode) {
        if (tab !== current) return
        if (view != DocumentViewMode.TEXT) findRequest = 0
        tab.view = view
        scope.changed()
    }

    internal fun restore(tabs: List<Tab.OpenFile>, selected: String?, shown: Boolean) {
        if (open.isNotEmpty() || tabs.isEmpty()) return
        open.addAll(tabs)
        val active = tabs.firstOrNull { it.name == selected } ?: tabs.first()
        current = active
        visible = shown
        read(active)
        scope.changed()
    }

    private var beforePulls: Tab? = null
    private var previousVisible = false

    internal fun leavePulls(restore: Boolean = false) {
        if (current !is Tab.Pulls) return
        val next = beforePulls?.takeIf { it in open } ?: open.lastOrNull { it !is Tab.Pulls }
        if (next != null) activate(next)
        visible = next != null && (!restore || previousVisible)
        scope.changed()
    }

    fun toggle() {
        visible = !visible
        if (!visible) findRequest = 0
        scope.changed()
    }

    /** Null while it is being read. */
    fun content(tab: Tab): TabContent? = contents[tab.key]

    fun show(tab: Tab) {
        val old = open.indexOfFirst { it.key == tab.key }
        if (old >= 0) {
            // Two chats can compare the same path against different originals.
            if (open[old] !== tab) contents.remove(tab.key)
            open[old] = tab
        } else open.add(tab)
        activate(tab)
    }

    fun activate(tab: Tab) {
        treeFocus = false
        if (tab is Tab.Pulls && current !is Tab.Pulls) {
            previousVisible = visible
            beforePulls = current
        }
        visible = true
        if (current !== tab) findRequest = 0
        current = tab
        read(tab)
        scope.changed()
    }

    internal fun cycle(backward: Boolean): Boolean {
        if (!visible || open.size < 2) return false
        val index = open.indexOf(current ?: return false)
        if (index < 0) return false
        val step = if (backward) -1 else 1
        activate(open[Math.floorMod(index + step, open.size)])
        return true
    }

    fun close(tab: Tab) {
        if (tab is Tab.OpenFile && tab.draft?.let { it.dirty || it.saving } == true) return
        if (tab is Tab.OpenFile) closeDraftComparison(tab)
        val i = open.indexOf(tab)
        if (i < 0) return
        if (current === tab && tab is Tab.Pulls) leavePulls(restore = true)
        open.removeAt(i)
        contents.remove(tab.key)
        if (current === tab) {
            findRequest = 0
            current = open.getOrNull(i) ?: open.lastOrNull()
            current?.let { if (it is Tab.OpenFile && content(it) == null) read(it) }
        }
        if (open.isEmpty()) visible = false
        scope.changed()
    }

    /** Comparisons with the last commit mean nothing after a new one. */
    fun closeUncommitted() = open.filter { it is Tab.Compare && it.change != null }.forEach(::close)

    /** The files may have changed on the disk. */
    fun reload(except: Tab.Compare? = null) {
        open.toList().forEach { if (it !== except) read(it) }
        checkMissing()
    }

    /** A decision may finish after the user switched tabs or opened another chat's comparison. */
    internal fun replaceReview(old: Tab.Compare, next: Tab.Compare, content: TabContent) {
        val index = open.indexOf(old)
        if (index < 0) return
        open[index] = next
        contents[old.key] = content
        if (current === old) {
            current = next
            findRequest = 0
        }
        scope.changed()
    }

    private var created: Path? = null
    private var moving: Path? = null

    internal fun changeEntry(
        entry: ProjectEntry,
        name: String,
        fail: (String) -> Unit,
        done: (Path) -> Unit,
    ) {
        val old = entry.original
        if (scope.talk || moving != null)
            return fail(tr("Folder unavailable.", "Папка недоступна."))
        if (
            old != null &&
                open.filterIsInstance<Tab.OpenFile>().any {
                    it.file.startsWith(old) &&
                        it.draft?.let { draft -> draft.dirty || draft.saving } == true
                }
        )
            return fail(
                tr("Save your edits before renaming.", "Перед переименованием сохраните правки.")
            )
        if (
            old != null &&
                runCatching {
                        open.filterIsInstance<Tab.OpenFile>().any {
                            it.file.startsWith(entry.parent.resolve(name))
                        }
                    }
                    .getOrDefault(false)
        )
            return fail(tr("That destination is already open.", "Путь уже открыт в редакторе."))
        moving = old
        scope.background({
            moving = null
            fail(it)
        }) {
            val path = entry.apply(scope.base, name)
            scope.ui {
                moving = null
                if (old != null) relocate(old, path)
                onSaved()
                if (old == null && !entry.folder) {
                    created = path
                    open(path)
                }
                done(path)
                scope.changed()
            }
        }
    }

    internal fun relocate(old: Path, path: Path) {
        for (tab in open.filterIsInstance<Tab.OpenFile>()) {
            if (!tab.file.startsWith(old)) continue
            val next = path.resolve(old.relativize(tab.file))
            if (open.any { it.key == Tab.OpenFile.keyOf(next) }) {
                tab.missing = true
                continue
            }
            val content = contents.remove(tab.key)
            tab.move(next, files.relative(next))
            if (content != null) contents[tab.key] = content
            if (tab === current) requestEditor()
        }
    }

    internal var treeFocus = false
    internal var focusEvent = 0

    internal fun requestEditor() {
        treeFocus = false
        focusEvent++
        scope.changed()
    }

    internal fun fromTree(file: Path) {
        val selected = (current as? Tab.OpenFile)?.file
        if (file != selected || !visible) open(file)
        treeFocus = true
        scope.changed()
    }

    private fun read(tab: Tab) {
        if (tab is Tab.OpenFile && tab.missing) return
        if (tab is Tab.OpenFile && tab.draft != null) return
        val revision =
            when (tab) {
                is Tab.OpenFile -> ++tab.revision
                is Tab.Compare -> ++tab.revision
                else -> 0
            }
        val previous = content(tab)
        val load: () -> TabContent =
            when (tab) {
                is Tab.Pulls -> return
                is Tab.GitFlow -> return onShown(tab)
                is Tab.OpenFile -> ({ TabContent.refresh(tab.file, scope, previous) })
                is Tab.Compare -> ({ TabContent.read(tab.file, tab.before, scope, tab.journal) })
                is Tab.Versions -> ({ TabContent.compare(tab.name, tab.before, tab.after) })
            }
        scope.background {
            val content = load()
            if (content === previous) return@background
            scope.ui {
                if (tab is Tab.OpenFile && (revision != tab.revision || tab.draft != null))
                    return@ui
                if (tab is Tab.Compare && revision != tab.revision) return@ui
                if (open.any { it === tab }) {
                    contents[tab.key] = content
                    if (tab is Tab.OpenFile && tab.file == created) {
                        created = null
                        edit(tab)
                    }
                    if (current === tab && content.rows.isEmpty()) findRequest = 0
                    scope.changed()
                }
            }
        }
    }

    internal fun copyViewed(tab: Tab.OpenFile, destination: Path) {
        if (tab !== current || tab.draft != null || tab.missing) return
        val reason = content(tab)?.restriction
        if (reason != EditRestriction.ACCESS && reason != EditRestriction.READ_ONLY) return
        val source = tab.file
        scope.background {
            val saved = runCatching { scope.copyInProject(source, destination) }.isSuccess
            scope.ui {
                if (saved) open(destination)
                else
                    scope.flash(
                        tr(
                            "Choose a new file in a writable project folder. The original is unchanged.",
                            "Выберите новое имя в доступной для записи папке проекта. Исходный файл сохранён без изменений.",
                        )
                    )
            }
        }
    }

    internal fun checkEditing(tab: Tab.OpenFile) {
        if (tab !== current || tab.draft != null || content(tab)?.restriction == null) return
        read(tab)
        scope.changed()
    }

    internal fun edit(tab: Tab.OpenFile) {
        if (moving?.let { tab.file.startsWith(it) } == true) return
        val source = content(tab)?.editSource ?: return
        if (tab !== current || tab.draft != null) return
        treeFocus = false
        tab.draft = FileDraft(source).also { it.caret = tab.caret.coerceIn(0, it.text.length) }
        findRequest = 0
        scope.changed()
    }

    internal fun finishEditing(tab: Tab.OpenFile) {
        if (tab.draft?.saving == true) return
        closeDraftComparison(tab)
        tab.draft = null
        if (current === tab) findRequest = 0
        contents.remove(tab.key)
        read(tab)
        scope.changed()
    }

    internal fun save(tab: Tab.OpenFile, undo: Boolean = false, done: (Boolean) -> Unit = {}) {
        val draft = tab.draft ?: return
        if (tab.missing || moving?.let { tab.file.startsWith(it) } == true) return done(false)
        if (tab !in open || !undo && !draft.dirty) return
        draft.save(scope, tab.file, undo) { success ->
            if (success) {
                closeDraftComparison(tab)
                onSaved()
            }
            done(success)
        }
    }

    internal fun compareDraft(tab: Tab.OpenFile) {
        val draft = tab.draft ?: return
        val disk = draft.conflict?.text ?: return
        show(Tab.Versions(tab.name, "", disk, draft.text, tab))
    }

    private fun closeDraftComparison(tab: Tab.OpenFile) {
        open.firstOrNull { it is Tab.Versions && it.draftFile === tab }?.let(::close)
    }

    // ---------------------------------------------------------------- files --

    fun open(file: Path, line: Int = 0, selectLine: Boolean = true) {
        val path = file.toAbsolutePath().normalize()
        val key = Tab.OpenFile.keyOf(path)
        val tab =
            open.firstOrNull { it.key == key } as Tab.OpenFile?
                ?: Tab.OpenFile(path, files.relative(path))
        tab.line = line
        tab.view =
            if (line == 0 && (tab !== current || findRequest == 0)) DocumentViewMode.ORIGINAL
            else DocumentViewMode.TEXT
        tab.selectLine = selectLine
        if (findStart != null || line > 0) findRequest = 0
        tab.jump++
        show(tab)
    }

    /**
     * Opens what the agent has written in its answer: a path, maybe with a line, or only a name.
     */
    fun open(mention: String) {
        val parts = PLACE.matchEntire(mention.trim())?.groupValues
        val name = (parts?.get(1) ?: mention.trim()).removePrefix("./")
        val line = parts?.get(2)?.toIntOrNull() ?: 0
        scope.background {
            val file = files.locate(name)
            scope.ui {
                if (file != null) open(file, line)
                else
                    scope.flash(
                        tr(
                            "The file was not found in the project: ",
                            "Файл не найден в проекте: ",
                        ) + name
                    )
            }
        }
    }

    private companion object {
        /** "src/Shop.java:10" or "src/Shop.java:10-20" */
        val PLACE = Regex("""^(.*?):(\d+)(?:[-–:]\d+)?$""")
    }
}
