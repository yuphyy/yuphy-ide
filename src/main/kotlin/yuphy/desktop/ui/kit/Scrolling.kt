// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import yuphy.desktop.ui.theme.c

/**
 * Keeps the end of a growing list in sight until the user scrolls away from it. [last] is the index
 * of its last item.
 */
@Composable
fun FollowEnd(list: LazyListState, last: Int, tick: Int, again: Any?) {
    var stick by remember(list) { mutableStateOf(true) }
    LaunchedEffect(list) {
        var before = 0L
        snapshotFlow {
                (list.firstVisibleItemIndex.toLong() shl 32) + list.firstVisibleItemScrollOffset to
                    list.canScrollForward
            }
            .collect { (at, more) ->
                if (!more) stick = true else if (at < before) stick = false
                before = at
            }
    }
    LaunchedEffect(again) { stick = true }
    LaunchedEffect(tick, last) { if (stick && last >= 0) list.scrollToItem(last) }
}

@Composable
private fun scrollStyle(): ScrollbarStyle {
    val p = c
    return ScrollbarStyle(
        28.dp,
        8.dp,
        round(4),
        200,
        p.mute.copy(alpha = 0.28f),
        p.mute.copy(alpha = 0.6f),
    )
}

@Composable
fun BoxScope.Scroller(state: LazyListState) =
    VerticalScrollbar(
        rememberScrollbarAdapter(state),
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp),
        style = scrollStyle(),
    )

@Composable
fun BoxScope.Scroller(state: ScrollState) =
    VerticalScrollbar(
        rememberScrollbarAdapter(state),
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp),
        style = scrollStyle(),
    )

@Composable
fun BoxScope.HorizontalScroller(state: ScrollState) =
    HorizontalScrollbar(
        rememberScrollbarAdapter(state),
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(2.dp),
        style = scrollStyle(),
    )

/** The gap between two panels: it can be dragged. */
@Composable
fun Splitter(vertical: Boolean, onDrag: (Dp) -> Unit, onEnd: () -> Unit) {
    val density = LocalDensity.current
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val cursor =
        remember(vertical) {
            PointerIcon(Cursor(if (vertical) Cursor.E_RESIZE_CURSOR else Cursor.N_RESIZE_CURSOR))
        }
    Box(
        (if (vertical) Modifier.width(6.dp).fillMaxHeight()
            else Modifier.height(6.dp).fillMaxWidth())
            .pointerHoverIcon(cursor)
            .pointerInput(vertical, density) {
                detectDragGestures(onDragEnd = { end() }) { change, amount ->
                    change.consume()
                    drag(with(density) { (if (vertical) amount.x else amount.y).toDp() })
                }
            }
    )
}
