package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c

internal fun titleOf(k: BranchKind): String =
    when (k) {
        BranchKind.FEATURE -> tr("Feature", "Функция")
        BranchKind.BUGFIX -> tr("Fix", "Исправление")
        BranchKind.RELEASE -> tr("Release", "Релиз")
        BranchKind.HOTFIX -> tr("Hotfix", "Хотфикс")
    }

internal fun purposeOf(k: BranchKind, base: String): String =
    when (k) {
        BranchKind.FEATURE -> tr("something new, from $base", "что-то новое, от $base")
        BranchKind.BUGFIX ->
            tr(
                "a mistake that is not in use yet, from $base",
                "ошибка, которая ещё не в работе, от $base",
            )
        BranchKind.RELEASE -> tr("prepares a version, from $base", "готовит версию, от $base")
        BranchKind.HOTFIX ->
            tr(
                "an urgent correction of what is in use, from $base",
                "срочная правка того, что уже в работе, от $base",
            )
    }

internal fun Palette.colorOfBranch(x: BranchRole): Color =
    when (x) {
        BranchRole.MAIN -> accent
        BranchRole.DEVELOP -> ok
        BranchRole.FEATURE -> keyword
        BranchRole.RELEASE -> warn
        BranchRole.HOTFIX -> bad
        BranchRole.OTHER -> mute
    }

/** What the upper part of the tab is busy with. */
internal sealed class FlowForm {
    data object Way : FlowForm()

    class Begin(val kind: BranchKind) : FlowForm()

    data object Enable : FlowForm()
}

/** Branches as a picture, and the way of a change through them step by step. */
@Composable
fun ColumnScope.GitFlowTab(app: App, w: Workspace) {
    app.live()
    val f = w.gitFlow
    val b = w.branches
    val s = f.state
    if (s == null)
        return Label(
            f.trouble ?: tr("Looking…", "Смотрю…"),
            Modifier.padding(14.dp),
            color = if (f.trouble == null) c.mute else c.bad,
        )
    var top by remember { mutableStateOf<FlowForm>(FlowForm.Way) }
    /** The form closes by itself when its work has succeeded. */
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(leaving, b.doing) {
        if (!leaving || b.doing != null) return@LaunchedEffect
        leaving = false
        if (b.problem == null) top = FlowForm.Way
    }
    val ask = b.question
    val now = top
    Column(Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, top = 8.dp, bottom = 9.dp)) {
        when {
            ask != null -> BranchQuestionForm(w, ask) {}
            now is FlowForm.Begin ->
                BeginForm(app, w, s, now.kind, { top = FlowForm.Way }) { name ->
                    leaving = true
                    f.begin(now.kind, name)
                }
            now is FlowForm.Enable ->
                EnableForm(s, b.doing == null, { top = FlowForm.Way }) { name ->
                    leaving = true
                    f.enable(name)
                }
            else -> FlowActions(app, w, s) { top = it }
        }
        BranchReport(app, w)
        f.trouble?.let { Label(it, Modifier.padding(5.dp), color = c.bad, size = 12.sp) }
    }
    Divider()
    if (s.rows.isEmpty())
        return Note(
            tr(
                "There are no commits yet. The picture will appear after the first one.",
                "Коммитов ещё нет. Схема появится после первого.",
            ),
            Modifier.padding(14.dp),
        )
    Legend(s)
    CommitHistory(app, w, s)
}
