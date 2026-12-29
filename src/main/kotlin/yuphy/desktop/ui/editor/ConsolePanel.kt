// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.nio.charset.Charset
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.FollowEnd
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

// ----------------------------------------------------------------- console --

/** Switching to Agents must not discard a command that has not been submitted. */
internal class ConsoleDraft {
    val command = mutableStateOf(TextFieldValue(""))
    val historyIndex = mutableIntStateOf(0)
}

@Composable
internal fun ConsolePanel(app: App, w: Workspace, draft: ConsoleDraft, modifier: Modifier) =
    Column(modifier.background(c.panel, round(11)).clip(round(11))) {
        val tick = app.live()
        val p = c
        Row(
            Modifier.fillMaxWidth().height(36.dp).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icons.terminal.Draw(p.accent, 16.dp)
            Spacer(Modifier.width(8.dp))
            Label(tr("Terminal", "Терминал"), weight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Label(
                w.files.relative(w.console.dir).ifEmpty { w.displayName },
                Modifier.weight(1f),
                color = p.mute,
                size = 12.sp,
                lines = 1,
            )
            Label(w.console.shellName, color = p.mute, size = 12.sp, lines = 1)
            Spacer(Modifier.width(6.dp))
            if (WINDOWS) Encoding(app, w)
            if (w.console.busy)
                Action(tr("Stop", "Остановить"), Look.RAISED, small = true) { w.console.stop() }
            if (w.console.lines.isNotEmpty())
                Action(tr("Clear", "Очистить"), Look.QUIET, small = true) { w.console.clear() }
            IconButton(
                Icons.down,
                tr("Hide the terminal", "Скрыть терминал"),
                size = 26,
                glyph = 15,
            ) {
                app.bottom = null
            }
        }
        Divider()
        val lines = w.console.lines.size
        val list = rememberLazyListState()
        FollowEnd(list, lines - 1, tick, w.console.busy)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SelectionContainer {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    list,
                    PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    items(lines) { i ->
                        app.live()
                        val l = w.console.lines.getOrNull(i) ?: ""
                        Column {
                            BasicText(
                                l.ifEmpty { " " },
                                style =
                                    mono(
                                        if (l.startsWith("$ ")) p.accent
                                        else if (l.startsWith("[") && l.endsWith("]")) p.warn
                                        else p.ink
                                    ),
                            )
                            w.console.result(i)?.let { ResultMode(w, i, it) }
                        }
                    }
                }
            }
            Scroller(list)
        }
        ConsolePrompt(app, w, draft)
    }

@Composable
private fun ConsolePrompt(app: App, w: Workspace, draft: ConsoleDraft) {
    val keyboard = remember(w) { FocusRequester() }
    LaunchedEffect(app.terminalRequest, w) {
        if (app.terminalRequest === w) {
            keyboard.requestFocus()
            app.terminalFocused()
        }
    }
    app.live()
    val p = c
    var value by draft.command
    var past by draft.historyIndex
    fun recall(step: Int) {
        val n = (past + step).coerceIn(0, w.console.history.size)
        past = n
        val s = if (n == 0) "" else w.console.history[w.console.history.size - n]
        value = TextFieldValue(s, TextRange(s.length))
    }
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 9.dp)) {
        BasicText("$ ", style = mono(p.accent))
        Box(Modifier.weight(1f)) {
            if (value.text.isEmpty())
                BasicText(
                    if (w.console.busy) tr("a command is running", "команда выполняется")
                    else tr("a command, Enter runs it", "команда, Enter запустит"),
                    style = mono(p.mute),
                    maxLines = 1,
                )
            BasicTextField(
                value,
                { value = it },
                Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                            if (!w.console.busy) {
                                w.console.run(value.text)
                                value = TextFieldValue("")
                                past = 0
                            }
                            true
                        }
                        e.key == Key.DirectionUp -> {
                            recall(1)
                            true
                        }
                        e.key == Key.DirectionDown -> {
                            recall(-1)
                            true
                        }
                        e.key == Key.C &&
                            e.isCtrlPressed &&
                            value.selection.collapsed &&
                            w.console.busy -> {
                            w.console.stop()
                            true
                        }
                        else -> false
                    }
                },
                textStyle = mono(p.ink),
                singleLine = true,
                cursorBrush = SolidColor(p.accent),
            )
        }
    }
}

@Composable
private fun Encoding(app: App, w: Workspace) {
    app.live()
    var menu by remember { mutableStateOf(false) }
    val console = w.console
    val selected = if (console.busy) console.runningEncoding else console.nextEncoding
    val options =
        listOf(
            tr("Auto", "Авто") to null,
            "UTF-8" to Charsets.UTF_8,
            "Windows-1251" to Charset.forName("windows-1251"),
            "OEM 866" to Charset.forName("IBM866"),
        )
    val title = options.first { it.second == selected }.first
    Tip(tr("Output encoding for one command", "Кодировка вывода одной команды")) {
        Box {
            val caption =
                if (console.busy) tr("Running", "Выполняется")
                else tr("Next command", "Следующая команда")
            Action("$caption · $title ▾", Look.SOFT, small = true, enabled = !console.busy) {
                menu = true
            }
            Menu(
                menu,
                { menu = false },
                options.map { (label, value) ->
                    Choice(label, chosen = selected == value) {
                        console.nextEncoding = value
                        w.scope.changed()
                    }
                },
                above = true,
                header = tr("Next command only", "Только следующая команда"),
                toRight = true,
            )
        }
    }
}

@Composable
private fun ResultMode(w: Workspace, index: Int, label: String) {
    val console = w.console
    var menu by remember(label) { mutableStateOf(false) }
    yuphy.desktop.ui.kit.WrapRow {
        Label(label, color = c.mute, size = 12.sp)
        if (WINDOWS && index == console.lastResult) {
            if (console.canReadAgain)
                Box {
                    Action(tr("Read as…", "Прочитать иначе"), Look.SOFT, small = true) {
                        menu = true
                    }
                    Menu(
                        menu,
                        { menu = false },
                        listOf("UTF-8", "windows-1251", "IBM866").map { name ->
                            Choice(
                                if (name == "IBM866") "OEM 866"
                                else if (name == "windows-1251") "Windows-1251" else name
                            ) {
                                console.readAgain(Charset.forName(name))
                            }
                        } +
                            Choice(tr("Restore original view", "Вернуть исходный вид")) {
                                console.readAgain(null)
                            },
                        above = true,
                    )
                }
            else
                Label(
                    tr(
                        "Available for the next command only",
                        "Доступно только для следующей команды",
                    ),
                    color = c.mute,
                    size = 12.sp,
                )
        }
    }
}
