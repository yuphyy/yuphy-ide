// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.FinishPlan
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/**
 * What can be done with the branch now: finish a plan, begin a branch or bring this one to the
 * others.
 */
@Composable
internal fun FlowActions(app: App, w: Workspace, s: GitFlowState, go: (FlowForm) -> Unit) {
    app.live()
    val free = w.branches.doing == null && w.commits.doing == null
    val home = s.branch == s.scheme.main || s.branch == s.scheme.develop || s.branch.isEmpty()
    val base = s.scheme.base(s.kind ?: BranchKind.FEATURE)
    Column(Modifier.padding(horizontal = 5.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (w.commits.tree?.going == null) s.plan?.let { UnfinishedPlan(w.gitFlow, it, free) }
        CurrentBranch(w, s, if (home) "" else base, free, go)
        if (home) {
            BeginButtons(s, free, go)
            ServerButtons(w, free)
        } else StageList(stagesOf(app, w, s, base), free)
        if (!s.scheme.full && s.rows.isNotEmpty()) TurnOnGitFlow(s, free, go)
    }
}

@Composable
private fun UnfinishedPlan(f: GitFlow, plan: FinishPlan, free: Boolean) =
    Card(c.warn) {
        Label(
            tr("${plan.branch} is not finished yet", "${plan.branch} завершена не до конца"),
            weight = FontWeight.SemiBold,
        )
        Note(
            tr(
                "The program goes on from the place where it has stopped.",
                "Программа продолжит с того места, где остановилась.",
            )
        )
        WrapRow {
            Action(tr("Go on", "Продолжить"), Look.MAIN, small = true, enabled = free) {
                f.finish.goOn()
            }
            Action(tr("Leave it as it is", "Оставить как есть"), small = true, enabled = free) {
                f.finish.leave()
            }
        }
    }

private fun kindsOf(s: GitFlowState) =
    if (s.scheme.full) BranchKind.entries else listOf(BranchKind.FEATURE, BranchKind.BUGFIX)

/** @param base where the branch has begun; empty for one of the long branches */
@Composable
private fun CurrentBranch(
    w: Workspace,
    s: GitFlowState,
    base: String,
    free: Boolean,
    go: (FlowForm) -> Unit,
) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Label(
                s.branch.ifEmpty { tr("Not on a branch", "Не в ветке") },
                Modifier.weight(1f, false),
                size = 14.sp,
                weight = FontWeight.SemiBold,
                lines = 1,
            )
            if (base.isNotEmpty())
                Label(
                    tr("from $base", "от $base"),
                    Modifier.padding(start = 9.dp, end = 8.dp),
                    color = c.mute,
                    size = 12.sp,
                    lines = 1,
                )
        }
        if (base.isNotEmpty())
            Dropdown(
                tr("Begin another", "Начать другую"),
                {
                    kindsOf(s).map { k ->
                        Choice(titleOf(k), purposeOf(k, s.scheme.base(k))) { go(FlowForm.Begin(k)) }
                    }
                },
            )
        Action("Pull Requests", Look.SOFT, small = true) { w.showPulls() }
        IconButton(
            Icons.refresh,
            tr("Check the server", "Проверить сервер"),
            size = 28,
            enabled = free,
        ) {
            w.branches.sync.fetch()
        }
    }

@Composable
private fun BeginButtons(s: GitFlowState, free: Boolean, go: (FlowForm) -> Unit) {
    Note(tr("What do you begin?", "Что начинаем?"))
    WrapRow {
        for (k in kindsOf(s)) Tip(purposeOf(k, s.scheme.base(k))) {
            Action(
                titleOf(k),
                if (k == BranchKind.FEATURE) Look.SOFT else Look.OUTLINE,
                small = true,
                enabled = free && s.rows.isNotEmpty(),
            ) {
                go(FlowForm.Begin(k))
            }
        }
    }
}

/** Commits that wait on one of the sides. */
@Composable
private fun ServerButtons(w: Workspace, free: Boolean) {
    val g = w.commits.tree
    if (g != null && (g.behind > 0 || g.ahead > 0))
        WrapRow {
            if (g.behind > 0)
                Action(
                    tr("Update", "Обновить") + " ↓${g.behind}",
                    Look.SOFT,
                    small = true,
                    enabled = free,
                ) {
                    w.branches.sync.update()
                }
            if (g.ahead > 0)
                Action(
                    tr("Push", "Отправить") + " ↑${g.ahead}",
                    Look.SOFT,
                    small = true,
                    enabled = free,
                ) {
                    w.branches.sync.push()
                }
        }
}

@Composable
private fun TurnOnGitFlow(s: GitFlowState, free: Boolean, go: (FlowForm) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Note(
            tr(
                "There is no branch develop here, so everything begins from ${s.scheme.main} and returns there.",
                "Ветки develop здесь нет, поэтому всё начинается от ${s.scheme.main} и туда же возвращается.",
            ),
            Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Action(tr("Turn Git Flow on", "Включить Git Flow"), small = true, enabled = free) {
            go(FlowForm.Enable)
        }
    }
