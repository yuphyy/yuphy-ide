package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.AUTHOR
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.VERSION
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Product

@Composable
internal fun AboutPage(app: App) {
    Icons.logo.Draw(c.accent, 40.dp)
    Label("${Product.NAME} $VERSION", size = 18.sp, weight = FontWeight.SemiBold)
    Label(
        tr(
            "Made by people for people. Free, without ads and accounts. Requests go only to the provider you have chosen, and to your bb server if you have connected one.",
            "Продукт от людей для людей. Бесплатно, без рекламы и регистрации. Запросы уходят только к провайдеру, которого выбрали вы, и на ваш сервер bb, если вы его подключили.",
        ),
        color = c.mute,
    )
    Label("powered by $AUTHOR", color = c.mute)
    Label(
        tr(
            "Free software under the GNU GPL 3 license, without a warranty. You may use, study, change and share it.",
            "Свободная программа под лицензией GNU GPL 3, без гарантий. Её можно использовать, изучать, менять и передавать другим.",
        ),
        color = c.mute,
    )
    WrapRow {
        Action(tr("Feedback", "Обратная связь"), Look.MAIN) { app.feedbackShown = true }
        Action(tr("Source code on GitHub", "Исходный код на GitHub")) {
            app.browse(Product.SOURCES)
        }
    }
    Item(tr("Chats, skills and settings are here", "Чаты, навыки и настройки лежат здесь")) {
        SelectionContainer { Label(app.services.home.toString(), color = c.mute) }
    }
    Action(tr("Open the folder", "Открыть папку")) {
        app.services.system.open(app.services.home)?.let(app::flash)
    }
}
