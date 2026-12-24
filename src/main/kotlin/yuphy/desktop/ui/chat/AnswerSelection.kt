// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Beside
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.round

private data class Anchor(val start: IntOffset, val end: IntOffset)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AnswerSelection(quote: (String) -> Unit, content: @Composable () -> Unit) {
    val selection = rememberSelectionState()
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    Box {
        SelectionContainer(
            selection,
            Modifier.onPreviewKeyEvent {
                    if (
                        it.type == KeyEventType.KeyDown &&
                            it.key == Key.Escape &&
                            selection.selectedTexts.isNotEmpty()
                    ) {
                        anchor = null
                        selection.clear()
                        true
                    } else false
                }
                .pointerInput(Unit) {
                    // Observe the completed selection without taking events from links or copy.
                    awaitPointerEventScope {
                        var start = IntOffset.Zero
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            if (event.type == PointerEventType.Press) {
                                anchor = null
                                start = event.changes.first().position.round()
                            } else if (
                                event.type == PointerEventType.Release &&
                                    event.button == PointerButton.Primary
                            ) {
                                anchor = Anchor(start, event.changes.first().position.round())
                            }
                        }
                    }
                },
            content,
        )
        val at = anchor ?: return@Box
        val texts = selection.selectedTexts
        if (texts.none { it.isNotBlank() }) return@Box
        AskButton(at, { anchor = null }) {
            quote(texts.joinToString("\n") { it.text })
            anchor = null
            selection.clear()
        }
    }
}

@Composable
private fun AskButton(at: Anchor, dismiss: () -> Unit, ask: () -> Unit) {
    val gap = with(LocalDensity.current) { 15.dp.roundToPx() }
    val position =
        remember(at, gap) {
            Beside(gap, above = at.end.y < at.start.y + gap, toRight = at.end.x > at.start.x)
        }
    Box(
        Modifier.offset { at.end }
            .size(1.dp)
            .onGloballyPositioned { if (it.boundsInWindow().isEmpty) dismiss() }
    ) {
        Popup(position, dismiss, PopupProperties(focusable = false)) {
            Action(
                tr("Ask about this", "Спросить об этом"),
                Look.MAIN,
                Modifier.shadow(6.dp, round(7)),
                small = true,
                onClick = ask,
            )
        }
    }
}
