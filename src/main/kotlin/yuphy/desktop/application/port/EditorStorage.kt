package yuphy.desktop.application.port

import java.nio.file.Path
import yuphy.engine.document.preview.PreviewPage

/** Null text means the new version cannot be shown in a text comparison. */
class DiskChange(val text: String?)

interface EditorStorage {
    fun original(file: Path, withWindow: Boolean): OriginalPreview

    fun preview(file: Path, number: Int): PreviewPage

    fun writable(base: Path, file: Path): Boolean

    /** Only replace the version that was opened. Null means the save succeeded. */
    fun replace(
        base: Path,
        projectData: Path,
        file: Path,
        original: ByteArray,
        replacement: ByteArray,
    ): DiskChange?
}
