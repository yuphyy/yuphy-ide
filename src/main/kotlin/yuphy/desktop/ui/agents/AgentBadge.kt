// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import yuphy.desktop.domain.settings.AgentAvatar
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.*

/** A still from Studio, with the same palette, identity and pose as the full scene. */
@Composable
internal fun AgentBadge(
    title: String,
    avatar: AgentAvatar,
    pose: Pose = Pose.REST,
    compact: Boolean = false,
) {
    val palette = c
    val colors = remember(palette) { StudioColors(palette) }
    Canvas(
        Modifier.size(if (compact) 40.dp else 72.dp)
            .background(if (pose == Pose.WORK || pose == Pose.WATCH) c.soft else c.raise, round(10))
            .padding(4.dp)
            .semantics { contentDescription = title }
    ) {
        PixelAgent(this, colors, avatar, pose, 0).draw()
    }
}
