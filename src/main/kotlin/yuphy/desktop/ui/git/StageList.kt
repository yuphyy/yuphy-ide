// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/** A step of a branch on its way to the others. */
internal class Stage(
    val name: String,
    val note: String,
    val done: Boolean,
    val action: String?,
    val go: () -> Unit,
)

/** Branch → commits → server → base: where the work is now, and the next thing to do. */
internal fun stagesOf(app: App, w: Workspace, s: GitFlowState, base: String): List<Stage> {
    val g = w.commits.tree
    val dirty = g?.changes?.size ?: 0
    val own = s.own ?: 0
    val late = s.late ?: 0
    val sent = g != null && g.upstream.endsWith("/" + s.branch) && g.ahead == 0
    return listOf(
        Stage(
            tr("Branch", "Ветка"),
            if (late > 0) tr("$late behind", "отстаёт на $late") else tr("fresh", "свежая"),
            late == 0,
            if (late > 0) tr("Take", "Подтянуть") + " ↓$late" else null,
        ) {
            w.gitFlow.catchUp()
        },
        Stage(
            tr("Commits", "Коммиты"),
            if (dirty > 0)
                count(dirty, "file waits", "files wait", "файл ждёт", "файла ждут", "файлов ждут")
            else if (own == 0) tr("none yet", "пока нет")
            else count(own, "commit", "commits", "коммит", "коммита", "коммитов"),
            own > 0 && dirty == 0,
            if (dirty > 0) tr("Commit", "Коммит") else null,
        ) {
            app.side = Side.COMMIT
        },
        Stage(
            tr("Server", "Сервер"),
            if (own == 0) tr("nothing to push", "отправлять нечего")
            else if (sent) tr("pushed", "отправлено") else tr("not pushed", "не отправлено"),
            sent && own > 0,
            if (own > 0 && !sent) tr("Push", "Отправить") else null,
        ) {
            w.branches.sync.push()
        },
        Stage(
            tr("To $base", "В $base"),
            if (own == 0) tr("after commits", "после коммитов")
            else tr("ready to join", "можно вливать"),
            false,
            if (own > 0) tr("Finish", "Завершить") else null,
        ) {
            w.gitFlow.finish.prepare()
        },
    )
}

@Composable
internal fun StageList(stages: List<Stage>, free: Boolean) {
    val next = stages.indexOfFirst { !it.done }
    Row(Modifier.fillMaxWidth()) {
        stages.forEachIndexed { i, x ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                StageMark(x, i, i == next, last = i == stages.size - 1)
                Spacer(Modifier.height(4.dp))
                Label(
                    x.name,
                    weight = if (i == next) FontWeight.SemiBold else FontWeight.Normal,
                    size = 12.5.sp,
                    lines = 1,
                )
                Label(x.note, color = c.mute, size = 11.5.sp, lines = 1)
                if (x.action != null) {
                    Spacer(Modifier.height(5.dp))
                    Action(
                        x.action,
                        if (i == next) Look.SOFT else Look.OUTLINE,
                        small = true,
                        enabled = free,
                    ) {
                        x.go()
                    }
                }
            }
        }
    }
}

/** A circle on the line between the steps. */
@Composable
private fun StageMark(x: Stage, i: Int, next: Boolean, last: Boolean) {
    val p = c
    val color = if (x.done) p.ok else if (next) p.accent else p.line
    Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val y = size.height / 2
            val gap = 14.dp.toPx()
            if (i > 0)
                drawLine(p.line, Offset(0f, y), Offset(size.width / 2 - gap, y), 1.5.dp.toPx())
            if (!last)
                drawLine(
                    p.line,
                    Offset(size.width / 2 + gap, y),
                    Offset(size.width, y),
                    1.5.dp.toPx(),
                )
        }
        Box(
            Modifier.size(20.dp)
                .background(if (x.done) color else color.copy(alpha = 0.14f), round(10))
                .border(1.5.dp, color, round(10)),
            contentAlignment = Alignment.Center,
        ) {
            if (x.done) Icons.check.Draw(p.on, 12.dp)
            else
                Label(
                    "${i + 1}",
                    color = if (next) p.accent else p.mute,
                    size = 11.sp,
                    weight = FontWeight.SemiBold,
                )
        }
    }
}
