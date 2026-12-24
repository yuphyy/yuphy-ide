// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** The one that answers first: any model or an agent of bb. */
@Composable
internal fun MainModel(app: App, s: Settings, change: (Settings) -> Unit) {
    app.live()
    val now by rememberUpdatedState(s)
    val m = s.main()
    val all =
        allModels(app, s, m.place, m.model) { place, model ->
            change(now.withMain(ModelRef(place, model, "")))
        }
    if (all.count { !it.head } < 2) return
    val far = s.bb.any { it.id == m.place }
    Item(
        tr("Main model", "Основная модель"),
        tr(
            "New chats begin with it, and it writes messages for commits. In any chat another one can be chosen.",
            "С неё начинаются новые чаты, она же пишет сообщения коммитов. В любом чате можно выбрать другую.",
        ) +
            if (far)
                tr(
                    " An agent of bb writes such a message slower than a model, and the changes go to its server; another writer is chosen on the page “Commits”.",
                    " Агент bb пишет такое сообщение дольше, чем модель, и изменения уходят на его сервер. Другого автора можно выбрать на странице «Коммиты».",
                )
            else "",
    ) {
        Dropdown(
            nameOfModel(app, s, m.place, m.model) ?: "",
            { all },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
    ThinkingLevel(app, s, m.place, m.model, m.effort) { change(now.withMain(m.copy(effort = it))) }
    Divider()
}

/** The list of providers and models; the chosen one is edited under it. */
@Composable
internal fun ConnectionList(
    s: Settings,
    shown: String,
    show: (String) -> Unit,
    copyKey: (String, String) -> Unit,
    change: (Settings) -> Unit,
) {
    val all = s.connections()
    val now = s.connection(shown)
    fun add(x: Connection) {
        change(s.withConnections(all + x))
        show(x.id)
    }
    if (all.size > 1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (x in all) Row(
                Modifier.fillMaxWidth()
                    .press(
                        round(8),
                        if (x.id == now.id) c.soft else Color.Transparent,
                        if (x.id == now.id) c.soft else c.raise,
                    ) {
                        show(x.id)
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Label(
                        x.title,
                        color = if (x.id == now.id) c.accent else c.ink,
                        weight = FontWeight.Medium,
                        lines = 1,
                    )
                    Label(
                        listOf(x.model.trim(), x.host)
                            .filter { it.isNotEmpty() }
                            .joinToString(" · ")
                            .ifEmpty { tr("not filled in yet", "ещё не заполнена") },
                        color = c.mute,
                        size = 12.sp,
                        lines = 1,
                    )
                }
                if (x.id == s.main().place)
                    Note(tr("main", "основная"), Modifier.padding(start = 10.dp))
            }
        }
    WrapRow {
        Action(tr("Add a model", "Добавить модель"), Look.SOFT) {
            add(Connection(Connection.newId()))
        }
        if (all.size > 1) {
            if (now.ready && now.id != s.main().place)
                Action(tr("Make it the main one", "Сделать основной")) {
                    change(s.withMain(ModelRef(now.id, "", "")))
                }
            Action(tr("Copy", "Копировать")) {
                val x =
                    now.copy(id = Connection.newId(), name = now.title + tr(" (copy)", " (копия)"))
                copyKey(now.id, x.id)
                add(x)
            }
            Action(tr("Remove", "Удалить")) {
                val left = all.filter { it.id != now.id }
                change(s.withConnections(left))
                show(left[0].id)
            }
        }
    }
    if (all.size == 1)
        Note(
            tr(
                "Several models from different providers may be added. They are chosen under the text of a chat.",
                "Можно добавить несколько моделей от разных провайдеров. Выбираются они в чате под полем ввода.",
            )
        )
    if (all.size > 1) Divider()
}
