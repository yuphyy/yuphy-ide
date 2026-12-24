// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.PreviewVersion

/** Share an in-flight export even when the original tab has left the screen. */
internal class PreviewCache(private val budget: Int = 32 * 1024 * 1024) {
    private data class Key(val version: PreviewVersion, val microsoft: Boolean)

    private val pending = mutableMapOf<Key, FutureTask<OriginalPreview>>()
    private val recent = LinkedHashMap<Key, OriginalPreview.Pages>(MAX_EXPORTS, 0.75f, true)

    fun load(
        version: PreviewVersion,
        microsoft: Boolean,
        export: () -> OriginalPreview,
    ): OriginalPreview {
        val key = Key(version, microsoft)
        val task =
            synchronized(this) {
                recent[key]?.let {
                    return it
                }
                pending.getOrPut(key) { FutureTask { export() } }
            }
        // FutureTask.run has a single winner. Never hold the cache lock while Office works.
        task.run()
        try {
            val result = task.get()
            synchronized(this) {
                if (
                    pending.remove(key, task) &&
                        result is OriginalPreview.Pages &&
                        result.bytes <= budget
                ) {
                    recent[key] = result
                    while (
                        recent.size > MAX_EXPORTS || recent.values.sumOf { it.bytes } > budget
                    ) recent.remove(recent.keys.first())
                }
            }
            return result
        } catch (error: ExecutionException) {
            synchronized(this) { pending.remove(key, task) }
            throw error.cause ?: error
        }
    }

    private companion object {
        const val MAX_EXPORTS = 6
    }
}
