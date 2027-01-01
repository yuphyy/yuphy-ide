// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.DocumentViewMode
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.DocumentRows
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.DocumentView(
    app: App,
    w: Workspace,
    tab: Tab.OpenFile,
    content: TabContent,
    tabMenuHeight: Dp,
) {
    app.live()
    val office = DocumentRows.office(tab.title)
    val kind = Documents.extension(tab.title).uppercase()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(Modifier.weight(1f)) {
            @Composable
            fun choice(mode: DocumentViewMode, label: String) {
                Action(label, if (tab.view == mode) Look.SOFT else Look.QUIET, small = true) {
                    w.editor.preview(tab, mode)
                }
            }
            choice(DocumentViewMode.ORIGINAL, tr("Preview", "Просмотр"))
            if (office && DocumentRows.isDocument(tab.title))
                choice(DocumentViewMode.SIMPLIFIED, tr("Simplified", "Упрощённый"))
            if (DocumentRows.isDocument(tab.title))
                choice(DocumentViewMode.TEXT, tr("Text", "Текст"))
        }
        Note(
            if (tab.view == DocumentViewMode.SIMPLIFIED) "≈ $kind" else kind,
            Modifier.padding(end = 6.dp),
        )
    }
    Divider()
    // A jump can target a different page of the same open PDF. Recreate its page loader.
    key(content, tab.view, if (kind == "PDF" && tab.preview) tab.jump else 0) {
        when {
            !tab.preview -> TabText(app, w, tab)
            office && tab.view == DocumentViewMode.ORIGINAL -> Original(app, w, tab, tabMenuHeight)
            else -> Preview(w, tab)
        }
    }
}

@Composable
private fun ColumnScope.Original(app: App, w: Workspace, tab: Tab.OpenFile, tabMenuHeight: Dp) {
    var withWindow by remember { mutableStateOf(app.window != null) }
    var source by remember(withWindow) { mutableStateOf<OriginalPreview?>(null) }
    var failed by remember(withWindow) { mutableStateOf(false) }
    val scope = w.scope
    DisposableEffect(withWindow) {
        var open = true
        val desktop = withWindow
        scope.background({ if (open) failed = true }) {
            val loaded = scope.services.editorStorage.original(tab.file, desktop)
            scope.ui { if (open) source = loaded }
        }
        onDispose { open = false }
    }
    when (val current = source) {
        is OriginalPreview.Office -> {
            // A native child window can cover Compose popups. Resize the same preview session.
            Spacer(Modifier.height(tabMenuHeight))
            val covered =
                app.settingsPage != null ||
                    app.feedbackShown ||
                    app.branchesShown ||
                    app.searchShown ||
                    app.usageShown != null ||
                    app.closing.pending != null ||
                    w.answers.editing != null
            OfficePanel(scope, current, covered) { withWindow = false }
        }
        is OriginalPreview.Pages -> Preview(w, tab, current)
        else ->
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Note(
                    when {
                        failed ->
                            tr(
                                "Preview unavailable. Open the file externally.",
                                "Предпросмотр недоступен. Откройте файл отдельно.",
                            )
                        current == OriginalPreview.Restricted ->
                            tr(
                                "Automatic preview is off for this file. It may be a download or contain macros or linked content.",
                                "Автоматический просмотр отключён. Возможно, файл скачан из интернета или содержит макросы либо внешние данные.",
                            )
                        current == OriginalPreview.Unavailable ->
                            tr(
                                "Could not get the document layout. Open externally or install LibreOffice if you have no viewer.",
                                "Не удалось получить разметку документа. Откройте его отдельно. Если нет офисного пакета, можно установить LibreOffice.",
                            )
                        else -> tr("Preparing preview…", "Готовлю предпросмотр…")
                    }
                )
            }
    }
}

@Composable
private fun ColumnScope.Preview(
    w: Workspace,
    tab: Tab.OpenFile,
    original: OriginalPreview.Pages? = null,
) {
    var number by remember {
        mutableIntStateOf(if (original != null) tab.originalPage else tab.page)
    }
    var page by remember(number) { mutableStateOf<ShownPage?>(null) }
    var failed by remember(number) { mutableStateOf(false) }
    var zoom by remember { mutableIntStateOf(tab.zoom) }
    val scope = w.scope
    DisposableEffect(number) {
        var open = true
        val requested = number
        scope.background({ if (open) failed = true }) {
            val loaded =
                shown(
                    original?.page?.invoke(requested)
                        ?: scope.services.editorStorage.preview(tab.file, requested)
                )
            scope.ui {
                // A newer read, tab or mode can have replaced this view.
                if (open) {
                    if (original == null) tab.page = loaded.number
                    else tab.originalPage = loaded.number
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
                if (failed && !DocumentRows.isDocument(tab.title))
                    tr(
                        "Preview unavailable. Open the file externally.",
                        "Предпросмотр недоступен. Откройте файл отдельно.",
                    )
                else if (failed)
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
        when (original?.renderer) {
            OriginalPreview.Renderer.WORD -> tr("Word · Page", "Word · Страница")
            OriginalPreview.Renderer.POWER_POINT -> tr("PowerPoint · Slide", "PowerPoint · Слайд")
            OriginalPreview.Renderer.LIBRE_OFFICE ->
                tr("LibreOffice · Page", "LibreOffice · Страница")
            null ->
                when (Documents.extension(tab.title)) {
                    "pptx",
                    "pptm" -> tr("Slide", "Слайд")
                    "xlsx",
                    "xlsm" -> tr("Sheet", "Лист")
                    else -> tr("Page", "Страница")
                }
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
