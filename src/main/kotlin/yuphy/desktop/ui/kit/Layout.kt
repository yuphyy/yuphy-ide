// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.ui.theme.c

@Composable
fun Divider(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(1.dp).background(c.line))

@Composable
fun Card(edge: Color, content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, edge, round(10))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrapRow(content: @Composable () -> Unit) =
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }

/**
 * Covers the window with a shade, so that only the content can be used; a press beside it calls
 * [close].
 */
@Composable
fun Overlay(close: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).silentClick(close),
        contentAlignment = Alignment.TopCenter,
        content = content,
    )

/**
 * A press that leaves no trace on the screen; with an empty action it keeps presses from what lies
 * below.
 */
@Composable
fun Modifier.silentClick(action: () -> Unit = {}): Modifier =
    clickable(remember { MutableInteractionSource() }, null, onClick = action)

/** The title of a side panel with its buttons. */
@Composable
fun PanelHead(text: String, buttons: @Composable RowScope.() -> Unit = {}) =
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = 14.dp, end = 9.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(text, Modifier.weight(1f), weight = FontWeight.SemiBold)
        buttons()
    }
