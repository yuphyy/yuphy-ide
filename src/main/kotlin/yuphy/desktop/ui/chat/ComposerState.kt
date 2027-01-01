// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.system.SystemClipboard

/** The text that is being written, and the list of files or commands over it. */
@Stable
internal class ComposerState(private val app: App, private val w: Workspace) {
    var value by mutableStateOf(shown())
        private set

    private fun shown() = TextFieldValue(w.draft.text, TextRange(w.draft.text.length))

    /** The program has replaced the text. */
    fun showDraft() {
        if (value.text != w.draft.text) value = shown()
    }

    fun change(new: TextFieldValue) {
        value = new
        w.draft.text = new.text
    }

    private fun insert(from: Int, to: Int, words: String) =
        change(
            TextFieldValue(value.text.replaceRange(from, to, words), TextRange(from + words.length))
        )

    fun submit(queueOnly: Boolean = false) {
        if (w.analysis.session != null) return
        if (value.text.isBlank() && w.draft.files.isEmpty()) return
        if (!queueOnly && !w.selection.configured) {
            app.settingsPage = Page.MODEL
            return
        }
        w.answers.submit(value.text, queueOnly)
        value = TextFieldValue("")
    }

    // ------------------------------------------------- the list over the field --

    private val before: String
        get() = value.text.take(value.selection.start)

    /** The beginning of a command that is being typed, or null. */
    val command: String?
        get() =
            if (!value.selection.collapsed || value.text.drop(before.length).startsWith(" ")) null
            else COMMAND.find(before)?.groupValues?.get(1)

    /** The beginning of the name of a file after "@", or null. */
    val file: String?
        get() =
            if (!value.selection.collapsed || command != null || w.talk) null
            else AT.find(before)?.groupValues?.get(1)

    var hints by mutableStateOf<List<Hint>>(emptyList())
        private set

    var index by mutableIntStateOf(0)
        private set

    /** The text the user has closed the list at. */
    private var dismissed by mutableStateOf<String?>(null)
    val listed: Boolean
        get() = (command != null || file != null) && hints.isNotEmpty() && dismissed != before

    fun findHints() {
        index = 0
        val command = command
        val file = file
        when {
            command != null -> hints = commandsLike(command)
            file != null ->
                w.files.find(file) { found -> hints = found.take(MAX_FILES).map(::hintOf) }
            else -> hints = emptyList()
        }
    }

    private fun commandsLike(word: String): List<Hint> =
        w.commands
            .all()
            .filter { it.name.contains(word, true) }
            .sortedBy { !it.name.startsWith(word, true) }
            .map {
                val text = "/${it.name} "
                Hint("/" + it.name, it.hint) {
                    change(TextFieldValue(text, TextRange(text.length)))
                }
            }

    private fun hintOf(path: String) =
        Hint(path.substringAfterLast('/'), path.substringBeforeLast('/', "")) {
            val end = value.selection.start
            val start = value.text.lastIndexOf('@', maxOf(0, end - 1))
            if (start >= 0) insert(start, end, "")
            w.draft.attach(listOf(w.base.resolve(path)))
        }

    fun choose(hint: Hint) {
        hint.pick()
        hints = emptyList()
    }

    fun dismiss() {
        dismissed = before
    }

    // ---------------------------------------------------------------- keyboard --

    /** Returns true when the key means something here. */
    fun onKey(e: KeyEvent): Boolean {
        if (w.analysis.session != null) return true
        if (e.type != KeyEventType.KeyDown) return false
        val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
        if (listed && onKeyInList(e, enter)) return true
        when {
            enter && value.composition == null ->
                if (e.isShiftPressed) insert(value.selection.min, value.selection.max, "\n")
                else submit()
            e.key == Key.Escape && w.answers.busy -> w.answers.stop()
            e.key == Key.V && (if (MAC) e.isMetaPressed else e.isCtrlPressed) -> return pasteFiles()
            else -> return false
        }
        return true
    }

    private fun onKeyInList(e: KeyEvent, enter: Boolean): Boolean {
        when {
            e.key == Key.DirectionDown -> index = (index + 1) % hints.size
            e.key == Key.DirectionUp -> index = (index + hints.size - 1) % hints.size
            enter && !e.isShiftPressed || e.key == Key.Tab -> hints.getOrNull(index)?.let(::choose)
            e.key == Key.Escape -> dismiss()
            else -> return false
        }
        return true
    }

    /** False when there is only text in the clipboard: the field pastes it itself. */
    private fun pasteFiles(): Boolean {
        val files = SystemClipboard.files()
        if (files.isNotEmpty()) w.draft.attach(files)
        return files.isNotEmpty()
    }

    private companion object {
        val AT = Regex("""(?:^|\s)@([^\s@]*)$""")
        val COMMAND = Regex("""^/(\S*)$""")
        const val MAX_FILES = 12
    }
}
