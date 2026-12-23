package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Appearance

internal class SearchHit(val title: String, val note: String, val go: () -> Unit)

/** Finds files, chats and commands of the program by one field. */
@Stable
internal class SearchState(private val app: App, private val w: Workspace) {
    var text by mutableStateOf("")
    var hits by mutableStateOf<List<SearchHit>>(emptyList())
        private set

    var index by mutableIntStateOf(0)
        private set

    fun find() {
        val words = text.trim()
        val commands = commands().filter { it.title.contains(words, true) }
        w.files.find(words) { found ->
            // without words the commands are the most useful, with them the files
            hits =
                if (words.isEmpty()) commands + found.take(6).map(::fileHit)
                else found.take(14).map(::fileHit) + chats(words) + commands
            index = 0
        }
    }

    private fun fileHit(path: String) =
        SearchHit(path.substringAfterLast('/'), path.substringBeforeLast('/', "")) {
            w.editor.open(w.base.resolve(path))
        }

    private fun chats(words: String) =
        w.conversations.all
            .filter { it.title.contains(words, true) }
            .take(6)
            .map {
                SearchHit(it.title, tr("chat", "чат")) {
                    w.openChat(it)
                    app.focusComposer()
                }
            }

    // -------------------------------------------------------------- commands --

    private fun commands(): List<SearchHit> =
        beginning() + (if (w.talk) emptyList() else ofProject()) + ofProgram() + models()

    private fun beginning() =
        listOf(
            SearchHit(tr("New chat", "Новый чат"), keyName("N")) {
                w.openChat(null)
                app.focusComposer()
            },
            SearchHit(tr("Open a folder", "Открыть папку"), keyName("O")) {
                app.ui { app.chooseProject() }
            },
        )

    private fun ofProject() =
        listOf(
            SearchHit(tr("Commit", "Коммит"), "") { app.side = Side.COMMIT },
            SearchHit(tr("Branches", "Ветки"), keyName("B")) { app.showBranches(true) },
            SearchHit("Git Flow", tr("branches as a picture", "ветки на схеме")) {
                w.showGitFlow()
            },
            SearchHit(tr("Agents at work", "Работа агентов"), keyName("G")) {
                app.bottom = Bottom.AGENTS
            },
            SearchHit(tr("Terminal", "Терминал"), keyName("J")) { app.bottom = Bottom.TERMINAL },
        )

    private fun ofProgram() =
        listOfNotNull(
            app.settings.bb
                .firstOrNull { it.ready }
                ?.let { server ->
                    SearchHit(
                        tr("Usage of providers in bb", "Использование провайдеров в bb"),
                        tr("limits", "лимиты"),
                    ) {
                        app.showUsage(w.selection.bb ?: server)
                    }
                },
            if (w.talk)
                SearchHit(tr("Work with a project", "Работа с проектом"), keyName("2")) {
                    app.showTalk(false)
                }
            else SearchHit(tr("Ordinary chat", "Обычный чат"), keyName("1")) { app.showTalk(true) },
            SearchHit(tr("Switch the theme", "Сменить тему"), "") {
                app.update { it.copy(theme = Appearance.of(it.theme).next().id) }
            },
            SearchHit(tr("Settings", "Настройки"), keyName(",")) { app.settingsPage = Page.GENERAL },
        )

    private fun models() =
        w.selection
            .models()
            .filter { !it.chosen }
            .map { m ->
                SearchHit(
                    tr("Answer with ", "Отвечать моделью ") + m.label,
                    m.hint.ifEmpty { m.group },
                ) {
                    w.selection.use(m)
                }
            }

    // ---------------------------------------------------------------- choosing --

    fun go(hit: SearchHit) {
        app.searchShown = false
        hit.go()
    }

    /** Returns true when the key means something here. */
    fun onKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val n = maxOf(1, hits.size)
        when (e.key) {
            Key.DirectionDown -> index = (index + 1) % n
            Key.DirectionUp -> index = (index + n - 1) % n
            Key.Enter,
            Key.NumPadEnter -> hits.getOrNull(index)?.let(::go)
            else -> return false
        }
        return true
    }
}
