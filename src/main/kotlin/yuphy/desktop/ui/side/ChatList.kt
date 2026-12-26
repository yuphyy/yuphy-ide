// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
import yuphy.desktop.application.chat.ChatFormat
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
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

// ------------------------------------------------------------------- chats --

@Composable
internal fun ColumnScope.ChatList(app: App, w: Workspace) {
    app.live()
    val history = w.conversations
    val archived = history.all.count { it.archived }
    var archive by
        remember(w, w.chat, w.chat?.archived, archived > 0) {
            mutableStateOf(w.chat?.archived == true)
        }
    val inArchive = archive && archived > 0
    PanelHead(if (inArchive) tr("Archive", "Архив") else tr("Chats", "Чаты")) {
        if (archived > 0) {
            IconButton(
                Icons.archive,
                if (inArchive) tr("Back to chats", "Вернуться к чатам")
                else tr("Archive", "Архив") + " ($archived)",
                active = inArchive,
            ) {
                archive = !inArchive
            }
            Spacer(Modifier.width(4.dp))
        }
        if (w.scope.taskId != null)
            Action(tr("Tasks", "Задачи"), Look.RAISED, small = true) { app.tasks.show(w) }
        else
            Action(tr("New", "Новый"), Look.RAISED, small = true) {
                archive = false
                w.openChat(null)
                app.focusComposer()
            }
    }
    val groups = history.groups(inArchive)
    if (groups.isEmpty())
        Note(
            if (archived > 0) tr("All chats are in the archive.", "Все чаты в архиве.")
            else tr("Your conversations will be here.", "Здесь будут ваши разговоры."),
            Modifier.padding(horizontal = 14.dp),
        )
    val list = key(w, inArchive) { rememberLazyListState() }
    val folded = remember(w, inArchive) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(w.chat, w.chat?.folder, inArchive) { w.chat?.let { folded.remove(it.folder) } }
    Box(Modifier.weight(1f)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(start = 6.dp, end = 6.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for ((folder, chats) in groups) {
                val heading = folder.isNotEmpty() || groups.size > 1
                val closed = heading && folded[folder] == true
                if (heading)
                    item("folder:$folder") {
                        FolderRow(w, folder, chats.size, closed) { folded[folder] = !closed }
                    }
                if (!closed)
                    items(chats.size, { chats[it].id }) {
                        ChatRow(app, w, chats[it]) { folded.remove(it) }
                    }
            }
        }
        Scroller(list)
    }
}

@Composable
private fun FolderRow(
    w: Workspace,
    folder: String,
    size: Int,
    closed: Boolean,
    toggle: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        NameField(folder, tr("Folder name", "Имя папки"), { editing = false }) {
            w.conversations.renameFolder(folder, it)
        }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .press(round(7), Color.Transparent, c.raise, onClick = toggle)
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            (if (closed) Icons.right else Icons.down).Draw(c.mute, 13.dp)
            if (folder.isNotEmpty()) Icons.folder.Draw(c.mute)
            Label(folder.ifEmpty { tr("No folder", "Без папки") }, Modifier.weight(1f), lines = 1)
            Label(size.toString(), color = c.mute, size = 12.sp)
        }
        if (folder.isNotEmpty())
            IconButton(Icons.edit, tr("Rename folder", "Переименовать папку"), size = 26) {
                editing = true
            }
    }
}

@Composable
private fun NameField(initial: String, hint: String, close: () -> Unit, save: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    fun submit() {
        if (name.isBlank()) return
        close()
        save(name)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Field(
            name,
            { name = it },
            Modifier.weight(1f).focusRequester(keyboard).onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (it.key == Key.Enter) submit()
                if (it.key == Key.Escape) close()
                it.key == Key.Enter || it.key == Key.Escape
            },
            hint = hint,
        )
        IconButton(Icons.check, tr("Save", "Сохранить"), size = 26, enabled = name.isNotBlank()) {
            submit()
        }
        IconButton(Icons.close, tr("Cancel", "Отмена"), size = 26, onClick = close)
    }
}

private enum class ChatAction {
    MENU,
    FOLDER,
    CREATE,
    RENAME,
}

@Composable
private fun ChatRow(app: App, w: Workspace, chat: Chat, expand: (String) -> Unit) {
    app.live()
    val p = c
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    var action by remember { mutableStateOf<ChatAction?>(null) }
    val history = w.conversations
    fun move(name: String) {
        history.move(chat, name)
        expand(chat.folder)
    }
    if (action == ChatAction.CREATE || action == ChatAction.RENAME) {
        val folder = action == ChatAction.CREATE
        NameField(
            if (folder) "" else chat.title,
            if (folder) tr("Folder name", "Имя папки") else tr("Chat name", "Имя чата"),
            { action = null },
        ) {
            if (folder) move(it) else history.rename(chat, it)
        }
        return
    }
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
        if (chat.pinned) Icons.pin.Draw(p.accent, 14.dp, Modifier.padding(top = 3.dp))
        else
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
        ChatMenu(app, w, chat, over, action, { action = it }, ::move)
    }
}

@Composable
private fun ChatMenu(
    app: App,
    w: Workspace,
    chat: Chat,
    over: Boolean,
    action: ChatAction?,
    choose: (ChatAction?) -> Unit,
    move: (String) -> Unit,
) {
    val history = w.conversations
    Box(Modifier.size(26.dp)) {
        if (over || action != null || w.chat === chat)
            IconButton(Icons.more, tr("More", "Ещё"), size = 26) { choose(ChatAction.MENU) }
        if (action == ChatAction.MENU)
            Menu(
                true,
                { choose(null) },
                listOfNotNull(
                    Choice(if (chat.pinned) tr("Unpin", "Открепить") else tr("Pin", "Закрепить")) {
                        history.pin(chat, !chat.pinned)
                    },
                    Choice(tr("Move to folder…", "Переместить в папку…")) {
                        choose(ChatAction.FOLDER)
                    },
                    Choice(tr("Rename", "Переименовать")) { choose(ChatAction.RENAME) },
                    Choice(tr("Export to Markdown", "Экспорт в Markdown")) {
                        w.chatExport.save(
                            chat,
                            ChatFormat.MARKDOWN,
                            FileDialogs(app.window)::saveCopy,
                        )
                    },
                    Choice(tr("Export to PDF", "Экспорт в PDF")) {
                        w.chatExport.save(chat, ChatFormat.PDF, FileDialogs(app.window)::saveCopy)
                    },
                    if (w.scope.taskId != null) null
                    else if (chat.archived)
                        Choice(tr("Restore", "Восстановить")) { history.archive(chat, false) }
                    else Choice(tr("Archive", "В архив")) { w.archiveChat(chat) },
                    if (w.scope.taskId != null) null
                    else
                        Choice(tr("Delete the chat", "Удалить чат"), danger = true) {
                            w.deleteChat(chat)
                        },
                ),
                toRight = true,
            )
        if (action == ChatAction.FOLDER)
            Menu(
                true,
                { choose(null) },
                buildList {
                    add(Choice(tr("New folder…", "Новая папка…")) { choose(ChatAction.CREATE) })
                    if (chat.folder.isNotEmpty())
                        add(Choice(tr("No folder", "Без папки")) { move("") })
                    for (folder in history.folders) add(
                        Choice(folder, chosen = chat.folder == folder) { move(folder) }
                    )
                },
                toRight = true,
                header = tr("Move to folder", "Переместить в папку"),
            )
    }
}
