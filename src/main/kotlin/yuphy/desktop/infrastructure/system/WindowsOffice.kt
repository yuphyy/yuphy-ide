// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.PreviewHost

/** Excel's out-of-process IPreviewHandler keeps worksheets navigable instead of printing them. */
internal object WindowsOffice {
    private const val EXCEL = "00020827-0000-0000-c000-000000000046"
    private const val PREVIEW_HANDLER = "8895b1c6-b41f-4c1c-a562-0d564250836f"
    private const val INITIALIZE_WITH_FILE = "b7d14566-0509-4cce-a71f-0a554233bd9b"
    private const val APARTMENT_THREADED = 2
    private const val LOCAL_SERVER = 4
    private const val READ_ONLY = 0
    private const val QUERY_INTERFACE = 0
    private const val RELEASE = 2
    private const val INITIALIZE = 3
    private const val SET_WINDOW = 3
    private const val SET_RECT = 4
    private const val DO_PREVIEW = 5
    private const val UNLOAD = 6

    fun preview(file: Path): OriginalPreview.Office {
        return OriginalPreview.Office { window, host ->
            try {
                show(file, Pointer(window), host)
            } catch (error: LinkageError) {
                throw IOException("Windows preview unavailable", error)
            }
        }
    }

    private fun show(file: Path, window: Pointer, host: PreviewHost) {
        success(ole("CoInitializeEx").invokeInt(arrayOf(null, APARTMENT_THREADED)))
        try {
            val output = PointerByReference()
            success(
                ole("CoCreateInstance")
                    .invokeInt(
                        arrayOf(guid(EXCEL), null, LOCAL_SERVER, guid(PREVIEW_HANDLER), output)
                    )
            )
            val preview = output.value
            try {
                if (host.closed) return
                initialize(preview, file)
                if (host.closed) return
                display(preview, window, host)
            } finally {
                invoke(preview, RELEASE)
            }
        } finally {
            ole("CoUninitialize").invokeVoid(emptyArray())
        }
    }

    private fun initialize(preview: Pointer, file: Path) {
        val output = PointerByReference()
        success(invoke(preview, QUERY_INTERFACE, guid(INITIALIZE_WITH_FILE), output))
        val initializer = output.value
        try {
            success(
                invoke(
                    initializer,
                    INITIALIZE,
                    WString(file.toAbsolutePath().toString()),
                    READ_ONLY,
                )
            )
        } finally {
            invoke(initializer, RELEASE)
        }
    }

    private fun display(preview: Pointer, window: Pointer, host: PreviewHost) {
        Memory(4L * Int.SIZE_BYTES).use { rectangle ->
            val bounds = Function.getFunction("user32", "GetClientRect", Function.ALT_CONVENTION)
            fun measure() = bounds.invokeInt(arrayOf(window, rectangle)) != 0
            if (!measure() || host.closed) return
            success(invoke(preview, SET_WINDOW, window, rectangle))
            try {
                success(invoke(preview, DO_PREVIEW))
                host.ready()
                while (host.waitForResize() && measure()) success(
                    invoke(preview, SET_RECT, rectangle)
                )
            } finally {
                invoke(preview, UNLOAD)
            }
        }
    }

    private fun ole(name: String) = Function.getFunction("ole32", name, Function.ALT_CONVENTION)

    private fun guid(value: String) =
        Memory(16).apply {
            success(ole("CLSIDFromString").invokeInt(arrayOf(WString("{$value}"), this)))
        }

    private fun invoke(instance: Pointer, slot: Int, vararg args: Any): Int {
        val address = instance.getPointer(0).getPointer(slot.toLong() * Native.POINTER_SIZE)
        return Function.getFunction(address, Function.ALT_CONVENTION)
            .invokeInt(arrayOf(instance, *args))
    }

    private fun success(status: Int) {
        if (status < 0) throw IOException("Office preview unavailable")
    }
}
