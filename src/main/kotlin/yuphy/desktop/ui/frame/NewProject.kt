// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.nio.file.Path
import yuphy.desktop.application.editor.ProjectEntry
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.c

@Composable
internal fun NewProject(app: App) {
    var parent by remember { mutableStateOf<Path?>(null) }
    var name by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    fun close() {
        if (!saving) app.newProjectShown = false
    }
    fun create() {
        val dir = parent ?: return
        val folder = name
        if (saving || folder.isBlank()) return
        saving = true
        app.background {
            val result = runCatching {
                require(
                    !dir.toRealPath().startsWith(app.services.taskRoot.toAbsolutePath().normalize())
                ) {
                    tr(
                        "Choose a folder outside task worktrees.",
                        "Выберите папку вне рабочих деревьев задач.",
                    )
                }
                ProjectEntry(dir, true).apply(dir, folder)
            }
            app.ui {
                saving = false
                result
                    .onFailure { error = it.message }
                    .onSuccess {
                        close()
                        app.openProject(it)
                        app.side = Side.FILES
                    }
            }
        }
    }
    Overlay(::close) {
        Sheet(
            Modifier.padding(24.dp).width(510.dp).silentClick().onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    close()
                    true
                } else false
            }
        ) {
            Column(
                Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AgentBadge("Code", Suit.SCOUT.classic, if (saving) Pose.WORK else Pose.REST)
                    Column {
                        Label(
                            tr("Create project", "Создать проект"),
                            size = 17.sp,
                            weight = FontWeight.SemiBold,
                        )
                        Note(
                            tr(
                                "Start with an empty folder on this computer.",
                                "Начните с пустой папки на этом компьютере.",
                            )
                        )
                    }
                }
                Field(
                    name,
                    {
                        if (!saving) {
                            name = it
                            error = null
                        }
                    },
                    Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                        if (
                            it.key == Key.Enter && it.type == KeyEventType.KeyDown && parent != null
                        ) {
                            create()
                            true
                        } else false
                    },
                    hint = tr("Project name", "Название проекта"),
                )
                Action(
                    tr("Choose parent folder…", "Выбрать родительскую папку…"),
                    enabled = !saving,
                ) {
                    FileDialogs(app.window)
                        .folder(
                            parent ?: app.project?.base?.parent,
                            tr("Where to create the project", "Где создать проект"),
                        )
                        ?.let {
                            parent = it
                            error = null
                            focus.requestFocus()
                        }
                }
                parent?.let { Note(it.toString() + it.fileSystem.separator + name) }
                error?.let { Note(it, color = c.warn) }
                WrapRow {
                    Action(
                        tr("Create and open", "Создать и открыть"),
                        Look.MAIN,
                        enabled = parent != null && name.isNotBlank() && !saving,
                        onClick = ::create,
                    )
                    Action(tr("Cancel", "Отмена"), Look.QUIET, enabled = !saving, onClick = ::close)
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
