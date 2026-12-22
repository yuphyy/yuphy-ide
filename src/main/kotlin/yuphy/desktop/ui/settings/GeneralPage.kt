package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.state.App

@Composable
internal fun GeneralPage(app: App) {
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
        Pick(
            listOf("dark" to tr("Dark", "Тёмная"), "light" to tr("Light", "Светлая")),
            app.settings.theme,
        ) { t ->
            app.update { it.copy(theme = t) }
        }
    }
}
