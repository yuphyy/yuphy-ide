// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.DiffBlock
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.LocalAnimations
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

private fun IntRange.lines(): String =
    when {
        isEmpty() -> "—"
        first == last -> first.toString()
        else -> "$first–$last"
    }

private const val CONTEXT_LINES = 4

internal class DiffCursor(val blocks: List<DiffBlock>, selected: Int = 0) {
    var active by mutableIntStateOf(selected.coerceIn(blocks.indices))
        private set

    val start = maxOf(0, blocks[active].rows.first - CONTEXT_LINES)

    private var gap by mutableIntStateOf(-1)

    val previous
        get() = if (gap >= 0) gap - 1 else active - 1

    val next
        get() = if (gap >= 0) gap else active + 1

    fun select(index: Int) {
        if (index !in blocks.indices) return
        gap = -1
        active = index
    }

    /** Between blocks each arrow should lead to the nearest change in its direction. */
    fun follow(visible: IntRange) {
        val rows = blocks[active].rows
        if (rows.first <= visible.last && rows.last >= visible.first) {
            gap = -1
            return
        }
        val found = blocks.binarySearch { it.rows.last.compareTo(visible.first) }
        val below = if (found < 0) -found - 1 else found
        if (below in blocks.indices && blocks[below].rows.first <= visible.last) select(below)
        else {
            gap = below
            active = maxOf(0, below - 1)
        }
    }
}

private suspend fun LazyListState.showBlock(block: DiffBlock, animate: Boolean) {
    val context = minOf(CONTEXT_LINES, layoutInfo.visibleItemsInfo.size / 4)
    val target = maxOf(0, block.rows.first - context)
    if (animate) animateScrollToItem(target) else scrollToItem(target)
}

@Composable
private fun FollowScroll(list: LazyListState, cursor: DiffCursor) {
    LaunchedEffect(list, cursor) {
        snapshotFlow {
                val visible = list.layoutInfo.visibleItemsInfo
                if (list.isScrollInProgress || visible.isEmpty()) null
                else visible.first().index..visible.last().index
            }
            .collect { visible -> if (visible != null) cursor.follow(visible) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiffNavigation(
    cursor: DiffCursor,
    list: LazyListState,
    enabled: Boolean = false,
    decide: ((Int, Boolean) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val animate = LocalAnimations.current
    val blocks = cursor.blocks
    val block = blocks[cursor.active]
    FollowScroll(list, cursor)
    fun go(index: Int) {
        if (index !in blocks.indices) return
        cursor.select(index)
        scope.launch { list.showBlock(blocks[index], animate) }
    }
    val position = cursor.active + 1
    val total = blocks.size
    val canGoUp = cursor.previous in blocks.indices
    val canGoDown = cursor.next in blocks.indices
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            Modifier.align(Alignment.CenterVertically),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                Icons.up,
                tr("Previous change", "Предыдущий блок"),
                Modifier.alpha(if (canGoUp) 1f else 0.38f),
                size = 26,
                enabled = canGoUp,
            ) {
                go(cursor.previous)
            }
            IconButton(
                Icons.down,
                tr("Next change", "Следующий блок"),
                Modifier.alpha(if (canGoDown) 1f else 0.38f),
                size = 26,
                enabled = canGoDown,
            ) {
                go(cursor.next)
            }
            Label(
                tr("Change $position of $total", "Блок $position из $total"),
                Modifier.padding(start = 6.dp),
                c.accent,
                12.sp,
                FontWeight.SemiBold,
            )
        }
        Row(Modifier.align(Alignment.CenterVertically).padding(start = 6.dp)) {
            val before = block.before.lines()
            val after = block.after.lines()
            Note(tr("Before $before", "До $before"), color = c.bad)
            Note("  →  ")
            Note(tr("After $after", "После $after"), color = c.ok)
        }
        if (decide != null) {
            val visible by
                remember(list, block) {
                    derivedStateOf {
                        !list.isScrollInProgress &&
                            list.layoutInfo.visibleItemsInfo.any { it.index in block.rows }
                    }
                }
            Row(
                Modifier.align(Alignment.CenterVertically),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Action(
                    tr("Revert block", "Откатить блок"),
                    Look.OUTLINE,
                    small = true,
                    enabled = enabled && visible,
                ) {
                    decide(position - 1, false)
                }
                Action(
                    tr("Accept block", "Принять блок"),
                    Look.SOFT,
                    small = true,
                    enabled = enabled && visible,
                ) {
                    decide(position - 1, true)
                }
            }
        }
    }
    Divider()
}
