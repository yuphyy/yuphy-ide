// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.nio.file.Path
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.ui.state.App

/** Files from outside can be dropped here. [over] is told when they are above the panel. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.takesFiles(app: App, w: Workspace, over: (Boolean) -> Unit): Modifier {
    val drop =
        remember(w) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) = over(true)

                override fun onExited(event: DragAndDropEvent) = over(false)

                override fun onEnded(event: DragAndDropEvent) = over(false)

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    over(false)
                    val files =
                        runCatching {
                                (event.awtTransferable.getTransferData(
                                        DataFlavor.javaFileListFlavor
                                    ) as List<*>)
                                    .filterIsInstance<File>()
                                    .map { it.toPath() }
                            }
                            .getOrDefault(emptyList<Path>())
                    w.draft.attach(files)
                    app.focusComposer()
                    return files.isNotEmpty()
                }
            }
        }
    return dragAndDropTarget(
        {
            runCatching { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }
                .getOrDefault(false)
        },
        drop,
    )
}
