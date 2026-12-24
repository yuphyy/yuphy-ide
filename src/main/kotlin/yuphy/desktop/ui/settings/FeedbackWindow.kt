// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Feedback
import yuphy.desktop.domain.settings.FeedbackKind
import yuphy.desktop.domain.settings.IssueDraft
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.VERSION
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun FeedbackWindow(app: App) {
    var failed by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    FeedbackForm(close = { app.feedbackShown = false }, failed = failed, opening = opening) { url ->
        opening = true
        failed = false
        app.background {
            // An exception from the browser can contain the entire issue URL.
            val success =
                runCatching { app.services.system.browse(url) == null }.getOrDefault(false)
            app.ui {
                opening = false
                failed = !success
            }
        }
    }
}

@Composable
internal fun FeedbackForm(
    close: () -> Unit,
    failed: Boolean,
    opening: Boolean,
    open: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    var bug by remember {
        mutableStateOf(
            Feedback(
                FeedbackKind.BUG,
                version = VERSION,
                system =
                    listOf(System.getProperty("os.name", ""), System.getProperty("os.version", ""))
                        .joinToString(" ")
                        .trim(),
            )
        )
    }
    var idea by remember { mutableStateOf(Feedback(FeedbackKind.IDEA)) }
    var kind by remember { mutableStateOf(FeedbackKind.BUG) }
    var preview by remember { mutableStateOf<IssueDraft?>(null) }
    var secret by remember { mutableStateOf(false) }
    val report = if (kind == FeedbackKind.BUG) bug else idea
    Overlay({}) {
        Sheet(Modifier.align(Alignment.Center).padding(20.dp).width(632.dp).silentClick()) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        tr("Feedback", "Обратная связь"),
                        Modifier.weight(1f),
                        size = 18.sp,
                        weight = FontWeight.SemiBold,
                    )
                    IconButton(
                        Icons.close,
                        tr("Close", "Закрыть"),
                        size = 28,
                        glyph = 12,
                        onClick = close,
                    )
                }
                val issue = preview
                if (issue == null) {
                    Switch(
                        listOf(
                            FeedbackKind.BUG to tr("Report a bug", "Сообщить об ошибке"),
                            FeedbackKind.IDEA to tr("Suggest a feature", "Предложить функцию"),
                        ),
                        kind,
                    ) {
                        kind = it
                        secret = false
                    }
                    key(kind) {
                        FeedbackFields(report) {
                            if (it.kind == FeedbackKind.BUG) bug = it else idea = it
                            secret = false
                        }
                    }
                    if (secret)
                        Note(
                            tr(
                                "Remove possible secrets before previewing.",
                                "Удалите возможные секреты перед просмотром.",
                            ),
                            color = c.bad,
                        )
                    else
                        Note(
                            tr(
                                "Remove personal data and keys. No files, chats or logs are attached.",
                                "Уберите личные данные и ключи. Файлы, чаты и журналы не прикрепляются.",
                            )
                        )
                    Divider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Action(tr("Preview", "Предпросмотр"), Look.MAIN, enabled = report.ready) {
                            preview = report.preview()
                            secret = preview == null
                        }
                    }
                } else IssuePreview(issue, failed, opening, { preview = null }, open)
            }
        }
    }
}

@Composable
private fun ColumnScope.FeedbackFields(report: Feedback, change: (Feedback) -> Unit) {
    val bug = report.kind == FeedbackKind.BUG
    val scroll = rememberScrollState()
    Box(Modifier.weight(1f, fill = false)) {
        Column(
            Modifier.verticalScroll(scroll).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Entry(tr("Title", "Заголовок"), report.title) { change(report.copy(title = it)) }
            if (bug)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Entry(tr("IDE version", "Версия IDE"), report.version, Modifier.weight(1f)) {
                        change(report.copy(version = it))
                    }
                    Entry(
                        tr("Operating system", "Операционная система"),
                        report.system,
                        Modifier.weight(2f),
                    ) {
                        change(report.copy(system = it))
                    }
                }
            Entry(
                if (bug) tr("Steps to reproduce", "Шаги для воспроизведения")
                else tr("What are you trying to do?", "Какую задачу вы решаете?"),
                report.steps,
                lines = 3,
            ) {
                change(report.copy(steps = it))
            }
            Entry(
                if (bug) tr("Expected result", "Ожидаемый результат")
                else tr("What would you change?", "Что вы предлагаете изменить?"),
                report.expected,
                lines = 2,
            ) {
                change(report.copy(expected = it))
            }
            Entry(
                if (bug) tr("Actual result", "Фактический результат")
                else tr("How would you check it?", "Как проверить результат?"),
                report.actual,
                lines = 2,
            ) {
                change(report.copy(actual = it))
            }
        }
        Box(Modifier.matchParentSize()) { Scroller(scroll) }
    }
}

@Composable
private fun Entry(
    name: String,
    value: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    change: (String) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(name, weight = FontWeight.Medium)
        Field(value, change, Modifier.fillMaxWidth(), lines = lines)
    }
}

@Composable
private fun ColumnScope.IssuePreview(
    issue: IssueDraft,
    failed: Boolean,
    opening: Boolean,
    edit: () -> Unit,
    open: (String) -> Unit,
) {
    val link = issue.filledForm
    Note(issue.form, color = c.accent)
    val scroll = rememberScrollState()
    Box(Modifier.weight(1f, fill = false)) {
        SelectionContainer {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Label(issue.title, weight = FontWeight.SemiBold, size = 16.sp)
                Label(issue.body)
            }
        }
        Box(Modifier.matchParentSize()) { Scroller(scroll) }
    }
    Note(
        if (link != null)
            tr(
                "Opening GitHub sends the text in the URL. It may stay in browser history. You decide whether to publish it on GitHub.",
                "При открытии GitHub текст передаётся в адресе страницы и может остаться в истории браузера. Публикацию вы подтверждаете на GitHub.",
            )
        else
            tr(
                "The text is too long for a link. Copy it and paste it into the empty form on GitHub.",
                "Текст слишком длинный для ссылки. Скопируйте его и вставьте в пустую форму на GitHub.",
            ),
        color = c.warn,
    )
    if (failed)
        Note(
            tr(
                "Could not open the browser. Copy the text and open GitHub yourself.",
                "Не удалось открыть браузер. Скопируйте текст и откройте GitHub вручную.",
            ),
            color = c.bad,
        )
    Divider()
    WrapRow {
        Action(tr("Edit", "Изменить"), enabled = !opening, onClick = edit)
        CopyButton(tr("Copy text", "Копировать текст")) {
            SystemClipboard.copy(issue.title + "\n\n" + issue.body)
        }
        Action(
            if (link != null) tr("Open GitHub", "Открыть GitHub")
            else tr("Open empty form", "Открыть пустую форму"),
            Look.MAIN,
            enabled = !opening,
        ) {
            open(link ?: issue.form)
        }
    }
}
