// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.JsonObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.function.Consumer
import kotlin.concurrent.thread
import yuphy.desktop.application.Abortable
import yuphy.engine.common.Product

/**
 * A long call of the engine. It has a thread of its own, so the program can stop waiting for an
 * agent that does not stop by itself.
 *
 * @param work the call; it gets the place for its events
 */
internal class EngineCall(private val work: (Consumer<JsonObject>) -> Unit) : Abortable {
    private val end = CompletableFuture<Unit>()

    /** Returns when the call has ended or was given up. */
    fun run(events: (JsonObject) -> Unit) {
        if (!end.isDone)
            thread(isDaemon = true, name = "${Product.ID} answer") {
                try {
                    work { if (!end.isDone) events(it) }
                    end.complete(Unit)
                } catch (e: Exception) {
                    end.completeExceptionally(e)
                }
            }
        try {
            end.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    override fun abort() {
        end.completeExceptionally(IOException("given up"))
    }
}
