// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.HistoryPage

/** Back and forward remember revisions, never the working tree or a copy of the graph. */
internal class HistoryTrail {
    private val hashes = mutableStateListOf<String>()
    private var at by mutableIntStateOf(-1)

    fun visit(hash: String) {
        if (hashes.getOrNull(at) == hash) return
        while (hashes.lastIndex > at) hashes.removeAt(hashes.lastIndex)
        hashes.add(hash)
        at = hashes.lastIndex
    }

    fun target(offset: Int) = hashes.getOrNull(at + offset)

    fun move(offset: Int) {
        if (target(offset) != null) at += offset
    }
}

/** Stays with the Git Flow tab while a file comparison is in front of it. */
internal class HistoryState {
    var expanded by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var jumping by mutableStateOf(false)
    var query by mutableStateOf("")
    var overlaps by mutableStateOf(false)
        private set

    var anchor by mutableStateOf<GitFlow.CommitDetails?>(null)
        private set

    var open by mutableStateOf("")
        private set

    var details by mutableStateOf<GitFlow.CommitDetails?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var page by mutableStateOf<HistoryPage?>(null)
        private set

    var source by mutableStateOf("")
        private set

    var locating by mutableStateOf(false)
        private set

    var problem by mutableStateOf<String?>(null)
    var reveal by mutableIntStateOf(0)
        private set

    val list = LazyListState()
    val trail = HistoryTrail()
    private var request = 0

    private fun resetSelection() {
        request++
        locating = false
        problem = null
        open = ""
        details = null
        error = null
    }

    fun showMatches(on: Boolean, source: GitFlow.CommitDetails? = null) {
        resetSelection()
        anchor = if (on) source else null
        overlaps = on
        searching = false
        query = ""
        list.requestScrollToItem(0)
    }

    fun allBranches() {
        page = null
        source = ""
        showMatches(false)
    }

    fun select(flow: GitFlow, row: GraphRow, toggle: Boolean = true, offset: Int = 0) {
        val hash = row.commit.hash
        val close = toggle && open == hash
        resetSelection()
        if (close) return
        if (offset == 0) trail.visit(hash) else trail.move(offset)
        open = hash
        reveal++
        flow.details(row.commit, { if (open == hash) error = it }) {
            if (open == hash) details = it
        }
    }

    fun travel(flow: GitFlow, offset: Int) {
        val hash = trail.target(offset) ?: return
        jump(flow, hash, hash.take(8), offset = offset)
    }

    fun jump(
        flow: GitFlow,
        target: String,
        label: String,
        ancestry: Boolean = false,
        offset: Int = 0,
    ) {
        jumping = false
        val ticket = ++request
        problem = null
        locating = true
        flow.locate(target, ancestry, 0, { failed(ticket, it) }) { hash, slice ->
            if (request != ticket) return@locate
            val row = (slice ?: flow.state?.history)?.rows?.firstOrNull { it.commit.hash == hash }
            if (row == null) {
                failed(
                    ticket,
                    tr("The history changed. Try again.", "История изменилась. Попробуйте ещё раз."),
                )
                return@locate
            }
            page = slice
            source = if (slice == null) "" else label
            showMatches(false)
            select(flow, row, toggle = false, offset = offset)
        }
    }

    fun more(flow: GitFlow) {
        val rows = page?.rows ?: return flow.more()
        val ticket = ++request
        locating = true
        flow.locate(rows.first().commit.hash, true, rows.size, { failed(ticket, it) }) { _, slice ->
            if (request == ticket) {
                locating = false
                page = slice
            }
        }
    }

    private fun failed(ticket: Int, reason: String) {
        if (ticket != request) return
        locating = false
        problem = reason
    }
}
