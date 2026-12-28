// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import yuphy.desktop.application.editor.ProjectMatch
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.SearchMode
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Appearance
import yuphy.engine.common.Cancel

internal class SearchHit(
    val title: String,
    val note: String,
    val match: ProjectMatch? = null,
    val go: () -> Unit,
)

private const val SEARCH_DELAY_MS = 250L

/** One open search window. Each edit retires both the worker and any queued UI callbacks. */
@Stable
internal class SearchState(private val app: App, private val w: Workspace) {
    private var request = Cancel()
    var text by mutableStateOf("")
        private set

    var hits by mutableStateOf<List<SearchHit>>(emptyList())
        private set

    var index by mutableIntStateOf(0)
        private set

    var busy by mutableStateOf(false)
        private set

    var notice by mutableStateOf("")
        private set

    var retry by mutableStateOf(false)
        private set

    fun stop() {
        request.cancel()
        busy = false
        retry = true
        notice = tr("Search stopped.", "Поиск остановлен.")
    }

    fun find(input: String, mode: SearchMode) {
        request.cancel()
        val task = Cancel()
        request = task
        text = input
        hits = emptyList()
        index = 0
        notice = ""
        retry = false
        busy = false
        if (mode == SearchMode.CONTENT) {
            if (w.talk || input.isBlank()) return
            busy = true
            w.scope.later(SEARCH_DELAY_MS) { if (!task.isCancelled) content(input, task) }
            return
        }
        val words = text.trim()
        val commands = commands().filter { it.title.contains(words, true) }
        w.files.find(words) { found ->
            if (task.isCancelled) return@find
            // without words the commands are the most useful, with them the files
            hits =
                if (words.isEmpty()) commands + found.take(6).map(::fileHit)
                else found.take(14).map(::fileHit) + chats(words) + commands
        }
    }

    private fun content(input: String, task: Cancel) {
        w.files.search(
            input,
            task,
            {
                busy = false
                notice = it
                retry = true
            },
        ) { result ->
            busy = false
            hits =
                result.lines.map { match ->
                    SearchHit(match.path, match.preview, match) { w.editor.openMatch(match, input) }
                }
            notice =
                when {
                    result.more ->
                        tr(
                            "Showing the first ${hits.size} lines. Refine your search to see more.",
                            "Показаны первые ${hits.size} строк. Уточните запрос, чтобы увидеть остальные.",
                        )
                    hits.isEmpty() -> tr("Nothing found.", "Ничего не нашлось.")
                    else ->
                        count(
                            hits.size,
                            "matching line",
                            "matching lines",
                            "строка",
                            "строки",
                            "строк",
                        )
                }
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
            SearchHit(tr("Create project", "Создать проект"), "") { app.newProjectShown = true },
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
            Key.NumPadEnter ->
                if (retry) find(text, SearchMode.CONTENT) else hits.getOrNull(index)?.let(::go)
            else -> return false
        }
        return true
    }
}
