// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.settings.InstalledSkills
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.c

@Composable
internal fun SkillsPage(app: App, s: Settings, change: (Settings) -> Unit) {
    val skills = remember { InstalledSkills(app.services.skillsDir()) }
    var list by remember { mutableStateOf(skills.list()) }
    var verdict by remember { mutableStateOf<Verdict?>(null) }
    Label(
        tr(
            "A skill is a folder with SKILL.md: instructions the agent opens when they fit the task. Add ZIP archives; one archive may hold many skills.",
            "Навык – это папка с SKILL.md: указания, которые агент открывает, когда они подходят к задаче. Добавляйте ZIP-архивы, в одном может быть много навыков.",
        ),
        color = c.mute,
    )
    Action(tr("Add from a ZIP", "Добавить из ZIP"), Look.SOFT) {
        val zips =
            FileDialogs(app.window).files(tr("Choose ZIP archives", "Выберите ZIP-архивы"), ".zip")
        if (zips.isNotEmpty())
            app.background {
                val added = skills.add(zips)
                app.ui {
                    list = skills.list()
                    verdict = Verdict(added.text, added.good)
                }
            }
    }
    Said(verdict)
    for (k in list) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Tick(k.name() !in s.disabledSkills, null) { on ->
            change(
                s.copy(
                    disabledSkills =
                        if (on) s.disabledSkills - k.name() else s.disabledSkills + k.name()
                )
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Label(k.name(), weight = FontWeight.Medium)
            Label(k.description(), color = c.mute, size = 12.sp, lines = 3)
        }
        Action(tr("Remove", "Удалить"), Look.QUIET, small = true) {
            skills.remove(k.name())?.let { verdict = Verdict(it, false) }
            list = skills.list()
        }
    }
}
