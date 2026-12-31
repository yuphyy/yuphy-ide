// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.domain.chat.Attachment
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.material.SourceRef

internal data class AttachmentInfo(
    val size: Long? = null,
    val canPreview: Boolean = false,
    val text: String? = null,
    val changed: Boolean = false,
)

/** Only inspect the selected UTF-8 range on request. Nothing from a preview grants transfer. */
internal fun attachmentInfo(file: Attachment, preview: Boolean): AttachmentInfo {
    if (file.folder) return AttachmentInfo()
    val path = file.path
    return runCatching {
            val stamp = SourceRef.Stamp.of(path)
            val size = stamp.size()
            if (stamp != file.stamp || stamp.folder()) return AttachmentInfo(size, changed = true)
            if (
                size > 65536 ||
                    path.any { it.toString().equals(".git", true) } ||
                    Secrecy.isSecretFile(path.fileName.toString()) ||
                    path.toRealPath() != path.normalize()
            )
                return AttachmentInfo(size)
            if (!preview) return AttachmentInfo(size, true)
            val source =
                SourceRef.local(
                    path.parent,
                    path,
                    SourceRef.Origin.EXTERNAL,
                    SourceRef.Owner("preview", "local", "preview", ""),
                    stamp,
                    65536,
                )
            val bytes = source.preview(Cancel())
            val value =
                runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
                    ?: return AttachmentInfo(size)
            if ('\u0000' in value) return AttachmentInfo(size)
            val safe =
                Secrecy.mask(value.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n'))
            val selected =
                if (file.from == 0) safe
                else
                    safe
                        .lineSequence()
                        .drop(file.from - 1)
                        .take(file.to - file.from + 1)
                        .joinToString("\n")
            val result = selected.take(2000).dropLastWhile { it.isHighSurrogate() }
            AttachmentInfo(size, true, result)
        }
        .getOrDefault(AttachmentInfo(changed = true))
}
