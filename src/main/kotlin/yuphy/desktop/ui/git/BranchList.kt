// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.Branches
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.day
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun ServerActions(b: Branches, flow: () -> Unit, make: () -> Unit) =
    Box(Modifier.padding(horizontal = 5.dp, vertical = 9.dp)) {
        val now = b.current
        val free = b.doing == null
        WrapRow {
            Action(tr("New branch", "Новая ветка"), small = true, enabled = free) { make() }
            Action(
                tr("Update", "Обновить") +
                    if (now != null && now.behind > 0) " ↓${now.behind}" else "",
                if (now != null && now.behind > 0) Look.SOFT else Look.OUTLINE,
                small = true,
                enabled = free && now != null,
            ) {
                b.sync.update()
            }
            Action(
                tr("Push", "Отправить") +
                    if (now != null && now.ahead > 0) " ↑${now.ahead}" else "",
                if (now != null && now.ahead > 0) Look.SOFT else Look.OUTLINE,
                small = true,
                enabled = free && now != null,
            ) {
                b.sync.push()
            }
            Action(tr("Check the server", "Проверить сервер"), small = true, enabled = free) {
                b.sync.fetch()
            }
            Action("Git Flow", small = true) { flow() }
        }
    }

@Composable
internal fun BranchList(
    app: App,
    b: Branches,
    items: List<Item>,
    chosen: Item?,
    pick: (Item) -> Unit,
    go: (Branch) -> Unit,
    make: (Branch) -> Unit,
    rename: (Branch) -> Unit,
) {
    val list = rememberLazyListState()
    if (b.list == null)
        return Label(
            b.trouble ?: tr("Looking…", "Смотрю…"),
            Modifier.padding(10.dp),
            color = if (b.trouble == null) c.mute else c.bad,
            size = 12.5.sp,
        )
    if (b.list!!.isEmpty())
        Note(
            tr(
                "There are no commits yet, so there are no branches.",
                "Коммитов ещё нет, поэтому нет и веток.",
            ),
            Modifier.padding(10.dp),
        )
    val at =
        items.indexOfFirst {
            it === chosen || it is Item.Go && chosen is Item.Go && it.branch == chosen.branch
        }
    LaunchedEffect(at) {
        val seen = list.layoutInfo.visibleItemsInfo
        if (at >= 0 && seen.isNotEmpty() && (at <= seen.first().index || at >= seen.last().index))
            list.scrollToItem(maxOf(0, at - 4))
    }
    Box(Modifier.fillMaxWidth().heightIn(max = 430.dp)) {
        LazyColumn(Modifier.fillMaxWidth(), list, PaddingValues(end = 8.dp, bottom = 3.dp)) {
            items(items.size) { n ->
                when (val i = items.getOrNull(n)) {
                    is Item.Title ->
                        Note(i.text, Modifier.padding(start = 10.dp, top = 9.dp, bottom = 3.dp))
                    is Item.Go ->
                        BranchRow(app, b, i.branch, n == at, { pick(i) }, go, make, rename)
                    is Item.Make ->
                        Column(
                            Modifier.fillMaxWidth()
                                .press(
                                    round(7),
                                    if (n == at) c.soft else Color.Transparent,
                                    c.raise,
                                ) {
                                    pick(i)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Label(tr("Create ", "Создать ") + i.name, color = c.accent)
                            if (i.lacks)
                                Note(
                                    tr(
                                        "The template of your team has a number of the task, and you have not typed it.",
                                        "В шаблоне команды есть номер задачи, а вы его не указали.",
                                    ),
                                    color = c.warn,
                                )
                        }
                    null -> {}
                }
            }
        }
        Scroller(list)
    }
}

@Composable
private fun BranchRow(
    app: App,
    b: Branches,
    x: Branch,
    chosen: Boolean,
    pick: () -> Unit,
    go: (Branch) -> Unit,
    make: (Branch) -> Unit,
    rename: (Branch) -> Unit,
) {
    app.live()
    val p = c
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    var menu by remember { mutableStateOf(false) }
    val now = b.current
    Row(
        Modifier.fillMaxWidth()
            .height(34.dp)
            .hoverable(source)
            .press(
                round(7),
                if (chosen) p.soft else Color.Transparent,
                if (chosen) p.soft else p.raise,
            ) {
                pick()
            }
            .padding(start = 9.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(19.dp)) { if (x.current) Icons.check.Draw(p.accent, 12.dp) }
        Label(
            x.name,
            Modifier.widthIn(max = 330.dp),
            weight = if (x.current) FontWeight.SemiBold else FontWeight.Normal,
            lines = 1,
        )
        Spacer(Modifier.width(12.dp))
        Label(x.subject, Modifier.weight(1f), color = p.mute, size = 12.sp, lines = 1)
        val sides = arrows(x.ahead, x.behind)
        if (sides.isNotEmpty())
            Label(sides, Modifier.padding(start = 10.dp), color = p.accent, size = 12.sp, lines = 1)
        val state =
            if (x.elsewhere) tr("open in another folder", "открыта в другой папке")
            else if (x.gone) tr("gone from the server", "на сервере удалена")
            else day(x.time * 1000)
        Label(state, Modifier.padding(start = 10.dp), color = p.mute, size = 12.sp, lines = 1)
        Box(Modifier.padding(start = 4.dp).size(26.dp)) {
            if (over || menu || chosen)
                IconButton(Icons.more, tr("More", "Ещё"), size = 26) { menu = true }
            Menu(
                menu,
                { menu = false },
                if (!menu) emptyList()
                else
                    listOfNotNull(
                        if (x.current) null
                        else
                            Choice(
                                tr("Go to it", "Перейти"),
                                if (x.server.isEmpty()) ""
                                else tr("a local branch will be made", "появится локальная ветка"),
                            ) {
                                go(x)
                            },
                        Choice(tr("New branch from here", "Новая ветка отсюда")) { make(x) },
                        if (x.current || now == null) null
                        else
                            Choice(tr("Merge into ${now.name}", "Влить в ${now.name}")) {
                                b.merge(x)
                            },
                        if (!x.current) null
                        else Choice(tr("Update", "Обновить")) { b.sync.update() },
                        if (!x.current) null else Choice(tr("Push", "Отправить")) { b.sync.push() },
                        if (x.server.isNotEmpty()) null
                        else Choice(tr("Rename", "Переименовать")) { rename(x) },
                        Choice(tr("Copy the name", "Скопировать название")) {
                            SystemClipboard.copy(x.name)
                        },
                        if (x.current || x.server.isNotEmpty()) null
                        else Choice(tr("Delete", "Удалить"), danger = true) { b.delete(x) },
                    ),
                toRight = true,
            )
        }
    }
}
