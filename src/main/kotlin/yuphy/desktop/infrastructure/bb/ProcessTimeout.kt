// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.io.Closeable
import java.io.InputStream
import java.util.Timer
import java.util.TimerTask
import kotlin.concurrent.thread
import yuphy.engine.common.Product

/** Ends a process that takes too long. */
internal class ProcessTimeout(seconds: Int, private val process: Process) : Closeable {
    @Volatile
    var isOver = false
        private set

    private val timer = Timer("${Product.ID} limit", true)

    init {
        timer.schedule(
            object : TimerTask() {
                override fun run() {
                    isOver = true
                    process.descendants().forEach { it.destroyForcibly() }
                    process.destroyForcibly()
                }
            },
            seconds * 1000L,
        )
    }

    override fun close() = timer.cancel()
}

/** Reads an output of a process line by line, so that it cannot block the process. */
internal fun readLines(from: InputStream, line: (String) -> Unit): Thread =
    thread(isDaemon = true, name = "${Product.ID} stderr") {
        runCatching { from.bufferedReader().forEachLine(line) }
    }
