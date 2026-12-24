// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import yuphy.desktop.application.git.Branches
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.domain.git.BranchNames
import yuphy.desktop.ui.state.App
import yuphy.engine.git.GitStyle

/** What the field at the top is for. */
internal sealed class NameEntry {
    data object Find : NameEntry()

    /** A new branch from [from], or from where the project is now. */
    class New(val from: Branch?) : NameEntry()

    class Rename(val branch: Branch) : NameEntry()
}

/** A line of the list. */
internal sealed class Item {
    class Title(val text: String) : Item()

    class Go(val branch: Branch) : Item()

    class Make(val name: String, val from: Branch?, val lacks: Boolean) : Item()
}

/** The field of the window with branches, the list under it and what is chosen there. */
@Stable
internal class BranchWindowState(private val app: App, private val w: Workspace) {
    private val branches = w.branches
    val style: GitStyle =
        runCatching { GitStyle.of(app.settings.gitStyle(), w.base) }.getOrDefault(GitStyle.DEFAULT)
    var entry by mutableStateOf<NameEntry>(NameEntry.Find)
        private set

    var text by mutableStateOf("")
        private set

    private var index by mutableIntStateOf(0)
    /** The window closes by itself when the project gets to the chosen branch. */
    var leaving by mutableStateOf(false)

    fun type(words: String) {
        text = words
        index = 0
    }

    /** The field is for something else now. */
    fun begin(what: NameEntry, words: String = "") {
        entry = what
        type(words)
        branches.forget()
    }

    val items: List<Item>
        get() = findItems(branches, entry, text, style)

    private val rows: List<Item>
        get() = items.filter { it !is Item.Title }

    val chosen: Item?
        get() = rows.let { it.getOrNull(index.coerceIn(0, maxOf(0, it.size - 1))) }

    // ---------------------------------------------------------------- actions --

    fun go(branch: Branch) {
        leaving = true
        branches.go(branch)
    }

    fun pick(item: Item) {
        if (branches.doing != null) return
        when (item) {
            is Item.Go -> if (item.branch.current) app.showBranches(false) else go(item.branch)
            is Item.Make -> {
                leaving = true
                branches.create(item.name, item.from)
            }
            is Item.Title -> {}
        }
    }

    fun rename(branch: Branch) {
        if (text.isBlank() || branches.doing != null) return
        branches.rename(branch, text.trim())
        begin(NameEntry.Find)
    }

    /** The work with a branch has ended. */
    fun closeWhenDone() {
        if (!leaving || branches.doing != null) return
        leaving = false
        if (branches.problem != null || branches.question != null) return
        branches.done?.let(w.scope::flash)
        app.showBranches(false)
    }

    /** Returns true when the key means something here. */
    fun onKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val n = maxOf(1, rows.size)
        when (e.key) {
            Key.DirectionDown -> index = (index + 1) % n
            Key.DirectionUp -> index = (index + n - 1) % n
            Key.Enter,
            Key.NumPadEnter -> enter()
            else -> return false
        }
        return true
    }

    private fun enter() {
        val now = entry
        if (now is NameEntry.Rename) rename(now.branch) else chosen?.let(::pick)
    }
}

private fun findItems(b: Branches, t: NameEntry, text: String, style: GitStyle): List<Item> {
    val all = b.list ?: return emptyList()
    val q = text.trim()
    val name = BranchNames.nameFor(q, style)
    val make =
        if (name.isEmpty() || all.any { it.server.isEmpty() && it.name == name }) null
        else Item.Make(name, (t as? NameEntry.New)?.from, BranchNames.lacksTask(q, style))
    if (t !is NameEntry.Find) return listOfNotNull(make)
    val own = all.filter { it.server.isEmpty() }
    val known = own.mapTo(HashSet()) { it.name }
    val mine = own.filter { it.name.contains(q, true) }.sortedByDescending { it.current }
    // a branch that is here already is shown once, unless the user looks for it
    val theirs =
        all.filter {
            it.server.isNotEmpty() &&
                it.name.contains(q, true) &&
                (q.isNotEmpty() || it.short !in known)
        }
    return buildList {
        addAll(mine.map { Item.Go(it) })
        if (theirs.isNotEmpty())
            add(
                Item.Title(
                    tr("Only on the server", "Только на сервере").takeIf { q.isEmpty() }
                        ?: tr("On the server", "На сервере")
                )
            )
        addAll(theirs.map { Item.Go(it) })
        if (make != null && mine.none { it.name.equals(q, true) }) {
            if (isNotEmpty()) add(Item.Title(tr("There is no such branch", "Такой ветки ещё нет")))
            add(make)
        }
    }
}
