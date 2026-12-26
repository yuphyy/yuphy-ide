// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.chat.WorkPlace
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icon
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun rememberWorkPlace(app: App, w: Workspace): WorkPlace? {
    app.live()
    val active = w.answers.activePlace
    if (active == null && !w.selection.configured) return null
    val server = w.selection.bb
    var preview by remember(w, server) { mutableStateOf<WorkPlace?>(null) }
    LaunchedEffect(w, server, active) {
        if (active == null) w.selection.workPlace(server) { preview = it }
    }
    return active ?: preview
}

@Composable
internal fun WorkPlaceIndicator(place: WorkPlace, w: Workspace) {
    val busy = w.answers.busy
    val once = w.answers.activeFullOnce
    val info = description(place)
    val color = if (once) c.warn else if (busy) c.accent else c.mute
    val whenUsed =
        if (once) onceLabel()
        else if (busy) tr("Current task", "Текущая задача")
        else tr("Next message", "Следующее сообщение")
    val task = if (busy) w.chat?.messages?.lastOrNull()?.bbTask else null
    val local = place == WorkPlace.COMPUTER || place == WorkPlace.BB_COMPUTER
    val folder = task?.path?.ifBlank { null } ?: if (local) w.base.toString() else ""
    val branch =
        if (task != null) task.branch else if (local) w.commits.tree?.branch.orEmpty() else ""
    val hint = buildString {
        append("$whenUsed · ${info.hint}")
        if (folder.isNotEmpty())
            append("\n").append(tr("Folder", "Папка")).append(" · ").append(folder)
        if (branch.isNotEmpty())
            append("\n").append(tr("Branch", "Ветка")).append(" · ").append(branch)
    }
    Tip(hint) {
        Row(
            Modifier.background(
                    if (once) c.warn.copy(alpha = 0.12f) else if (busy) c.soft else c.raise,
                    round(7),
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) Dot(if (once) c.warn else c.ok, 6)
            info.icon.Draw(color, 14.dp)
            Label(info.label, size = 12.sp, color = color, lines = 1)
            if (once) Label(tr("· Full ×1", "· Полный ×1"), size = 12.sp, color = c.warn, lines = 1)
        }
    }
}

private class PlaceInfo(val icon: Icon, val label: String, val hint: String)

private fun description(place: WorkPlace) =
    when (place) {
        WorkPlace.COMPUTER ->
            PlaceInfo(
                Icons.computer,
                tr("This PC", "Этот ПК"),
                tr(
                    "Tools work in the open folder on this computer.",
                    "Инструменты работают в открытой папке на этом компьютере.",
                ),
            )
        WorkPlace.CHAT_FILES ->
            PlaceInfo(
                Icons.chats,
                tr("Chat files", "Файлы чата"),
                tr(
                    "Only the files of this chat are available locally.",
                    "На компьютере доступны только файлы этого чата.",
                ),
            )
        WorkPlace.BB_COMPUTER ->
            PlaceInfo(
                Icons.computer,
                tr("bb · This PC", "bb · Этот ПК"),
                tr(
                    "The bb agent works directly in the open folder.",
                    "Агент bb работает прямо в открытой папке.",
                ),
            )
        WorkPlace.BB_COPY ->
            PlaceInfo(
                Icons.copy,
                tr("bb · Project copy", "bb · Копия проекта"),
                tr(
                    "The bb agent works on a separate copy of the open project.",
                    "Агент bb работает с отдельной копией открытого проекта.",
                ),
            )
        WorkPlace.BB_PROJECT ->
            PlaceInfo(
                Icons.server,
                tr("bb · Project", "bb · Свой проект"),
                tr(
                    "The bb agent works in a project managed by bb.",
                    "Агент работает в собственном проекте bb.",
                ),
            )
        WorkPlace.BB_CHAT ->
            PlaceInfo(
                Icons.chats,
                tr("bb · Chat", "bb · Чат"),
                tr(
                    "The bb agent works in its personal workspace.",
                    "Агент работает в личном пространстве bb.",
                ),
            )
    }
