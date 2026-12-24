package yuphy.desktop.ui.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.engine.document.Documents
import yuphy.engine.document.preview.PreviewPage

private class ShownPage(
    val number: Int,
    val count: Int,
    val image: ImageBitmap? = null,
    val sheet: PreviewPage.Grid? = null,
)

private fun shown(page: PreviewPage) =
    when (page) {
        is PreviewPage.Picture -> {
            val image = page.image()
            require(image.width.toDouble() / image.height in 0.05..20.0)
            ShownPage(page.number(), page.count(), image = image.toComposeImageBitmap())
        }
        is PreviewPage.Grid -> ShownPage(page.number(), page.count(), sheet = page)
    }

@Composable
internal fun ColumnScope.DocumentView(
    app: App,
    w: Workspace,
    tab: Tab.OpenFile,
    content: TabContent,
) {
    app.live()
    val preview = tab.preview
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Action(tr("Preview", "Просмотр"), if (preview) Look.SOFT else Look.QUIET, small = true) {
            w.editor.preview(tab, true)
        }
        Action(tr("Text", "Текст"), if (!preview) Look.SOFT else Look.QUIET, small = true) {
            w.editor.preview(tab, false)
        }
        Spacer(Modifier.weight(1f))
        val kind = Documents.extension(tab.title).uppercase()
        if (preview && kind != "PDF")
            Tip(
                tr(
                    "Simplified layout. Open externally to check the original.",
                    "Упрощённое оформление. Откройте отдельно, чтобы проверить оригинал.",
                )
            ) {
                Note("≈ $kind", Modifier.padding(end = 6.dp))
            }
        else Note(kind, Modifier.padding(end = 6.dp))
    }
    Divider()
    if (preview) key(content) { Preview(w, tab) } else TabText(app, w, tab)
}

@Composable
private fun ColumnScope.Preview(w: Workspace, tab: Tab.OpenFile) {
    var number by remember { mutableIntStateOf(tab.page) }
    var page by remember(number) { mutableStateOf<ShownPage?>(null) }
    var failed by remember(number) { mutableStateOf(false) }
    var zoom by remember { mutableIntStateOf(tab.zoom) }
    val scope = w.scope
    DisposableEffect(number) {
        var open = true
        val requested = number
        scope.background({ if (open) failed = true }) {
            val loaded = shown(scope.services.editorStorage.preview(tab.file, requested))
            scope.ui {
                // A newer read, tab or mode can have replaced this view.
                if (open) {
                    tab.page = loaded.number
                    page = loaded
                }
            }
        }
        onDispose { open = false }
    }
    val current = page
    if (current == null) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Note(
                if (failed)
                    tr(
                        "Preview unavailable. Try Text or open the original file.",
                        "Предпросмотр недоступен. Выберите «Текст» или откройте файл отдельно.",
                    )
                else tr("Preparing preview…", "Готовлю предпросмотр…")
            )
        }
        return
    }
    val label =
        when (Documents.extension(tab.title)) {
            "pptx",
            "pptm" -> tr("Slide", "Слайд")
            "xlsx",
            "xlsm" -> tr("Sheet", "Лист")
            else -> tr("Page", "Страница")
        }
    val position = "$label ${current.number} / ${current.count}"
    key(current) {
        current.image?.let { PageImage(it, position, zoom) }
        current.sheet?.let { SheetView(it, zoom) }
    }
    Divider()
    PageControls(position, current, zoom, { number = it }) {
        zoom = it
        tab.zoom = it
    }
}

private const val MIN_ZOOM = 50
private const val MAX_ZOOM = 300
private const val ZOOM_STEP = 25

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageControls(
    position: String,
    page: ShownPage,
    zoom: Int,
    go: (Int) -> Unit,
    scale: (Int) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icons.left, tr("Previous", "Назад"), enabled = page.number > 1) {
                go(page.number - 1)
            }
            Label(position, Modifier.padding(horizontal = 5.dp))
            IconButton(Icons.right, tr("Next", "Дальше"), enabled = page.number < page.count) {
                go(page.number + 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icons.zoomOut, tr("Zoom out", "Уменьшить"), enabled = zoom > MIN_ZOOM) {
                scale(zoom - ZOOM_STEP)
            }
            Tip(tr("Reset zoom", "Сбросить масштаб")) {
                Action("$zoom%", Look.QUIET, small = true) { scale(100) }
            }
            IconButton(Icons.zoomIn, tr("Zoom in", "Увеличить"), enabled = zoom < MAX_ZOOM) {
                scale(zoom + ZOOM_STEP)
            }
        }
    }
}

@Composable
private fun ColumnScope.PageImage(page: ImageBitmap, position: String, zoom: Int) {
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(c.bg)) {
        val width = (maxWidth - 36.dp).coerceAtLeast(1.dp) * (zoom / 100f)
        Box(
            Modifier.fillMaxSize()
                .verticalScroll(vertical)
                .horizontalScroll(horizontal)
                .padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                page,
                position,
                Modifier.width(width).aspectRatio(page.width.toFloat() / page.height).shadow(6.dp),
            )
        }
        Scroller(vertical)
        HorizontalScroller(horizontal)
    }
}
