// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.HorizontalScroller
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.theme.c
import yuphy.engine.document.preview.PreviewPage

@Composable
internal fun ColumnScope.SheetView(sheet: PreviewPage.Grid, zoom: Int) {
    val horizontal = rememberScrollState()
    val list = rememberLazyListState()
    Label(
        sheet.title(),
        Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        color = c.accent,
        weight = FontWeight.SemiBold,
        lines = 1,
    )
    if (sheet.shortened())
        Note(
            tr(
                "Only part of this sheet fits in the preview.",
                "В предпросмотр поместилась только часть листа.",
            ),
            Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
        )
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (sheet.rows().isEmpty()) {
            Note(tr("Empty sheet", "Пустой лист"), Modifier.align(Alignment.Center))
            return@Box
        }
        val scale = zoom / 100f
        val columns = sheet.columns().size
        val width = (58 + (columns - 1) * 150).dp * scale
        Column(
            Modifier.fillMaxHeight().horizontalScroll(horizontal).width(width).background(c.line)
        ) {
            SheetRow(sheet.columns(), columns, scale, true)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).background(c.panel),
                list,
                contentPadding = PaddingValues(bottom = 14.dp),
            ) {
                items(sheet.rows().size) { index ->
                    SelectionContainer { SheetRow(sheet.rows()[index], columns, scale, false) }
                }
            }
        }
        Scroller(list)
        HorizontalScroller(horizontal)
    }
}

@Composable
private fun SheetRow(cells: List<String>, columns: Int, scale: Float, heading: Boolean) {
    Row(Modifier.height(IntrinsicSize.Min).background(c.line).padding(bottom = 1.dp)) {
        repeat(columns) { index ->
            val key = heading || index == 0
            val cell = cells.getOrNull(index).orEmpty()
            Box(
                Modifier.width((if (index == 0) 58.dp else 150.dp) * scale)
                    .fillMaxHeight()
                    .padding(end = 1.dp)
                    .background(if (key) c.raise else c.panel)
                    .padding(horizontal = 7.dp * scale, vertical = 6.dp * scale),
                contentAlignment = if (key) Alignment.Center else Alignment.CenterStart,
            ) {
                Label(
                    if (cell.length > 500) cell.take(500) + "…" else cell,
                    color = if (key) c.mute else c.ink,
                    size = (13 * scale).sp,
                    weight = if (key) FontWeight.SemiBold else FontWeight.Normal,
                    lines = 6,
                )
            }
        }
    }
}
