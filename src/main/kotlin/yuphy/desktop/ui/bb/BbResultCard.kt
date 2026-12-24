// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.PathLabel
import yuphy.desktop.ui.kit.Sizes
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

private const val SHOWN = 12

// ------------------------------------------------------------- in the chat --

/** What the agent of bb has done on its computer, and the way to take it. */
@Composable
fun BbResultCard(app: App, w: Workspace, m: Message, work: BbTask, last: Boolean) {
    app.live()
    val page = w.bbResults.page(work)
    if (work.mirror) return HeldFiles(app, w, m, work, last, page)
    if (work.files.isEmpty()) {
        if (last && page != null && work.thread.isNotEmpty())
            WrapRow { Action(tr("Open in bb", "Открыть в bb"), small = true) { app.browse(page) } }
        return
    }
    var all by remember(m) { mutableStateOf(false) }
    val sizes = work.commit.isNotEmpty()
    Column(Modifier.fillMaxWidth().background(c.raise, round(10)).padding(6.dp)) {
        Row(
            Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(tr("Changed in bb", "Изменено в bb"), weight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Label(work.branch, Modifier.weight(1f), color = c.mute, size = 12.sp, lines = 1)
        }
        for (f in if (all) work.files.toList() else work.files.take(SHOWN)) {
            val can = sizes && !f.binary
            Row(
                Modifier.fillMaxWidth()
                    .press(
                        round(7),
                        Color.Transparent,
                        if (can) c.line else Color.Transparent,
                        can,
                    ) {
                        w.bbResults.compare(work, f)
                    }
                    .padding(start = 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PathLabel(f.path, Modifier.weight(1f), if (f.deleted) c.mute else c.ink)
                Spacer(Modifier.width(10.dp))
                if (f.deleted) Note(tr("deleted", "удалён"))
                else if (f.created) Note(tr("new", "новый"), Modifier.padding(end = 6.dp))
                Sizes(f.added, if (f.deleted) 0 else f.removed)
            }
        }
        if (!all && work.files.size > SHOWN)
            Action(
                tr(
                    "Show ${work.files.size - SHOWN} more",
                    "Показать ещё ${work.files.size - SHOWN}",
                ),
                Look.QUIET,
                small = true,
            ) {
                all = true
            }
        if (last && m.done && !work.open)
            Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 5.dp)) {
                TakeWork(app, w, work, page)
            }
    }
}

/**
 * The changes are in the project already. Here are only the files the user has changed at the same
 * time.
 */
@Composable
private fun HeldFiles(
    app: App,
    w: Workspace,
    m: Message,
    work: BbTask,
    last: Boolean,
    page: String?,
) {
    app.live()
    val chat = w.chat
    val files = work.files.toList()
    if (files.isNotEmpty() && chat != null)
        Card(c.warn) {
            Label(
                tr("Changed on both sides", "Изменено с двух сторон"),
                weight = FontWeight.SemiBold,
            )
            Note(
                tr(
                    "You and the agent have changed the same lines. Your version stays until you choose.",
                    "Вы и агент поменяли одни и те же строки. Пока вы не выберете, остаётся ваша версия.",
                )
            )
            for (f in files) Row(verticalAlignment = Alignment.CenterVertically) {
                PathLabel(f.path, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Action(tr("Compare", "Сравнить"), Look.QUIET, small = true) {
                    w.bbResults.compareHeld(work, f)
                }
                Action(tr("Keep mine", "Оставить мою"), Look.QUIET, small = true) {
                    w.bbResults.keepOurs(m, f)
                }
                Action(
                    if (f.deleted) tr("Delete, as the agent did", "Удалить, как агент")
                    else tr("Take the agent's", "Взять версию агента"),
                    Look.QUIET,
                    small = true,
                ) {
                    w.bbResults.useTheirs(chat, m, f)
                }
            }
        }
    if (last && page != null && work.thread.isNotEmpty())
        WrapRow {
            Action(tr("Open in bb", "Открыть в bb"), Look.QUIET, small = true) { app.browse(page) }
        }
}

@Composable
private fun TakeWork(app: App, w: Workspace, work: BbTask, page: String?) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        app.live()
        val b = w.branches
        val free = b.doing == null && w.commits.doing == null
        val here = w.commits.tree?.branch ?: ""
        val taken = work.local.isNotEmpty() && work.taken == work.commit
        if (!work.same)
            Note(
                if (w.talk)
                    tr(
                        "Open the project in “Code” to take the work into a branch.",
                        "Чтобы забрать работу в ветку, откройте проект в режиме «Код».",
                    )
                else
                    tr(
                        "In bb this is another repository, so its work cannot be taken into this project.",
                        "В bb это другой репозиторий, поэтому забрать работу в этот проект нельзя.",
                    )
            )
        else if (taken)
            Note(
                if (here == work.local)
                    tr(
                        "The work is here, you are on its branch.",
                        "Работа уже здесь, вы в её ветке.",
                    )
                else
                    tr(
                        "The work is in your branch ${work.local}.",
                        "Работа в вашей ветке ${work.local}.",
                    )
            )
        WrapRow {
            if (work.same && !taken)
                Action(
                    if (b.doing != null && w.bbResults.taken === work) b.doing ?: ""
                    else if (work.local.isEmpty()) tr("Take into a branch", "Забрать в ветку")
                    else tr("Update my branch", "Обновить мою ветку"),
                    Look.MAIN,
                    small = true,
                    enabled = free,
                ) {
                    w.bbResults.take(work)
                }
            val mine = b.list?.firstOrNull { it.name == work.local }
            if (work.same && taken && mine != null && here != work.local) {
                Action(tr("Go to it", "Перейти в неё"), Look.SOFT, small = true, enabled = free) {
                    b.go(mine)
                }
                if (here.isNotEmpty())
                    Action(tr("Merge into $here", "Влить в $here"), small = true, enabled = free) {
                        b.merge(mine)
                    }
            }
            if (page != null)
                Action(tr("Open in bb", "Открыть в bb"), small = true) { app.browse(page) }
        }
    }
