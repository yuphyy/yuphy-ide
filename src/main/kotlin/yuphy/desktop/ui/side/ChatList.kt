// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.PanelHead
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.day
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

// ------------------------------------------------------------------- chats --

@Composable
internal fun ColumnScope.ChatList(app: App, w: Workspace) {
    app.live()
    PanelHead(tr("Chats", "Чаты")) {
        Action(tr("New", "Новый"), Look.RAISED, small = true) {
            w.openChat(null)
            app.focusComposer()
        }
    }
    val chats = w.conversations.all.toList()
    if (chats.isEmpty())
        Note(
            tr("Your conversations will be here.", "Здесь будут ваши разговоры."),
            Modifier.padding(horizontal = 14.dp),
        )
    val list = rememberLazyListState()
    Box(Modifier.weight(1f)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(start = 6.dp, end = 6.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(chats.size, { chats[it].id }) { ChatRow(app, w, chats[it]) }
        }
        Scroller(list)
    }
}

@Composable
private fun ChatRow(app: App, w: Workspace, chat: Chat) {
    app.live()
    val p = c
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    var menu by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf<String?>(null) }
    val waits = w.answers.needsUser(chat)
    val busy = w.answers.busy(chat)
    val last = chat.messages.lastOrNull()
    val note =
        when {
            waits && last?.parts?.any { it.state == "wait" && it.asksForAnswer } == true ->
                tr("needs your answer", "ждёт ответа")
            waits -> tr("needs your permission", "ждёт разрешения")
            busy -> tr("working", "работает")
            last?.error != null -> tr("ended with an error", "закончился ошибкой")
            // a branch is named only when the project is on another one
            else ->
                day(chat.updated) +
                    if (
                        chat.branch.isEmpty() ||
                            w.commits.tree?.branch.isNullOrEmpty() ||
                            chat.branch == w.commits.tree?.branch
                    )
                        ""
                    else "  ·  " + chat.branch
        }
    val editing = name
    if (editing != null) {
        val keyboard = remember { FocusRequester() }
        LaunchedEffect(Unit) { keyboard.requestFocus() }
        Field(
            editing,
            { name = it },
            Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (it.key == Key.Enter) w.conversations.rename(chat, editing)
                if (it.key == Key.Enter || it.key == Key.Escape) name = null
                it.key == Key.Enter || it.key == Key.Escape
            },
        )
        return
    }
    Row(
        Modifier.fillMaxWidth()
            .hoverable(source)
            .press(
                round(8),
                if (chat === w.chat) p.soft else Color.Transparent,
                if (chat === w.chat) p.soft else p.raise,
            ) {
                w.openChat(chat)
                app.focusComposer()
            }
            .padding(start = 9.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
    ) {
        Dot(
            if (waits) p.warn
            else if (busy) p.accent
            else if (last?.error != null) p.bad else p.mute.copy(alpha = 0.45f),
            8,
            Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Label(chat.title, lines = 1)
            Label(note, color = if (waits) p.warn else p.mute, size = 12.sp, lines = 1)
        }
        Box(Modifier.size(26.dp)) {
            if (over || menu) IconButton(Icons.more, tr("More", "Ещё"), size = 26) { menu = true }
            Menu(
                menu,
                { menu = false },
                listOf(
                    Choice(tr("Rename", "Переименовать")) { name = chat.title },
                    Choice(tr("Delete the chat", "Удалить чат"), danger = true) {
                        w.deleteChat(chat)
                    },
                ),
                toRight = true,
            )
        }
    }
}
