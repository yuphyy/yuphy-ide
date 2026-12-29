// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.BasicFileAttributes
import yuphy.desktop.domain.chat.Attachment
import yuphy.engine.common.Secrecy

internal data class AttachmentInfo(
    val size: Long? = null,
    val canPreview: Boolean = false,
    val text: String? = null,
)

/** Only read a small UTF-8 file on request. Folders, links and protected paths stay closed. */
internal fun attachmentInfo(file: Attachment, preview: Boolean): AttachmentInfo {
    if (file.folder) return AttachmentInfo()
    val path = file.path
    return runCatching {
            val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            if (!attrs.isRegularFile) return AttachmentInfo()
            val size = attrs.size()
            if (
                size > 65536 ||
                    path.any { it.toString().equals(".git", true) } ||
                    Secrecy.isSecretFile(path.fileName.toString()) ||
                    path.toRealPath() != path.normalize()
            )
                return AttachmentInfo(size)
            if (!preview) return AttachmentInfo(size, true)
            val buffer = ByteBuffer.allocate(size.toInt())
            Files.newByteChannel(path, READ, NOFOLLOW_LINKS).use { channel ->
                while (buffer.hasRemaining()) if (channel.read(buffer) <= 0)
                    return AttachmentInfo(size)
                if (channel.size() != size) return AttachmentInfo(size)
            }
            val value = buffer.array().decodeToString(throwOnInvalidSequence = true)
            if ('\u0000' in value) return AttachmentInfo(size)
            AttachmentInfo(size, true, Secrecy.mask(value).take(2000))
        }
        .getOrDefault(AttachmentInfo())
}
