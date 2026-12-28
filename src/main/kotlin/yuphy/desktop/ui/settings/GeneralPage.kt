// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Appearance
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.colors

@Composable
internal fun GeneralPage(app: App, draft: SettingsDraft) {
    val current = Appearance.of(draft.settings.theme)
    Item(
        tr("Language", "Язык"),
        tr(
            "The agent answers in the language you write in.",
            "Агент отвечает на том языке, на котором вы пишете.",
        ),
    ) {
        Pick(listOf("en" to "English", "ru" to "Русский"), app.settings.language) { l ->
            app.update { it.copy(language = l) }
        }
    }
    Item(tr("Theme", "Тема")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (theme in Appearance.entries) {
                val selected = current == theme
                val shape = round(10)
                Column(
                    Modifier.weight(1f)
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) c.accent else c.line,
                            shape,
                        )
                        .press(shape, if (selected) c.soft else c.panel, c.raise) {
                            draft.settings = draft.settings.copy(theme = theme.id)
                        }
                        .padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    ThemePreview(theme.colors(draft.settings))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            theme.title,
                            Modifier.weight(1f),
                            color = if (selected) c.accent else c.ink,
                            lines = 1,
                        )
                        if (selected) Icons.check.Draw(c.accent, 14.dp)
                    }
                }
            }
        }
    }
    key(current) { CustomTheme(current, draft) }
    Tick(app.settings.animations, tr("Animate transitions", "Анимации переходов")) { enabled ->
        app.update { it.copy(animations = enabled) }
    }
}

@Composable
private fun ThemePreview(p: Palette) {
    Row(
        Modifier.fillMaxWidth().height(68.dp).background(p.bg, round(6)).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            Modifier.weight(0.3f).fillMaxHeight().background(p.panel, round(4)).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (color in listOf(p.accent, p.line, p.line)) Box(
                Modifier.fillMaxWidth().height(4.dp).background(color, round(2))
            )
        }
        Column(
            Modifier.weight(0.7f).fillMaxHeight().background(p.panel, round(4)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.fillMaxWidth(0.75f).height(4.dp).background(p.ink, round(2)))
            Box(Modifier.fillMaxWidth().height(3.dp).background(p.mute, round(2)))
            Box(Modifier.fillMaxWidth(0.52f).height(3.dp).background(p.mute, round(2)))
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.fillMaxWidth(0.46f)
                    .height(10.dp)
                    .align(Alignment.End)
                    .background(p.accent, round(3))
            )
        }
    }
}
