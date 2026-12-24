// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.Branches
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c

/**
 * Something only the user can decide. @param leave the window may close when the work has succeeded
 */
@Composable
internal fun BranchQuestionForm(w: Workspace, ask: BranchQuestion, leave: () -> Unit) =
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        when (ask) {
            is BranchQuestion.Stuck -> StuckForm(w.branches, ask, leave)
            is BranchQuestion.Diverged -> DivergedForm(w.branches, ask)
            is BranchQuestion.Push -> PushForm(w.branches, ask)
            is BranchQuestion.Delete -> DeleteForm(w.branches, ask)
            is BranchQuestion.Finish -> FinishForm(w, ask, leave)
            is BranchQuestion.Send -> SendForm(w, ask, leave)
            is BranchQuestion.Abort -> AbortForm(w.branches, ask)
        }
    }

@Composable
private fun Title(text: String) = Label(text, size = 14.sp, weight = FontWeight.SemiBold)

@Composable
private fun Back(branches: Branches) = Action(tr("Back", "Назад"), Look.QUIET) { branches.forget() }

/** Uncommitted changes are in the way. */
@Composable
private fun StuckForm(branches: Branches, ask: BranchQuestion.Stuck, leave: () -> Unit) {
    Title(
        tr(
            "Uncommitted changes do not let you go to ${ask.create ?: ask.target.short}",
            "Незакоммиченные правки мешают перейти в ${ask.create ?: ask.target.short}",
        )
    )
    Label(
        tr(
            "Take them along, or leave them here: they will wait on this branch, and you will return them with one button.",
            "Возьмите их с собой или оставьте здесь: они подождут в этой ветке, вернуть их можно одной кнопкой.",
        ),
        color = c.mute,
    )
    WrapRow {
        Action(tr("Take along", "Взять с собой"), Look.MAIN) {
            leave()
            branches.stuck(ask, true)
        }
        Action(tr("Leave here", "Оставить здесь")) {
            leave()
            branches.stuck(ask, false)
        }
        Back(branches)
    }
}

@Composable
private fun DivergedForm(branches: Branches, ask: BranchQuestion.Diverged) {
    Title(
        tr(
            "Both sides have new commits: yours ${ask.ahead}, the server's ${ask.behind}",
            "Новые коммиты есть и у вас, и на сервере: ваших ${ask.ahead}, серверных ${ask.behind}",
        )
    )
    Label(
        tr(
            "A merge joins them with one more commit. A rebase puts yours after the server's and rewrites them: do not choose it if others already work with your commits.",
            "Слияние соединит их ещё одним коммитом. Перенос (rebase) поставит ваши после серверных и перепишет их: не выбирайте его, если с вашими коммитами уже работают другие.",
        ),
        color = c.mute,
    )
    WrapRow {
        Action(tr("Merge", "Слить"), Look.MAIN) { branches.sync.diverged(ask, false) }
        Action(tr("Rebase mine", "Перенести мои")) { branches.sync.diverged(ask, true) }
        Back(branches)
    }
}

@Composable
private fun PushForm(branches: Branches, ask: BranchQuestion.Push) {
    val place = "${ask.server}/${ask.branch}"
    Title(
        if (ask.total == 0) tr("A new branch $place", "Новая ветка $place")
        else
            count(
                ask.total,
                "commit goes",
                "commits go",
                "коммит уйдёт",
                "коммита уйдут",
                "коммитов уйдут",
            ) + tr(" to ", " в ") + place
    )
    if (ask.fresh && ask.total > 0)
        Label(
            tr(
                "There is no such branch on the server yet: it will be made.",
                "Такой ветки на сервере ещё нет: она появится.",
            ),
            color = c.mute,
        )
    if (ask.commits.isNotEmpty()) CommitNames(ask)
    WrapRow {
        Action(tr("Push", "Отправить"), Look.MAIN) { branches.sync.push(ask) }
        Back(branches)
    }
}

@Composable
private fun CommitNames(ask: BranchQuestion.Push) =
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(9))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (s in ask.commits) Label(s, lines = 1)
        if (ask.total > ask.commits.size)
            Note(
                tr(
                    "and ${ask.total - ask.commits.size} more",
                    "и ещё ${ask.total - ask.commits.size}",
                )
            )
    }

@Composable
private fun DeleteForm(branches: Branches, ask: BranchQuestion.Delete) {
    Title(tr("Delete ${ask.branch.name}?", "Удалить ветку ${ask.branch.name}?"))
    Label(
        if (ask.lost == 0)
            tr("All its commits are in other branches.", "Все её коммиты есть в других ветках.")
        else
            tr("No other branch has ", "Только в ней есть ") +
                count(
                    ask.lost,
                    "of its commits",
                    "of its commits",
                    "коммит",
                    "коммита",
                    "коммитов",
                ) +
                tr(
                    ". You can bring the branch back right after that, until you close the program.",
                    ". Вернуть ветку можно сразу после удаления, пока программа открыта.",
                ),
        color = if (ask.lost == 0) c.mute else c.warn,
    )
    if (ask.branch.upstream.isNotEmpty() && !ask.branch.gone)
        Note(tr("The branch stays on the server.", "На сервере ветка останется."))
    WrapRow {
        Action(tr("Delete", "Удалить"), Look.MAIN) { branches.delete(ask) }
        Back(branches)
    }
}

@Composable
private fun AbortForm(branches: Branches, ask: BranchQuestion.Abort) {
    Title(
        tr("Cancel it and return the branch to what it was?", "Отменить и вернуть ветку как было?")
    )
    Label(
        tr(
            "Everything you have already resolved will be lost.",
            "Всё, что вы уже успели разрешить, пропадёт.",
        ),
        color = c.mute,
    )
    WrapRow {
        Action(tr("Cancel it", "Отменить"), Look.MAIN) { branches.abort(ask) }
        Back(branches)
    }
}
