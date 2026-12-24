// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.text

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import yuphy.desktop.domain.text.Block
import yuphy.desktop.domain.text.Highlight
import yuphy.desktop.domain.text.Piece
import yuphy.desktop.ui.kit.CopyButton
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

fun colored(line: String, pieces: List<Piece>, p: Palette): AnnotatedString = buildAnnotatedString {
    append(line)
    for (x in pieces) addStyle(
        SpanStyle(color = p.of(x.token)),
        x.start.coerceAtMost(line.length),
        x.end.coerceAtMost(line.length),
    )
}

@Composable
internal fun CodeBlock(b: Block.Code, copy: (String) -> Unit) {
    val p = c
    val text =
        remember(b, p) {
            val lines = b.text.split('\n')
            val pieces = Highlight.lines(lines, b.language)
            buildAnnotatedString {
                lines.forEachIndexed { i, l ->
                    if (i > 0) append('\n')
                    append(colored(l, pieces[i], p))
                }
            }
        }
    Column(Modifier.fillMaxWidth().background(p.bg, round(9))) {
        DisableSelection {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 5.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Note(b.language, Modifier.weight(1f))
                CopyButton { copy(b.text) }
            }
        }
        BasicText(
            text,
            Modifier.horizontalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp, top = 2.dp),
            mono(p.ink),
            softWrap = false,
        )
    }
}
