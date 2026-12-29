// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.PlatformSnapshot
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.*

@Composable
internal fun ReturnToProject(view: PullView) {
    Action(tr("Back to project", "К проекту"), Look.SOFT, small = true) {
        view.app.side = Side.FILES
    }
}

@Composable
internal fun LocalRepository(d: PlatformDesk, s: PlatformSnapshot?) {
    val workspace = d.view.workspace
    val failed = d.issue.isNotEmpty()
    val invalid = s?.configured == true
    val loading = d.busy || (s == null && !failed)
    val title =
        when {
            loading -> tr("Checking Git settings…", "Проверяем настройки Git…")
            failed && d.missingRepository ->
                yuphy.desktop.application.git.GitReadiness.MISSING.description()
            failed -> tr("Could not read Git settings", "Не удалось прочитать настройки Git")
            invalid -> tr("Check the repository address", "Проверьте адрес репозитория")
            else -> tr("No remote repository", "Нет удалённого репозитория")
        }
    val detail =
        when {
            loading -> tr("Reading local settings.", "Читаем локальные настройки.")
            failed && d.missingRepository ->
                tr(
                    "Open Commit to set up Git. Add a remote only if you want pull requests.",
                    "Откройте «Коммит», чтобы настроить Git. Для Pull Requests понадобится удалённый репозиторий.",
                )
            failed ->
                tr(
                    "Check that Git is installed and the repository is accessible.",
                    "Проверьте, что Git установлен и есть доступ к репозиторию.",
                )
            invalid ->
                tr(
                    "Use one SSH or HTTPS fetch URL. Keep passwords and tokens separate.",
                    "Укажите один адрес для чтения по SSH или HTTPS. Храните пароль и токен отдельно.",
                )
            else ->
                tr(
                    "You can edit files and commit locally. For pull requests, connect a repository over SSH or HTTPS.",
                    "Можно работать с файлами и делать коммиты локально. Для Pull Requests подключите репозиторий по SSH или HTTPS.",
                )
        }
    var help by remember(s, loading) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    Box(
        Modifier.fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 600.dp)
                .fillMaxWidth()
                .background(c.panel, round(12))
                .onPreviewKeyEvent {
                    if (help && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                        help = false
                        focus.requestFocus()
                        true
                    } else false
                }
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icons.pulls.Draw(c.accent)
                Note(
                    listOf(workspace.displayName, s?.current.orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                )
            }
            Guide(Suit.SCOUT, title, detail, if (loading) Pose.WORK else Pose.REST)
            if (!loading)
                WrapRow {
                    if (failed && d.missingRepository)
                        Action(tr("Commit", "Коммит"), Look.MAIN) {
                            d.view.app.side = yuphy.desktop.ui.state.Side.COMMIT
                        }
                    if (!failed)
                        Action(
                            if (help) tr("Hide help", "Скрыть справку")
                            else if (invalid) tr("How to fix", "Как исправить")
                            else tr("How to connect", "Как подключить"),
                            Look.MAIN,
                            Modifier.focusRequester(focus),
                        ) {
                            help = !help
                        }
                    Action(
                        if (failed) tr("Retry", "Повторить")
                        else tr("Check again", "Проверить снова"),
                        if (failed) Look.MAIN else Look.SOFT,
                    ) {
                        d.load()
                    }
                }
            if (help) {
                Divider()
                Label(
                    tr(
                        "Copy the SSH or HTTPS clone address from the repository page. Authenticate with your SSH agent or Git credential manager.",
                        "Скопируйте адрес клонирования SSH или HTTPS со страницы репозитория. Для входа используйте SSH-агент или менеджер учётных данных Git.",
                    )
                )
                Note(
                    if (invalid)
                        tr(
                            "Inspect git remote -v locally and correct the existing fetch URL with git remote set-url.",
                            "Проверьте git remote -v локально и исправьте адрес чтения через git remote set-url.",
                        )
                    else
                        tr(
                            "In the terminal run git remote add origin <address> with your own address, then check again.",
                            "В терминале выполните git remote add origin <адрес>, подставив свой адрес, затем проверьте снова.",
                        )
                )
                Action(
                    if (d.view.app.bottom == Bottom.TERMINAL)
                        tr("Focus terminal", "Перейти в терминал")
                    else tr("Open terminal", "Открыть терминал"),
                    Look.SOFT,
                ) {
                    d.view.app.focusTerminal(workspace)
                }
            }
        }
    }
}
