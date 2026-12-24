// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchNames
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.git.GitStyle

// ----------------------------------------------------------------- beginning --

@Composable
internal fun BeginForm(
    app: App,
    w: Workspace,
    s: GitFlowState,
    k: BranchKind,
    back: () -> Unit,
    go: (String) -> Unit,
) {
    app.live()
    val free = w.branches.doing == null
    val style =
        remember(w, app.settings) {
            runCatching { GitStyle.of(app.settings.gitStyle(), w.base) }
                .getOrDefault(GitStyle.DEFAULT)
        }
    var text by remember {
        mutableStateOf(
            if (k == BranchKind.RELEASE) s.next else if (k == BranchKind.HOTFIX) s.patch else ""
        )
    }
    val name = w.gitFlow.name(k, text, style)
    NameForm(
        titleOf(k) + tr(" from ", " от ") + s.scheme.base(k),
        text,
        { text = it },
        when (k) {
            BranchKind.RELEASE -> tr("Version, for example 1.4.0", "Версия, например 1.4.0")
            BranchKind.HOTFIX -> tr("Version or what is corrected", "Версия или что исправляем")
            else ->
                if ("{task}" in style.branch() && "{slug}" !in style.branch()) "TASK-123"
                else if ("{task}" in style.branch())
                    tr("TASK-123 what it is for", "TASK-123 для чего она")
                else tr("What it is for", "Для чего она")
        },
        tr("Begin", "Начать"),
        free && name.isNotEmpty(),
        back,
        { go(name) },
    ) {
        if (name.isNotEmpty()) Note(tr("The branch: ", "Ветка: ") + name)
        if (
            k != BranchKind.RELEASE &&
                k != BranchKind.HOTFIX &&
                BranchNames.lacksTask(
                    text.trim().removePrefix(s.scheme.prefixes.getValue(k)),
                    style,
                )
        )
            Note(
                tr(
                    "Enter a task ID that matches your team’s pattern.",
                    "Укажите номер задачи по шаблону команды.",
                ),
                color = c.warn,
            )
        else if (text.isNotBlank() && name.isEmpty())
            Note(
                tr(
                    "Enter a branch name with letters or digits.",
                    "Укажите имя ветки с буквами или цифрами.",
                ),
                color = c.warn,
            )
        if (k == BranchKind.HOTFIX && s.release.isNotEmpty())
            Note(
                tr(
                    "${s.release} is being prepared, so the correction will go there too.",
                    "Готовится ${s.release}, поэтому правка попадёт и туда.",
                )
            )
    }
}

@Composable
internal fun EnableForm(s: GitFlowState, free: Boolean, back: () -> Unit, go: (String) -> Unit) {
    var text by remember { mutableStateOf("develop") }
    NameForm(
        tr("Turn Git Flow on", "Включить Git Flow"),
        text,
        { text = it.trim() },
        "develop",
        tr("Create the branch", "Создать ветку"),
        free && text.isNotBlank(),
        back,
        { go(text) },
    ) {
        Note(
            tr(
                "${s.scheme.main} keeps only ready versions, and the work goes in this branch. It is made from ${s.scheme.main} on this computer and stays here until you push it. Agree on it with your team.",
                "В ${s.scheme.main} остаются только готовые версии, а работа идёт в этой ветке. Она создаётся от ${s.scheme.main} на этом компьютере и останется здесь, пока вы её не отправите. Договоритесь об этом с командой.",
            )
        )
    }
}

@Composable
private fun NameForm(
    title: String,
    text: String,
    change: (String) -> Unit,
    hint: String,
    action: String,
    ready: Boolean,
    back: () -> Unit,
    go: () -> Unit,
    notes: @Composable () -> Unit,
) {
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { keyboard.requestFocus() } }
    Column(Modifier.padding(horizontal = 5.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(title, size = 14.sp, weight = FontWeight.SemiBold)
        Field(
            text,
            change,
            Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent { e ->
                if (
                    e.type != KeyEventType.KeyDown || e.key != Key.Enter && e.key != Key.NumPadEnter
                )
                    return@onPreviewKeyEvent false
                if (ready) go()
                true
            },
            hint,
        )
        notes()
        WrapRow {
            Action(action, Look.MAIN, enabled = ready) { go() }
            Action(tr("Back", "Назад"), Look.QUIET) { back() }
        }
    }
}
