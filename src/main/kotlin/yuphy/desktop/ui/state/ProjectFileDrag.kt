// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.nio.file.Path

/** Internal gestures never put project paths on the system clipboard or an OS drag session. */
internal class ProjectFileDrag {
    var chatBounds by mutableStateOf(Rect.Zero)
    var file by mutableStateOf<Path?>(null)
        private set

    var position by mutableStateOf(Offset.Zero)
        private set

    val overChat by derivedStateOf { file != null && position in chatBounds }

    fun start(path: Path, point: Offset) {
        file = path
        position = point
    }

    fun move(point: Offset) {
        if (file != null) position = point
    }

    fun release(point: Offset): Path? {
        val dropped = file?.takeIf { point in chatBounds }
        cancel()
        return dropped
    }

    fun cancel() {
        file = null
    }
}
