// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.chat.accessHint
import yuphy.desktop.ui.chat.accessName
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Access

@Composable
internal fun AgentPage(s: Settings, change: (Settings) -> Unit) {
    val now by rememberUpdatedState(s)
    Item(
        tr("What the agent may do", "Что можно агенту"),
        tr(
            "Choose a different level under Access in each chat. Ordinary chats never run local commands.",
            "В каждом чате уровень можно изменить в меню «Доступ». Обычный чат не запускает команды на компьютере.",
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (a in Access.entries) Row(
                Modifier.fillMaxWidth()
                    .press(
                        round(8),
                        if (s.access == a.id()) c.soft else Color.Transparent,
                        if (s.access == a.id()) c.soft else c.raise,
                    ) {
                        change(s.copy(access = a.id()))
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Label(
                    accessName(a),
                    Modifier.width(190.dp),
                    color = if (s.access == a.id()) c.accent else c.ink,
                )
                Note(accessHint(a))
            }
        }
    }
    Tick(s.web, tr("May open web pages", "Может открывать веб-страницы")) {
        change(s.copy(web = it))
    }
    Tick(
        s.memory,
        tr(
            "Proposes what to remember about the project in AGENTS.md; you decide",
            "Предлагает, что запомнить о проекте в AGENTS.md, решаете вы",
        ),
    ) {
        change(s.copy(memory = it))
    }
    Tick(
        s.autoSkills,
        tr(
            "Opens the skill that fits the files by itself",
            "Сам подключает навык, который подходит к файлам",
        ),
    ) {
        change(s.copy(autoSkills = it))
    }
    Item(
        tr("Steps for one request", "Шагов на один запрос"),
        tr(
            "After so many the agent stops and asks whether to go on.",
            "После стольких шагов агент остановится и спросит, продолжать ли.",
        ),
    ) {
        NumberField(s.maxSteps, "100") { change(now.copy(maxSteps = it)) }
    }
    Item(
        tr("Instructions for every chat", "Указания для каждого чата"),
        tr(
            "Rules of a project are better kept in its AGENTS.md.",
            "Правила проекта лучше держать в его AGENTS.md.",
        ),
    ) {
        Field(
            s.extraPrompt,
            { change(s.copy(extraPrompt = it)) },
            Modifier.fillMaxWidth(),
            lines = 7,
        )
    }
}
