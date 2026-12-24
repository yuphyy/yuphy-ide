// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.runtime.Composable
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Access

@Composable
internal fun AccessMenu(app: App, w: Workspace) {
    // ModelSelection changes in place, so this menu must observe the window's redraw counter.
    app.live()
    val menu = accessOptions(w, app.settings.config().access())
    Dropdown(
        if (menu.full) menu.label else tr("Access · ", "Доступ · ") + menu.label,
        menu.choices,
        above = true,
        header =
            if (w.answers.busy) tr("For the next message", "Для следующего сообщения")
            else tr("Access in this chat", "Доступ в этом чате"),
        color = if (menu.full) c.warn else c.ink,
    )
}

internal class AccessOptions(val label: String, val full: Boolean, val choices: () -> List<Choice>)

internal fun accessOptions(w: Workspace, default: Access): AccessOptions {
    val server = w.selection.bb
    if (server != null && (w.talk || !server.mirror))
        return bbAccessMenu(w, server.permissionMode(default.id(), withProject = false))
    val selection = w.selection
    val chosen = Access.of(selection.access)
    val levels = if (w.talk) listOf(Access.READ, Access.EDIT) else Access.entries
    fun label(level: Access) =
        if (w.talk && level != Access.READ) tr("Chat files", "Файлы чата") else accessShort(level)
    val now = (chosen ?: default).takeIf { it in levels } ?: Access.EDIT
    val once = selection.fullOnce
    return AccessOptions(if (once) onceLabel() else label(now), once || now == Access.FULL) {
        buildList {
            for (level in levels) {
                if (level == Access.FULL && (once || now != Access.FULL) && selection.configured)
                    add(onceChoice(w, label(now)))
                val files = w.talk && level == Access.EDIT
                add(
                    Choice(
                        if (files) label(level) else accessName(level),
                        if (files)
                            tr(
                                "Creates and edits files in this chat only",
                                "Создаёт и меняет файлы только в этом чате",
                            )
                        else accessHint(level),
                        !once && level == now,
                    ) {
                        selection.choose(access = level.id())
                    }
                )
            }
            if (chosen != null) add(resetAccess(label(default)) { selection.choose(access = "") })
        }
    }
}

private fun bbAccessMenu(w: Workspace, default: String): AccessOptions {
    val selection = w.selection
    val chosen = selection.bbMode
    val now = chosen.ifEmpty { default }
    fun label(mode: String) =
        when (mode) {
            "accept-edits" -> accessShort(Access.ASK)
            "auto" -> tr("Auto", "Авто")
            "full" -> accessShort(Access.FULL)
            else -> tr("From bb", "Как в bb")
        }
    val once = selection.fullOnce
    return AccessOptions(if (once) onceLabel() else label(now), once || now == "full") {
        buildList {
            for (mode in BbServer.MODES) {
                if (mode.isEmpty()) continue
                if (mode == "full" && (once || now != "full")) add(onceChoice(w, label(now)))
                add(
                    Choice(label(mode), modeName(mode), !once && mode == now) {
                        selection.chooseBbMode(mode)
                    }
                )
            }
            if (chosen.isNotEmpty() || default.isEmpty())
                add(
                    resetAccess(label(default), !once && now.isEmpty()) {
                        selection.chooseBbMode("")
                    }
                )
        }
    }
}

internal fun onceLabel() = tr("Full access · once", "Полный доступ · 1 раз")

private fun onceChoice(w: Workspace, previous: String): Choice {
    val once = w.selection.fullOnce
    return Choice(
        if (once) tr("Cancel one-time access", "Отменить разовый доступ")
        else tr("Full access for one message", "Полный доступ на одно сообщение"),
        tr("Then return to “$previous”", "Затем вернётся режим «$previous»"),
        chosen = once,
    ) {
        w.selection.allowOnce(!once)
    }
}

private fun resetAccess(label: String, chosen: Boolean = false, reset: () -> Unit) =
    Choice(tr("Use settings", "Как в настройках"), label, chosen, pick = reset)
