// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.desktop.ui.theme.sans

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = c.ink,
    size: TextUnit = 13.sp,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE,
    style: TextStyle = sans(color, size, weight),
) =
    BasicText(
        text,
        modifier,
        style,
        overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        maxLines = lines,
    )

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = c.mute) =
    Label(text, modifier, color, 12.sp)

/** A path with the name first: it stays visible when there is little room. */
@Composable
fun PathLabel(path: String, modifier: Modifier = Modifier, color: Color = c.ink) {
    val p = c
    val shown =
        remember(path, color, p) {
            val name = path.trimEnd('/').substringAfterLast('/')
            val folder = path.trimEnd('/').substringBeforeLast('/', "")
            buildAnnotatedString {
                withStyle(SpanStyle(color = color)) { append(name) }
                if (folder.isNotEmpty())
                    withStyle(SpanStyle(color = p.mute)) { append("  $folder") }
            }
        }
    BasicText(
        shown,
        modifier,
        mono(color, 12.sp),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
    )
}

// ----------------------------------------------------------------- results --

/** "+12 −3" */
@Composable
fun Sizes(added: Int, removed: Int) {
    if (added > 0) Label("+$added", color = c.ok, size = 12.sp)
    if (removed > 0) Label((if (added > 0) " " else "") + "−$removed", color = c.bad, size = 12.sp)
}
