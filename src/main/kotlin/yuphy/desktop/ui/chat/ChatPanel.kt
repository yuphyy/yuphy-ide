// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.FollowEnd
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.enterPanel
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** The middle of the window: the conversation and the composer. */
@Composable
fun ChatPanel(app: App, w: Workspace, modifier: Modifier, start: @Composable () -> Unit) {
    app.live()
    val chat = w.chat
    val startVisible =
        !w.talk &&
            w.scope.taskId == null &&
            w.editor.tabs.isEmpty() &&
            !w.answers.busy &&
            w.draft.text.isEmpty() &&
            w.draft.files.isEmpty() &&
            w.answers.editing == null &&
            chat?.messages.isNullOrEmpty()
    val place = rememberWorkPlace(app, w)
    var over by remember { mutableStateOf(false) }
    val highlight = over || app.fileDrag.overChat
    Column(
        modifier
            .background(c.panel, round(11))
            .clip(round(11))
            .onGloballyPositioned { app.fileDrag.chatBounds = it.boundsInRoot() }
            .then(
                if (app.fileDrag.overChat) Modifier.border(1.dp, c.accent, round(11)) else Modifier
            )
            .takesFiles(app, w) { over = it }
    ) {
        Row(
            Modifier.fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                if (startVisible) w.displayName else chat?.title ?: tr("New chat", "Новый чат"),
                Modifier.weight(1f),
                size = 14.sp,
                weight = FontWeight.SemiBold,
                lines = 1,
            )
            if (place != null) WorkPlaceIndicator(place, w)
            if (!w.talk && w.editor.visible)
                Action(tr("Hide chat", "Свернуть чат"), Look.QUIET, small = true) {
                    app.chatVisibility[w] = false
                    w.editor.requestEditor()
                }
        }
        val was = chat?.branch ?: ""
        if (
            was.isNotEmpty() && w.commits.tree?.branch?.let { it.isNotEmpty() && it != was } == true
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    tr("was on $was", "шёл в $was"),
                    Modifier.weight(1f),
                    color = c.mute,
                    size = 12.sp,
                    lines = 1,
                )
                Action(
                    tr("Go there", "Перейти"),
                    Look.QUIET,
                    small = true,
                    enabled = w.branches.doing == null,
                ) {
                    w.goToBranch(was)
                }
            }
        }
        Divider()
        Box(Modifier.weight(1f).fillMaxWidth().enterPanel(chat?.id)) {
            if (startVisible) start()
            else if (chat == null || chat.messages.isEmpty()) EmptyChat(app, w, place)
            else MessageList(app, w, chat)
        }
        Reading(848) { Composer(app, w, highlight) }
    }
}

/** A wide window does not make lines longer than is comfortable to read. */
@Composable
internal inline fun Reading(width: Int = 820, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = width.dp).fillMaxWidth()) { content() }
    }

@Composable
private fun MessageList(app: App, w: Workspace, chat: Chat) =
    key(chat.id) {
        val tick = app.live()
        val list = rememberLazyListState()
        val n = chat.messages.size
        FollowEnd(list, n, tick, n)
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                list,
                PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                items(n, { it }) { i ->
                    app.live()
                    chat.messages.getOrNull(i)?.let { m ->
                        Reading {
                            if (m.role == "user") UserMessage(m) { w.answers.edit(m) }
                            else AgentMessage(app, w, chat, m, i, i == chat.messages.size - 1)
                        }
                    }
                }
                item("end") { Spacer(Modifier.height(1.dp)) }
            }
            Scroller(list)
        }
    }
