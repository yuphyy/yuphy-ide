// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import java.nio.file.Path
import yuphy.engine.document.preview.PreviewPage

/** Null text means the new version cannot be shown in a text comparison. */
class DiskChange(val text: String?)

/** An opaque identity for an on-disk document, including changes to its preview permissions. */
interface PreviewVersion

interface EditorStorage {
    /** Copy a file of this chat to a new location chosen by the user. */
    fun saveCopy(folder: Path, source: Path, destination: Path)

    /** Save a new document without overwriting an existing file. */
    fun saveDocument(destination: Path, bytes: ByteArray)

    /** Stable across a rename on the same volume, or null if the file system cannot prove it. */
    fun fileIdentity(file: Path): Any?

    fun previewVersion(file: Path): PreviewVersion?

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
