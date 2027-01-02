// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.CodingProfile
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

@Composable
internal fun ProfilePane(
    app: App,
    root: Path?,
    assigned: ProfileFile?,
    bind: ((ProfileFile?) -> Unit)? = null,
) {
    var opened by remember(root) { mutableStateOf(false) }
    WrapRow {
        Action(
            assigned?.key?.label() ?: tr("Agent profiles · Markdown", "Профили агентов · Markdown"),
            Look.SOFT,
            small = true,
        ) {
            opened = !opened
        }
        if (assigned != null && bind != null)
            Action(tr("Use manual settings", "Вернуть ручные настройки"), small = true) {
                bind(null)
                opened = false
            }
    }
    if (opened) key(root) { ProfileForm(app, root, assigned, bind) }
}

@Composable
private fun ProfileForm(
    app: App,
    root: Path?,
    assigned: ProfileFile?,
    bind: ((ProfileFile?) -> Unit)?,
) {
    val files = remember { AgentProfiles(app.services, root) }
    var keys by remember { mutableStateOf(listOf<ProfileKey>()) }
    var id by remember { mutableStateOf("") }
    var local by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf<ProfileFile?>(null) }
    var saved by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Cancel?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    fun reset() {
        verified = null
        note = ""
        saved = false
        revision++
    }
    fun <T> load(work: (Cancel) -> T, show: (T) -> Unit) {
        if (pending != null) return
        val token = Cancel()
        pending = token
        val mark = revision
        note = ""
        app.background {
            val result = runCatching { work(token) }
            app.ui {
                if (pending === token) {
                    pending = null
                    if (!token.isCancelled && mark == revision)
                        result.onSuccess(show).onFailure {
                            note =
                                if (it is IllegalStateException) Secrecy.mask(it.message.orEmpty())
                                else
                                    tr(
                                        "Check the file, permissions and size (64 KiB).",
                                        "Проверьте файл, права и размер (64 КиБ).",
                                    )
                        }
                }
            }
        }
    }
    fun display(value: ProfileFile) {
        id = value.key.id
        local = value.key.project
        text = value.text.removePrefix("\uFEFF")
        verified = value
        saved = true
    }
    fun open(key: ProfileKey) {
        reset()
        load({ files.load(key, it) }) { display(it) }
    }
    DisposableEffect(Unit) {
        load(files::list) { keys = it }
        onDispose { pending?.cancel() }
    }
    val free = pending == null
    Card(c.line) {
        Note(
            tr(
                "Local inspection only. Assign a version for one plan in Execution.",
                "Локальная проверка. Версию для одного плана можно назначить во вкладке «Исполнение».",
            )
        )
        WrapRow {
            if (keys.isNotEmpty() && free)
                Dropdown(
                    tr("Open profile", "Открыть профиль"),
                    { keys.map { key -> Choice(key.label()) { open(key) } } },
                )
            Action(tr("Refresh", "Обновить"), enabled = free, small = true) {
                load(files::list) { keys = it }
            }
            Action(tr("New", "Создать"), enabled = free, small = true) {
                reset()
                id = "api-finder"
                text =
                    tr(
                        "# API finder\nFind the definition and callers. Cite the file, line and signature.",
                        "# Поиск API\nНайди определение и вызовы. Укажи файл, строку и сигнатуру.",
                    )
                local = false
            }
            Action(tr("Import copy…", "Импорт копии…"), enabled = free, small = true) {
                FileDialogs(app.window).files("Markdown", ".md").firstOrNull()?.let { path ->
                    reset()
                    load({ files.importCopy(path, it) }) {
                        id = it.first
                        text = it.second.removePrefix("\uFEFF")
                        local = false
                    }
                }
            }
        }
        if (!free) Note(tr("Checking…", "Проверка…"))
        if (id.isNotBlank() || text.isNotEmpty()) {
            WrapRow {
                Field(
                    id,
                    {
                        reset()
                        id = it.take(64)
                    },
                    Modifier.width(164.dp),
                    hint = "ID",
                )
                if (root != null)
                    Tick(
                        local,
                        tr("Project · may be tracked by Git", "В проекте · может попасть в Git"),
                    ) {
                        reset()
                        local = it
                    }
            }
            Note(
                if (local) ".yuphy/agents/$id.md" else tr("Personal", "Личный") + " · agents/$id.md"
            )
            Field(
                text,
                {
                    reset()
                    text = it.take(CodingProfile.LIMIT + 1)
                },
                Modifier.fillMaxWidth(),
                lines = 6,
                code = true,
            )
            val key = ProfileKey(local, id)
            val content = text
            WrapRow {
                Action(tr("Check", "Проверить"), enabled = free, small = true) {
                    if (saved) open(key)
                    else {
                        reset()
                        load({ files.validate(key, content) }) { verified = it }
                    }
                }
                Action(
                    tr("Save new copy", "Сохранить новую копию"),
                    enabled = free && !saved,
                    small = true,
                ) {
                    load({ files.saveCopy(key, content, it) }) {
                        display(it)
                        keys = (keys + it.key).distinct()
                    }
                }
                if (saved)
                    Action(tr("Reload file", "Перечитать файл"), enabled = free, small = true) {
                        open(key)
                    }
            }
            verified?.let { value ->
                val p = value.profile
                Label(
                    p.name + " · " + p.role + " · " + p.model + " · " + value.version.take(10),
                    color = c.accent,
                )
                if (p.purpose.isNotBlank()) Note(p.purpose)
                Note(
                    p.control.title() +
                        " · " +
                        tr("Tools", "Инструменты") +
                        " " +
                        p.tools.joinToString().ifEmpty { "—" } +
                        " · " +
                        tr("Skills", "Навыки") +
                        " " +
                        p.skills.joinToString().ifEmpty { "—" }
                )
                Note("edit · " + if (p.edit) "ask" else "deny")
                Note(
                    "terminal · " +
                        (if (p.terminal) "ask" else "deny") +
                        " · temperature " +
                        (p.temperature ?: "—") +
                        " · maxSteps " +
                        (p.maxSteps ?: "—")
                )
                if (assigned != null && assigned != value) {
                    Note(
                        tr("Assigned version", "Назначенная версия") +
                            " · " +
                            assigned.version.take(10),
                        color = c.warn,
                    )
                    Field(assigned.text, {}, Modifier.fillMaxWidth(), lines = 4, code = true)
                }
                if (saved && bind != null) {
                    if (p.role == "review")
                        Note(
                            tr(
                                "Reviewer only. Cannot run as worker.",
                                "Только для ревью. Нельзя назначить исполнителем.",
                            )
                        )
                    else
                        Action(
                            tr("Confirm version for preview", "Подтвердить версию для плана"),
                            Look.SOFT,
                            enabled = free,
                        ) {
                            load({ files.load(value.key, it) }) { current ->
                                if (value == current) bind(value)
                                else {
                                    display(current)
                                    note =
                                        tr(
                                            "File changed. Check again.",
                                            "Файл изменён. Проверьте заново.",
                                        )
                                }
                            }
                        }
                }
            }
        }
        if (note.isNotBlank()) Note(note, color = c.warn)
    }
}
