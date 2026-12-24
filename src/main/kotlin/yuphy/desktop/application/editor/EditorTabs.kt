package yuphy.desktop.application.editor

import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.common.tr

/**
 * Open files and comparisons.
 *
 * @param onShown a tab that reads its content itself is shown
 */
class EditorTabs(
    private val scope: ProjectScope,
    private val files: ProjectFiles,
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
        findStart = FindStart(query.replace("\t", "    "), match.line)
        findRequest = 1
        scope.changed()
    }

    fun find(): Boolean {
        val tab = current ?: return false
        if (!visible || content(tab)?.rows.isNullOrEmpty()) return false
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
        visible = true
        if (current !== tab) findRequest = 0
        current = tab
        read(tab)
        scope.changed()
    }

    fun close(tab: Tab) {
        val i = open.indexOf(tab)
        if (i < 0) return
        open.removeAt(i)
        contents.remove(tab.key)
        if (current === tab) {
            findRequest = 0
            current = open.getOrNull(i) ?: open.lastOrNull()
        }
        if (open.isEmpty()) visible = false
        scope.changed()
    }

    /** Comparisons with the last commit mean nothing after a new one. */
    fun closeUncommitted() = open.filter { it is Tab.Compare && it.change != null }.forEach(::close)

    /** The files may have changed on the disk. */
    fun reload() = open.toList().forEach(::read)

    private fun read(tab: Tab) {
        val load: () -> TabContent =
            when (tab) {
                is Tab.GitFlow -> return onShown(tab)
                is Tab.OpenFile -> ({ TabContent.read(tab.file, null) })
                is Tab.Compare -> ({ TabContent.read(tab.file, tab.before) })
                is Tab.Versions -> ({ TabContent.compare(tab.name, tab.before, tab.after) })
            }
        scope.background {
            val content = load()
            scope.ui {
                if (open.any { it === tab }) {
                    contents[tab.key] = content
                    if (current === tab && content.rows.isEmpty()) findRequest = 0
                    scope.changed()
                }
            }
        }
    }

    // ---------------------------------------------------------------- files --

    fun open(file: Path, line: Int = 0, selectLine: Boolean = true) {
        val path = file.toAbsolutePath().normalize()
        val key = Tab.OpenFile.keyOf(path)
        val tab =
            open.firstOrNull { it.key == key } as Tab.OpenFile?
                ?: Tab.OpenFile(path, files.relative(path))
        tab.line = line
        tab.selectLine = selectLine
        if (findStart != null) findRequest = 0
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
