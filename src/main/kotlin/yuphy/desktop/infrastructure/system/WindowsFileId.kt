// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.nio.file.Path

// Windows providers can return a null BasicFileAttributes.fileKey. FILE_ID_INFO contains
// an eight-byte volume serial and a 128-bit file ID. Metadata only, no access to file data.
private interface FileIds : StdCallLibrary {
    fun CreateFileW(
        name: WString,
        access: Int,
        share: Int,
        security: Pointer?,
        creation: Int,
        flags: Int,
        template: Pointer?,
    ): Pointer?

    fun GetFileInformationByHandleEx(handle: Pointer, kind: Int, buffer: Pointer, size: Int): Int

    fun CloseHandle(handle: Pointer): Int
}

private val kernel by lazy { Native.load("kernel32", FileIds::class.java) }
private const val OPEN_EXISTING = 3
private const val OPEN_REPARSE_POINT = 0x00200000
private const val SHARE_ALL = 7
private const val FILE_ID_INFO = 18
private const val ID_SIZE = 24

internal fun windowsFileId(
    file: Path,
    directory: Boolean = false,
    singleLink: Boolean = false,
): Any? {
    val handle =
        kernel.CreateFileW(
            WString(file.toString()),
            0,
            SHARE_ALL,
            null,
            OPEN_EXISTING,
            OPEN_REPARSE_POINT or (if (directory) 0x02000000 else 0),
            null,
        ) ?: return null
    if (Pointer.nativeValue(handle) == -1L) return null
    try {
        Memory(ID_SIZE.toLong()).use { bytes ->
            // FILE_STANDARD_INFO.NumberOfLinks follows the two LARGE_INTEGER sizes.
            if (
                singleLink &&
                    (kernel.GetFileInformationByHandleEx(handle, 1, bytes, ID_SIZE) == 0 ||
                        bytes.getInt(16) != 1)
            )
                return null
            if (kernel.GetFileInformationByHandleEx(handle, FILE_ID_INFO, bytes, ID_SIZE) == 0)
                return null
            val id = bytes.getByteArray(0, ID_SIZE)
            return id.toList().takeIf { id.drop(8).any { it != 0.toByte() } }
        }
    } finally {
        kernel.CloseHandle(handle)
    }
}
