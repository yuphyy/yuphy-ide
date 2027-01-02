// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributes
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.UserDefinedFileAttributeView
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.port.DiskChange
import yuphy.desktop.application.port.EditRestriction
import yuphy.desktop.application.port.EditorStorage
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.PreviewVersion
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.DocumentRows
import yuphy.engine.change.FileJournal
import yuphy.engine.common.Secrecy
import yuphy.engine.document.Documents
import yuphy.engine.document.office.OfficePackage
import yuphy.engine.document.office.OfficePreview
import yuphy.engine.document.pdf.PdfDocuments
import yuphy.engine.document.preview.PreviewPage
import yuphy.engine.file.TextFile

internal class LocalEditorStorage(private val office: OfficeLayout = OfficeLayout()) :
    EditorStorage {
    private val previews = PreviewCache()

    override fun saveCopy(folder: Path, source: Path, destination: Path) =
        saveNew(destination) { temporary ->
            if (
                !Files.isRegularFile(source, NOFOLLOW_LINKS) ||
                    !source.toRealPath().startsWith(folder.toRealPath())
            )
                throw IOException("Missing chat file")
            Files.newInputStream(source, NOFOLLOW_LINKS).use {
                Files.copy(it, temporary, REPLACE_EXISTING)
            }
        }

    override fun saveDocument(destination: Path, bytes: ByteArray) =
        saveNew(destination) { Files.write(it, bytes) }

    private fun saveNew(destination: Path, write: (Path) -> Unit) {
        try {
            val temporary =
                Files.createTempFile(
                    destination.toAbsolutePath().parent,
                    Secrecy.EDIT_TEMP_PREFIX,
                    ".tmp",
                )
            try {
                write(temporary)
                Files.move(temporary, destination)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (error: FileAlreadyExistsException) {
            throw IOException(
                tr(
                    "That file already exists. Choose another name.",
                    "Такой файл уже есть. Выберите другое имя.",
                ),
                error,
            )
        } catch (error: IOException) {
            throw IOException(
                tr(
                    "Could not save a copy. Check the file and the destination folder.",
                    "Не удалось сохранить копию. Проверьте файл и папку для сохранения.",
                ),
                error,
            )
        }
    }

    private data class Version(
        val path: Path,
        val key: Any?,
        val created: FileTime,
        val modified: FileTime,
        val size: Long,
        val marked: Boolean,
    ) : PreviewVersion

    override fun fileIdentity(file: Path): Any? =
        runCatching {
                val attributes =
                    Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                if (!attributes.isRegularFile) null
                else attributes.fileKey() ?: if (WINDOWS) windowsFileId(file) else null
            }
            .getOrNull()

    override fun checkedIdentity(file: Path): String? {
        val a = Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (
            a.isOther ||
                a.isSymbolicLink ||
                !(a.isRegularFile || a.isDirectory) ||
                file.toRealPath().toString() != file.toString()
        )
            return null
        val key =
            if (WINDOWS) windowsFileId(file, a.isDirectory, a.isRegularFile)
            else {
                if (a.isRegularFile && Files.getAttribute(file, "unix:nlink", NOFOLLOW_LINKS) != 1)
                    return null
                a.fileKey()
            }
        return if (WINDOWS) key?.toString() else key?.let { it.toString() + "@" + a.creationTime() }
    }

    override fun previewVersion(file: Path): PreviewVersion? = version(file)

    private fun version(file: Path): Version? =
        try {
            val attributes =
                Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            if (!attributes.isRegularFile) null
            else
                Version(
                    file,
                    attributes.fileKey(),
                    attributes.creationTime(),
                    attributes.lastModifiedTime(),
                    attributes.size(),
                    marked(file),
                )
        } catch (error: IOException) {
            // Missing or unreadable files cannot reuse an old preview.
            null
        }

    private fun marked(file: Path): Boolean =
        WINDOWS &&
            DocumentRows.office(file.fileName.toString()) &&
            Files.getFileAttributeView(
                    file,
                    UserDefinedFileAttributeView::class.java,
                    NOFOLLOW_LINKS,
                )
                ?.list()
                ?.any { it.equals("Zone.Identifier", true) } == true

    override fun original(file: Path, withWindow: Boolean): OriginalPreview {
        val version = version(file)
        if (version == null || version.size > TabContent.MAX_DOCUMENT)
            throw IOException("Document unavailable for preview")
        val extension = Documents.extension(file.fileName.toString())
        // Do not pass an Internet-marked download to an exporter as an unmarked local copy.
        if (version.marked) return OriginalPreview.Restricted
        if (WINDOWS && withWindow && extension in setOf("xlsx", "ods")) {
            if (!OfficePackage.canPreview(file, extension)) return OriginalPreview.Restricted
            return WindowsOffice.preview(file)
        }
        val microsoft = WINDOWS && withWindow
        return previews.load(version, microsoft) {
            val result = office.preview(file, extension, microsoft)
            if (version != version(file)) throw IOException("Document changed during preview")
            result
        }
    }

    override fun preview(file: Path, number: Int): PreviewPage {
        if (!Files.isRegularFile(file) || Files.size(file) > TabContent.MAX_DOCUMENT)
            throw IOException("Document unavailable for preview")
        val extension = Documents.extension(file.fileName.toString())
        return if (extension == "pdf") PdfDocuments.preview(file, number)
        else if (DocumentRows.image(file.fileName.toString())) PicturePreview.read(file, number)
        else OfficePreview.read(file, extension, number)
    }

    internal fun existingAccess(
        file: Path,
        windows: Boolean,
        reportedWritable: Boolean,
    ): EditRestriction? {
        if (
            windows &&
                Files.readAttributes(file, DosFileAttributes::class.java, NOFOLLOW_LINKS).isReadOnly
        )
            return EditRestriction.READ_ONLY
        if (reportedWritable) return null
        if (!windows) return EditRestriction.ACCESS
        // A Windows ACL estimate can disagree with the current process token.
        // Request an existing handle only. Never create, truncate or follow a final link.
        Files.newByteChannel(file, WRITE, NOFOLLOW_LINKS).use {}
        return null
    }

    override fun editRestriction(base: Path, file: Path): EditRestriction? {
        if (!file.startsWith(base) || file != file.normalize() || Files.isSymbolicLink(file))
            return EditRestriction.OUTSIDE
        val relative = base.relativize(file)
        if (
            relative.any { it.toString().equals(".git", true) } ||
                Secrecy.isSecretFile(file.fileName.toString())
        )
            return EditRestriction.PROTECTED
        return try {
            if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) return EditRestriction.ACCESS
            if (file.toRealPath() != base.toRealPath().resolve(relative))
                return EditRestriction.OUTSIDE
            existingAccess(file, WINDOWS, Files.isWritable(file))
        } catch (_: IOException) {
            EditRestriction.ACCESS
        } catch (_: SecurityException) {
            EditRestriction.ACCESS
        }
    }

    @Synchronized
    override fun replace(
        base: Path,
        projectData: Path,
        file: Path,
        original: ByteArray,
        replacement: ByteArray,
    ): DiskChange? {
        return replaceChecked(base, file, original, replacement, file.parent) {
            FileJournal.rememberEdit(projectData, file, original, replacement)
        }
    }

    @Synchronized
    override fun replaceChecked(
        base: Path,
        file: Path,
        original: ByteArray,
        replacement: ByteArray,
        staging: Path,
        beforeMove: (Path) -> Unit,
    ): DiskChange? {
        changed(base, file, original)?.let {
            return it
        }
        if (original.contentEquals(replacement)) return null
        // A different file can have identical bytes. Check both IDs after the final callback.
        val guarded = staging != file.parent
        val target = if (guarded) checkedIdentity(file) ?: return DiskChange(null) else null
        val parent = if (guarded) checkedIdentity(file.parent) ?: return DiskChange(null) else null
        val temporary = Files.createTempFile(staging, Secrecy.EDIT_TEMP_PREFIX, ".tmp")
        val staged =
            if (guarded)
                checkedIdentity(temporary) ?: throw IOException("Cannot verify staged file")
            else null
        try {
            Files.write(temporary, replacement, WRITE, NOFOLLOW_LINKS)
            if (Files.getFileAttributeView(file, PosixFileAttributeView::class.java) != null)
                Files.setPosixFilePermissions(
                    temporary,
                    Files.getPosixFilePermissions(file, NOFOLLOW_LINKS),
                )
            beforeMove(temporary)
            // Preparing the new file and the backup can take time. Check again immediately before
            // the rename.
            changed(base, file, original)?.let {
                return it
            }
            if (
                staged != null &&
                    (staged != checkedIdentity(temporary) ||
                        !Files.newInputStream(temporary, NOFOLLOW_LINKS).use {
                            it.readNBytes(replacement.size + 1).contentEquals(replacement)
                        } ||
                        parent != checkedIdentity(file.parent) ||
                        target != checkedIdentity(file))
            )
                return DiskChange(null)
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING)
            return null
        } finally {
            if (
                staged == null ||
                    runCatching { staged == checkedIdentity(temporary) }.getOrDefault(false)
            )
                Files.deleteIfExists(temporary)
        }
    }

    private fun changed(base: Path, file: Path, original: ByteArray): DiskChange? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return DiskChange("")
        if (!writable(base, file)) return DiskChange(null)
        val bytes =
            Files.newInputStream(file, NOFOLLOW_LINKS).use {
                it.readNBytes(TabContent.MAX_TEXT.toInt() + 1)
            }
        if (bytes.contentEquals(original)) return null
        if (bytes.size > TabContent.MAX_TEXT || bytes.contains(0)) return DiskChange(null)
        return DiskChange(TextFile.decode(bytes)?.text())
    }
}
