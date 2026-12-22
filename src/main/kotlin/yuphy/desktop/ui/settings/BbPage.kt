package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

// --------------------------------------------------------- in the settings --

fun modeName(mode: String): String =
    when (mode) {
        "accept-edits" ->
            tr("Edits files, asks about commands", "Правит файлы, о командах спрашивает")
        "auto" -> tr("Asks only about risky things", "Спрашивает только о рискованном")
        "full" -> tr("Asks nothing", "Ни о чём не спрашивает")
        else -> tr("As set in bb", "Как настроено в bb")
    }

@Composable
fun BbPage(app: App, s: Settings, change: (Settings) -> Unit) {
    var shown by remember { mutableStateOf(s.bb.firstOrNull()?.id ?: "") }
    val one = s.bb.firstOrNull { it.id == shown } ?: s.bb.firstOrNull()
    fun set(x: BbServer) = change(s.copy(bb = s.bb.map { if (it.id == x.id) x else it }))
    fun add() {
        val x = BbServer(id = Connection.newId())
        change(s.copy(bb = s.bb + x))
        shown = x.id
    }
    Label(
        tr(
            "bb is an IDE for agents that stands on a server. Connect it, and its agent will stand among your models: the same project, the same chat. The work goes on there even when this program is closed.",
            "bb – это IDE для агентов, которая стоит на сервере. Подключите её, и её агент встанет в ряд с вашими моделями: тот же проект, тот же чат. Работа идёт там, даже если эта программа закрыта.",
        ),
        color = c.mute,
    )
    if (s.bb.size > 1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (x in s.bb) Box(
                Modifier.fillMaxWidth()
                    .press(
                        round(8),
                        if (x.id == one?.id) c.soft else Color.Transparent,
                        if (x.id == one?.id) c.soft else c.raise,
                    ) {
                        shown = x.id
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Column {
                    Label(
                        x.title,
                        color = if (x.id == one?.id) c.accent else c.ink,
                        weight = FontWeight.Medium,
                        lines = 1,
                    )
                    Label(
                        (if (x.ssh) x.host else x.address).ifBlank {
                            tr("not filled in yet", "ещё не заполнен")
                        },
                        color = c.mute,
                        size = 12.sp,
                        lines = 1,
                    )
                }
            }
        }
    WrapRow {
        Action(
            if (one == null) tr("Connect bb", "Подключить bb")
            else tr("Add another server", "Добавить ещё сервер"),
            if (one == null) Look.MAIN else Look.SOFT,
        ) {
            add()
        }
        if (one != null) {
            Action(tr("Copy", "Копировать")) {
                val x =
                    one.copy(id = Connection.newId(), name = one.title + tr(" (copy)", " (копия)"))
                change(s.copy(bb = s.bb + x))
                shown = x.id
            }
            if (one.ready && s.main().place != one.id)
                Action(tr("Make it the main one", "Сделать основной")) {
                    change(s.withMain(ModelRef(one.id, "", "")))
                }
            Action(tr("Remove", "Удалить")) { change(s.copy(bb = s.bb.filter { it.id != one.id })) }
        }
    }
    if (one != null)
        key(one.id) {
            Divider()
            BbServerForm(app, one, ::set)
        }
}
