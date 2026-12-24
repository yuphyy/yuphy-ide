// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c

// ----------------------------------------------------------------- finishing --

/** What will happen when a branch is finished, and the two ways to do it. */
@Composable
internal fun FinishForm(w: Workspace, ask: BranchQuestion.Finish, leave: () -> Unit) {
    val p = c
    val plan = ask.plan
    val f = w.gitFlow
    var tag by remember(ask) { mutableStateOf(plan.tag) }
    var note by remember(ask) { mutableStateOf(plan.note) }
    var delete by remember(ask) { mutableStateOf(plan.delete) }
    fun made() = plan.copy(tag = tag.trim(), note = note.trim(), delete = delete)
    val main = plan.into.first()
    Label(
        tr("Finish ${plan.branch}?", "Завершить ${plan.branch}?"),
        size = 14.sp,
        weight = FontWeight.SemiBold,
    )
    val steps = buildList {
        plan.into.forEachIndexed { i, t ->
            add(
                tr("Merge into $t", "Влить в $t") +
                    if (i == 0 && ask.commits > 0)
                        " (" +
                            count(
                                ask.commits,
                                "commit",
                                "commits",
                                "коммит",
                                "коммита",
                                "коммитов",
                            ) +
                            ")"
                    else ""
            )
            if (i == 0 && tag.isNotBlank()) add(tr("Put the tag ", "Поставить метку ") + tag.trim())
        }
        if (delete)
            add(
                tr(
                    "Delete ${plan.branch} on this computer",
                    "Удалить ${plan.branch} на этом компьютере",
                )
            )
    }
    Column(
        Modifier.fillMaxWidth()
            .background(p.raise, round(9))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        steps.forEachIndexed { i, x -> Label("${i + 1}. $x", lines = 1) }
    }
    if (plan.tag.isNotEmpty())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(
                tag,
                { tag = it.replace(Regex("\\s"), "") },
                Modifier.width(130.dp),
                tr("no tag", "без метки"),
                code = true,
            )
            Field(
                note,
                { note = it },
                Modifier.weight(1f),
                tr("Words of the tag", "Описание метки"),
            )
        }
    Tick(delete, tr("Delete the branch after the merge", "Удалить ветку после слияния")) {
        delete = it
    }
    Note(
        tr(
            "The merge is made on this computer. Nothing goes to the server until you agree to it afterwards.",
            "Слияние делается на этом компьютере. На сервер ничего не уйдёт, пока вы потом не согласитесь.",
        ) +
            if (!ask.request) ""
            else
                tr(
                    " If your team merges only after a review, choose a pull request: the branch will be pushed, and the page of the server will open.",
                    " Если у вас вливают только после ревью, выберите pull request: ветка уйдёт на сервер, и откроется его страница.",
                )
    )
    WrapRow {
        Action(tr("Merge into $main", "Влить в $main"), Look.MAIN) {
            leave()
            f.finish.carryOut(made())
        }
        if (ask.request)
            Action(tr("Pull request into $main", "Pull request в $main")) {
                leave()
                f.finish.request(made())
            }
        Action(tr("Back", "Назад"), Look.QUIET) { w.branches.forget() }
    }
}

/** The branch is finished here; the server does not know it yet. */
@Composable
internal fun SendForm(w: Workspace, ask: BranchQuestion.Send, leave: () -> Unit) {
    val all = ask.branches + listOf(ask.tag).filter { it.isNotEmpty() }
    Label(
        tr("Done here. Push it to ${ask.server}?", "Здесь готово. Отправить в ${ask.server}?"),
        size = 14.sp,
        weight = FontWeight.SemiBold,
    )
    Label(
        tr("These go to the server: ", "На сервер уйдут: ") + all.joinToString(", "),
        color = c.mute,
    )
    WrapRow {
        Action(tr("Push", "Отправить"), Look.MAIN) {
            leave()
            w.gitFlow.finish.send(ask, false)
        }
        if (ask.gone.isNotEmpty())
            Action(tr("Push and delete ${ask.gone} there", "Отправить и удалить там ${ask.gone}")) {
                leave()
                w.gitFlow.finish.send(ask, true)
            }
        Action(tr("Later", "Позже"), Look.QUIET) { w.branches.forget() }
    }
}
