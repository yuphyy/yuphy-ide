// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import yuphy.desktop.common.tr
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/** A list longer than this gets a field to search in it. */
private const val LONG = 16

/** Under or over the thing that was pressed, wherever there is room. */
class Beside(private val gap: Int, private val above: Boolean, private val toRight: Boolean) :
    PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (toRight) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val up = anchorBounds.top - gap - popupContentSize.height
        val down = anchorBounds.bottom + gap
        val y =
            if (above) (if (up >= 0) up else down)
            else if (down + popupContentSize.height <= windowSize.height) down else up
        return IntOffset(
            x.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)),
            y.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height)),
        )
    }
}

@Composable
fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier
            .shadow(14.dp, round(10))
            .background(c.panel, round(10))
            .border(1.dp, c.line, round(10))
            .padding(5.dp),
        content = content,
    )

/** @param head only a title over the ones below */
class Choice(
    val title: String,
    val hint: String = "",
    val chosen: Boolean = false,
    val danger: Boolean = false,
    val head: Boolean = false,
    val pick: () -> Unit,
)

/** A list that opens over its button. */
@Composable
fun Menu(
    open: Boolean,
    close: () -> Unit,
    items: List<Choice>,
    above: Boolean = false,
    toRight: Boolean = false,
    header: String? = null,
    modifier: Modifier = Modifier,
) {
    if (!open) return
    val menus = yuphy.desktop.ui.state.LocalMenus.current
    val latest by rememberUpdatedState(close)
    DisposableEffect(menus) {
        val dismiss = { latest() }
        menus?.register(dismiss)
        onDispose { menus?.unregister(dismiss) }
    }
    val gap = with(LocalDensity.current) { 5.dp.roundToPx() }
    Popup(
        remember(above, toRight, gap) { Beside(gap, above, toRight) },
        close,
        PopupProperties(focusable = true),
    ) {
        Sheet(
            modifier.widthIn(min = 180.dp, max = 420.dp).width(IntrinsicSize.Max).enterPanel(Unit)
        ) {
            if (header != null) Note(header, Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
            val scroll = rememberScrollState()
            val long = items.size > LONG
            var find by remember(long) { mutableStateOf("") }
            if (long) {
                val keyboard = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { keyboard.requestFocus() } }
                Field(
                    find,
                    { find = it },
                    Modifier.width(320.dp).padding(bottom = 4.dp).focusRequester(keyboard),
                    tr("Find", "Найти"),
                )
            }
            val words = find.trim()
            val shown =
                if (words.isEmpty()) items
                else
                    buildList {
                        var group: Choice? = null
                        var matched = false
                        for (item in items) {
                            if (item.head) {
                                group = item
                                matched = item.title.contains(words, true)
                            } else if (
                                matched ||
                                    item.title.contains(words, true) ||
                                    item.hint.contains(words, true)
                            ) {
                                group?.let { add(it) }
                                group = null
                                add(item)
                            }
                        }
                    }
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(scroll)) {
                for (i in shown) if (i.head)
                    Note(i.title, Modifier.padding(start = 9.dp, top = 9.dp, bottom = 3.dp))
                else
                    MenuItem(i) {
                        close()
                        i.pick()
                    }
                if (shown.isEmpty())
                    Note(tr("Nothing found.", "Ничего не нашлось."), Modifier.padding(9.dp))
            }
        }
    }
}

@Composable
private fun MenuItem(i: Choice, onClick: () -> Unit) {
    val p = c
    Row(
        Modifier.fillMaxWidth()
            .press(
                round(7),
                if (i.chosen) p.soft else Color.Transparent,
                if (i.chosen) p.soft else p.raise,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Column {
            Label(i.title, color = if (i.danger) p.bad else if (i.chosen) p.accent else p.ink)
            if (i.hint.isNotEmpty()) Note(i.hint)
        }
    }
}

/** A quiet button that opens a list. */
@Composable
fun Dropdown(
    text: String,
    items: () -> List<Choice>,
    modifier: Modifier = Modifier,
    above: Boolean = false,
    framed: Boolean = false,
    header: String? = null,
    color: Color? = null,
) {
    val trigger = remember { FocusRequester() }
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(restore) {
        if (restore) {
            trigger.requestFocus()
            restore = false
        }
    }
    var open by remember { mutableStateOf(false) }
    val p = c
    Box(modifier) {
        Row(
            Modifier.focusRequester(trigger)
                .then(
                    if (framed) Modifier.fillMaxWidth().border(1.dp, p.line, round(8)) else Modifier
                )
                .press(
                    round(if (framed) 8 else 7),
                    if (framed || open) p.raise else Color.Transparent,
                    if (framed) p.line else p.raise,
                ) {
                    open = true
                }
                .padding(
                    horizontal = if (framed) 10.dp else 8.dp,
                    vertical = if (framed) 7.dp else 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                text,
                if (framed) Modifier.weight(1f) else Modifier.widthIn(max = 260.dp),
                color = color ?: if (framed) p.ink else p.mute,
                lines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Icons.down.Draw(p.mute, 10.dp)
        }
        Menu(
            open,
            {
                open = false
                restore = true
            },
            if (open) items() else emptyList(),
            above,
            header = header,
        )
    }
}
