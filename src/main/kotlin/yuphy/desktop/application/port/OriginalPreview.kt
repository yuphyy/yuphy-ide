// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import yuphy.engine.document.preview.PreviewPage

/** A layout produced by a document application. Never substitutes the simplified view. */
sealed interface OriginalPreview {
    data object Unavailable : OriginalPreview

    data object Restricted : OriginalPreview

    enum class Renderer {
        WORD,
        POWER_POINT,
        LIBRE_OFFICE,
    }

    class Pages(val renderer: Renderer, val bytes: Int, val page: (Int) -> PreviewPage.Picture) :
        OriginalPreview

    /** Runs on one background thread until the host goes away. */
    class Office(val show: (Long, PreviewHost) -> Unit) : OriginalPreview
}

interface PreviewHost {
    fun ready()

    fun waitForResize(): Boolean

    val closed: Boolean
}
