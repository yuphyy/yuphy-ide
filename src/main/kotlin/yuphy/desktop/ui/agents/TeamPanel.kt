package yuphy.desktop.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.team.AgentNode
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.ui.chat.Step
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.Switch
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.text.MarkdownText
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

private const val SHOWN = 40

/**
 * The work of all the agents of a chat as a picture: who has given a task to whom, who is busy, how
 * it has ended.
 */
@Composable
fun TeamPanel(app: App, w: Workspace, modifier: Modifier) =
    Column(modifier.background(c.panel, round(11)).clip(round(11))) {
        app.live()
        val p = c
        val crew = w.teamActivity()
        var time by remember { mutableStateOf(false) }
        var picked by remember(w.chat?.id) { mutableStateOf<String?>(null) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(crew.busy) {
            now = System.currentTimeMillis()
            while (crew.busy) {
                delay(1000)
                now = System.currentTimeMillis()
            }
        }
        // the one that waits for the others does not count
        val busy = maxOf(1, crew.members.count { it.busy })
        Row(
            Modifier.fillMaxWidth().height(40.dp).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icons.robot.Draw(if (crew.busy) p.accent else p.mute, 17.dp)
            Spacer(Modifier.width(9.dp))
            Label(tr("Agents", "Агенты"), weight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            val tokens = crew.members.sumOf { it.tokens }
            Label(
                listOfNotNull(
                        if (crew.busy)
                            count(
                                busy,
                                "is working",
                                "are working",
                                "работает",
                                "работают",
                                "работают",
                            )
                        else if (crew.spans.isEmpty()) null
                        else tr("the last answer", "последний ответ"),
                        if (tokens > 0) thousands(tokens) else null,
                    )
                    .joinToString(" · "),
                Modifier.weight(1f),
                color = p.mute,
                size = 12.sp,
                lines = 1,
            )
            if (crew.spans.isNotEmpty())
                Switch(
                    listOf(false to tr("Picture", "Схема"), true to tr("By time", "По времени")),
                    time,
                ) {
                    time = it
                }
            IconButton(Icons.close, tr("Close", "Закрыть"), size = 28, glyph = 11) {
                app.bottom = null
            }
        }
        Divider()
        val hand = crew.all.firstOrNull { it.id == picked }
        if (time && crew.spans.isNotEmpty())
            TeamTimeline(crew, now, picked, Modifier.weight(1f).fillMaxWidth()) {
                picked = if (picked == it) null else it
            }
        else
            TeamPicture(crew, now, picked, Modifier.weight(1f).fillMaxWidth()) {
                picked = if (picked == it) null else it
            }
        if (hand != null)
            AgentDetails(app, w, hand, Modifier.weight(1f).fillMaxWidth()) { picked = null }
        else if (crew.members.isEmpty())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Note(
                    if (w.selection.bb?.mirror == false)
                        tr(
                            "If the agent of bb calls helpers, they will appear here.",
                            "Если агент bb позовёт помощников, они появятся здесь.",
                        )
                    else if (w.selection.alone)
                        tr("This chat works without the team.", "Этот чат работает без команды.")
                    else
                        tr(
                            "One agent works here. With a team it gives tasks to others, and you see all of them here.",
                            "Здесь работает один агент. С командой он раздаёт поручения, и всех видно на этой схеме.",
                        ),
                    Modifier.weight(1f),
                )
                if (w.selection.bb?.mirror != false && !w.selection.alone) {
                    Spacer(Modifier.width(10.dp))
                    Action(tr("Make a team", "Собрать команду"), Look.SOFT, small = true) {
                        app.settingsPage = Page.TEAM
                    }
                }
            }
    }

private fun thousands(n: Int): String =
    if (n < 1000) count(n, "token", "tokens", "токен", "токена", "токенов")
    else tr("${(n + 500) / 1000}k tokens", "${(n + 500) / 1000} тыс. токенов")

@Composable
internal fun colorOf(h: AgentNode): Color =
    when (h.state) {
        "run" -> c.accent
        "wait" -> c.warn
        "ok" -> if (h.outcome == "return") c.warn else c.ok
        "err" -> c.bad
        else -> c.mute
    }

internal fun stateName(h: AgentNode): String =
    when (h.state) {
        "run",
        "wait" -> h.now.ifEmpty { tr("works", "работает") }
        "ok" ->
            if (h.outcome == "accept") tr("accepted the work", "принял работу")
            else if (h.outcome == "return") tr("returned the work", "вернул работу")
            else tr("done", "готово")
        "err" -> tr("ended with an error", "закончил с ошибкой")
        "denied" -> tr("stopped", "остановлен")
        else ->
            if (h.id == TeamActivity.LEAD) tr("ready", "готов")
            else tr("waits for a task", "ждёт поручения")
    }

// ------------------------------------------------------------- one of them --

/** What an agent has said and done. */
@Composable
private fun AgentDetails(
    app: App,
    w: Workspace,
    h: AgentNode,
    modifier: Modifier,
    close: () -> Unit,
) =
    Column(modifier) {
        app.live()
        Divider()
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(colorOf(h), 8)
            Spacer(Modifier.width(8.dp))
            Label(h.name, weight = FontWeight.SemiBold, lines = 1)
            Spacer(Modifier.width(10.dp))
            Label(
                listOfNotNull(stateName(h), if (h.tokens > 0) thousands(h.tokens) else null)
                    .joinToString(" · "),
                Modifier.weight(1f),
                color = c.mute,
                size = 12.sp,
                lines = 1,
            )
            val page = h.runs.lastOrNull()?.page ?: ""
            if (page.isNotEmpty())
                Action(tr("Open in bb", "Открыть в bb"), Look.QUIET, small = true) {
                    app.browse(page)
                }
            IconButton(Icons.close, tr("Close", "Закрыть"), size = 26, glyph = 10) { close() }
        }
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 14.dp, end = 18.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val steps = h.steps.toList()
                if (steps.size > SHOWN)
                    Note(
                        tr(
                            "The last $SHOWN steps of ${steps.size}",
                            "Последние $SHOWN шагов из ${steps.size}",
                        )
                    )
                for (s in steps.takeLast(SHOWN)) key(s.id) {
                    Step(app, w, s, "crew:${w.chat?.id}:${s.id}", false)
                }
                if (steps.isEmpty() && h.runs.isEmpty())
                    Note(
                        if (h.id == TeamActivity.LEAD)
                            tr(
                                "It has not used any tools here.",
                                "Инструментов он здесь не использовал.",
                            )
                        else
                            tr(
                                "It has had no tasks in this chat yet.",
                                "Поручений в этом чате у него ещё не было.",
                            )
                    )
                for ((i, r) in h.runs.withIndex()) if (r.detail.isNotEmpty())
                    key("said$i") {
                        Note(
                            if (h.runs.size > 1)
                                tr("Its answer, task ${i + 1}", "Его ответ, поручение ${i + 1}")
                            else tr("Its answer", "Его ответ"),
                            Modifier.padding(top = 6.dp),
                        )
                        SelectionContainer {
                            MarkdownText(
                                r.detail,
                                w.editor::open,
                                app::browse,
                                SystemClipboard::copy,
                            )
                        }
                    }
            }
            Scroller(scroll)
        }
    }
