// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.nio.file.Path
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.application.project.cloneProject
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GitEndpoint
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Cancel

@Composable
internal fun CloneWindow(app: App) {
    var raw by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var parent by remember { mutableStateOf<Path?>(null) }
    var job by remember { mutableStateOf<Cancel?>(null) }
    var problem by remember { mutableStateOf("") }
    val url = GitEndpoint.parse(raw)
    val busy = job != null
    val close = {
        job?.cancel()
        app.cloneShown = false
    }
    DisposableEffect(Unit) {
        onDispose {
            job?.cancel()
            job = null
        }
    }
    Overlay(close) {
        Sheet(Modifier.padding(24.dp).width(610.dp).silentClick()) {
            Column(
                Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AgentBadge("Git", Suit.SCOUT.classic, if (busy) Pose.WORK else Pose.REST)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label(
                            tr("Clone repository", "Клонировать репозиторий"),
                            size = 17.sp,
                            weight = FontWeight.SemiBold,
                        )
                        Note(
                            tr(
                                "Use a trusted SSH or HTTPS address. Sign in through system Git.",
                                "Используйте доверенный адрес SSH или HTTPS. Вход через системный Git.",
                            )
                        )
                    }
                }
                val dest = parent
                if (!busy) {
                    Field(
                        raw,
                        {
                            raw = it.trim()
                            folder = GitEndpoint.parse(raw)?.repository.orEmpty()
                            problem = ""
                        },
                        Modifier.fillMaxWidth(),
                        hint =
                            tr("Address without a password or token", "Адрес без пароля или токена"),
                    )
                    if (url == null && raw.isNotEmpty())
                        Label(
                            tr(
                                "Check the address and remove credentials.",
                                "Проверьте адрес и уберите учётные данные.",
                            ),
                            color = c.warn,
                        )
                    Action(tr("Choose parent folder…", "Выбрать родительскую папку…")) {
                        FileDialogs(app.window).folder(dest ?: app.project?.base?.parent)?.let {
                            parent = it
                        }
                    }
                    Field(
                        folder,
                        { folder = it },
                        Modifier.fillMaxWidth(),
                        hint = tr("New folder", "Новая папка"),
                    )
                }
                if (dest != null && url != null)
                    Note(url.display + " → " + dest + dest.fileSystem.separator + folder)
                if (problem.isNotEmpty()) Label(problem, color = c.warn)
                WrapRow {
                    if (!busy && dest != null && url != null && folder.isNotBlank())
                        Action(tr("Clone and open", "Клонировать и открыть"), Look.MAIN) {
                            val cancel = Cancel()
                            job = cancel
                            val name = folder
                            problem = ""
                            app.background {
                                val result = runCatching {
                                    TaskTrees(app.services, cancel, true)
                                        .cloneProject(url.address, dest, name, true)
                                }
                                app.ui {
                                    if (job === cancel && app.cloneShown) {
                                        job = null
                                        result.fold({
                                            app.cloneShown = false
                                            app.openProject(it)
                                        }) {
                                            problem =
                                                (it as? PullProblem)?.message
                                                    ?: tr(
                                                        "Check Git, the folder and permissions.",
                                                        "Проверьте Git, папку и права доступа.",
                                                    )
                                        }
                                    }
                                }
                            }
                        }
                    Action(if (busy) tr("Stop", "Остановить") else tr("Cancel", "Отмена")) {
                        close()
                    }
                }
            }
        }
    }
}
