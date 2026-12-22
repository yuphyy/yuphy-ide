package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Overlay
import yuphy.desktop.ui.kit.Sheet
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.kit.silentClick
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** One field for files, chats and commands of the program. */
@Composable
internal fun SearchWindow(app: App, w: Workspace) {
    val state = remember(w) { SearchState(app, w) }
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    LaunchedEffect(state, state.text) { state.find() }
    Overlay({ app.searchShown = false }) {
        Sheet(Modifier.padding(top = 70.dp).width(620.dp).silentClick()) {
            Field(
                state.text,
                { state.text = it },
                Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent(state::onKey),
                searchHint(app),
            )
            Spacer(Modifier.height(5.dp))
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                state.hits.forEachIndexed { i, hit ->
                    HitRow(hit, i == state.index) { state.go(hit) }
                }
                if (state.hits.isEmpty() && state.text.isNotBlank())
                    Note(tr("Nothing found.", "Ничего не нашлось."), Modifier.padding(10.dp))
            }
        }
    }
}

@Composable
private fun HitRow(hit: SearchHit, chosen: Boolean, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .press(round(7), if (chosen) c.soft else Color.Transparent, c.raise, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Label(hit.title, lines = 1)
        Spacer(Modifier.width(12.dp))
        Label(hit.note, Modifier.weight(1f), color = c.mute, size = 12.sp, lines = 1)
    }
