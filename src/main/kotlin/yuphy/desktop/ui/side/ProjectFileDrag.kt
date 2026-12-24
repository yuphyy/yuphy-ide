// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitDragOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import kotlin.math.roundToInt
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.ProjectFileDrag
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun Modifier.projectFileSource(app: App, w: Workspace, path: Path): Modifier {
    val drag = app.fileDrag
    var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { row = it }
        .pointerInput(path, w) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed)
                    return@awaitEachGesture
                val chat = w.chat
                val first =
                    awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                val origin = row?.takeIf { it.isAttached } ?: return@awaitEachGesture
                drag.start(path, origin.localToRoot(first.position))
                try {
                    while (drag.file != null && origin.isAttached) {
                        val event = awaitDragOrCancellation(first.id) ?: break
                        if (!origin.isAttached) break
                        val point = origin.localToRoot(event.position)
                        event.consume()
                        if (!event.pressed) {
                            val file = drag.release(point) ?: break
                            if (w.chat === chat && app.canAttach(w)) {
                                w.draft.attach(listOf(file))
                                app.focusComposer()
                            }
                            break
                        }
                        drag.move(point)
                    }
                } finally {
                    drag.cancel()
                }
            }
        }
}

private fun App.canAttach(w: Workspace) =
    workspace === w &&
        side == Side.FILES &&
        !feedbackShown &&
        settingsPage == null &&
        !searchShown &&
        !branchesShown &&
        usageShown == null &&
        closing.pending == null

@Composable
internal fun ProjectFileHint(drag: ProjectFileDrag) {
    val path = drag.file ?: return
    val text =
        if (drag.overChat) tr("Release to attach", "Отпустите, чтобы прикрепить")
        else tr("Drag into the chat", "Перетащите в чат")
    val edge = if (drag.overChat) c.accent else c.line
    Row(
        Modifier.layout { child, constraints ->
                val hint = child.measure(constraints)
                val gap = 12.dp.roundToPx()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val point = drag.position
                    hint.place(
                        (point.x.roundToInt() + gap).coerceIn(0, constraints.maxWidth - hint.width),
                        (point.y.roundToInt() + gap).coerceIn(
                            0,
                            constraints.maxHeight - hint.height,
                        ),
                    )
                }
            }
            .widthIn(max = 270.dp)
            .background(c.panel, round(9))
            .border(1.dp, edge, round(9))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icons.attach.Draw(c.accent, 16.dp)
        Column {
            Label(path.fileName.toString(), lines = 1)
            Label(text, color = if (drag.overChat) c.accent else c.mute)
        }
    }
}
