// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** A line at the bottom of the window: what is left for the agent of bb that answers here. */
@Composable
fun UsageNote(app: App, w: Workspace, b: BbServer) {
    app.live()
    val working = w.answers.busy
    // after an answer the numbers are different
    LaunchedEffect(b.id, working) { if (!working) app.usage.refresh(b) }
    val limits = app.usage.of(b)?.of(w.selection.bbAgent)?.limits ?: emptyList()
    val high = limits.maxOfOrNull { it.used } ?: 0.0
    Note(
        if (limits.isEmpty()) tr("Limits of bb", "Лимиты bb")
        else limits.take(3).joinToString(" · ") { it.label + " " + percent(it.used) },
        Modifier.clickable(remember { MutableInteractionSource() }, null) { app.showUsage(b) },
        if (high >= 90) c.bad else if (high >= 75) c.warn else c.mute,
    )
}

internal fun percent(x: Double) = "${Math.round(x)}%"

/** "in 2 h 13 min". */
internal fun timeLeft(to: Long, now: Long): String {
    val m = (to - now) / 60_000
    if (m < 1) return tr("now", "сейчас")
    val d = m / 1440
    val h = m / 60 % 24
    return tr("in ", "через ") +
        when {
            d > 0 -> tr("$d d $h h", "$d дн. $h ч")
            h > 0 -> tr("$h h ${m % 60} min", "$h ч ${m % 60} мин")
            else -> tr("$m min", "$m мин")
        }
}
