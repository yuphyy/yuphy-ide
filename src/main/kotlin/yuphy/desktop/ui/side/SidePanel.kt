// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.ui.git.CommitPanelView
import yuphy.desktop.ui.kit.enterPanel
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.c

@Composable
fun SidePanel(app: App, w: Workspace, side: Side, modifier: Modifier) =
    Column(
        modifier.enterPanel(side, horizontal = true).background(c.panel, round(11)).clip(round(11))
    ) {
        when (side) {
            Side.CHATS -> ChatList(app, w)
            Side.FILES -> FilesTree(app, w)
            Side.COMMIT -> CommitPanelView(app, w)
        }
    }
