// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.engine.common.Cancel

/** Only existing, registered worktrees. No project creation, attachment upload or CLI fallback. */
internal class BoundThread(
    private val server: BbServer,
    private val task: BbTask,
    private val instance: String,
    private val validate: (Cancel) -> Unit,
) {
    private val mode = server.permissionMode(task.access, true)
    private var remaining = 10_000
    private var bytes = 0L

    fun verify(client: BbClient, cancel: Cancel) {
        validate(cancel)
        checkServer(client, cancel)
    }

    fun checkServer(client: BbClient, cancel: Cancel) {
        check(BbIdentity(client, cancel).serverId() == instance) { mismatch }
        cancel.check()
    }

    fun spawn(client: BbClient, words: String, pending: () -> Unit) {
        check(task.thread.isEmpty() && validId(task.project) && validId(task.environment))
        val args =
            listOf(
                "thread",
                "spawn",
                "--project",
                task.project,
                "--environment",
                task.environment,
                "--provider",
                server.agent,
                "--model",
                server.model,
                "--permission-mode",
                mode,
            ) +
                (if (server.effort.isBlank()) emptyList()
                else listOf("--reasoning-level", server.effort))
        pending()
        val reply =
            client
                .ask(*args.toTypedArray(), "--prompt-file", "-", input = words, seconds = 90)
                .asJsonObject
        val thread = (reply.get("thread") as? JsonObject) ?: reply
        val id = thread.field("id")
        check(validId(id) && matches(thread, id)) { mismatch }
        task.thread = id
    }

    private fun matches(thread: JsonObject, id: String): Boolean =
        thread.field("id") == id &&
            thread.field("projectId") == task.project &&
            thread.field("environmentId") == task.environment &&
            thread.field("providerId") == server.agent &&
            thread.get("archivedAt")?.isJsonNull != false &&
            thread.get("deletedAt")?.isJsonNull != false &&
            (!thread.has("hostId") || thread.field("hostId") == task.machine) &&
            (!thread.has("workEnvironmentIds") ||
                thread.getAsJsonArray("workEnvironmentIds").all {
                    it.isJsonPrimitive && it.asString == task.environment
                })

    fun checkDetails(response: JsonObject) {
        val thread = response.get("thread") as? JsonObject
        val folder = response.get("environment") as? JsonObject
        val options = response.get("executionOptions") as? JsonObject
        check(
            thread != null &&
                matches(thread, task.thread) &&
                thread.field("status").isNotBlank() &&
                (!response.has("workEnvironments") ||
                    response.getAsJsonArray("workEnvironments").all {
                        it.asJsonObject.field("id") == task.environment
                    }) &&
                folder != null &&
                folder.field("id") == task.environment &&
                folder.field("projectId") == task.project &&
                folder.field("hostId") == task.machine &&
                folder.field("path") == task.path &&
                folder.field("branchName") == task.branch &&
                BbIdentity.readyWorktree(folder) &&
                options != null &&
                options.field("model") == server.model &&
                options.field("permissionMode") == mode &&
                (server.effort.isEmpty() || options.field("reasoningLevel") == server.effort)
        ) {
            mismatch
        }
    }

    // An idle turn can still have background agents or queued messages. Keep stop available.
    fun confirmEnd(thread: JsonObject, expected: String) {
        check(thread.field("status") == expected) { mismatch }
        fun empty(key: String): Boolean {
            val count = thread.get(key) ?: return false
            return count.isJsonPrimitive && count.asJsonPrimitive.isNumber && count.asString == "0"
        }
        check(empty("activeBackgroundAgentCount") && empty("queuedMessageCount")) {
            tr(
                "bb has not confirmed that all background agents and queued messages have finished.",
                "bb не подтвердил завершение фоновых задач и обработку всей очереди.",
            )
        }
    }

    fun checkRecord(row: JsonObject) {
        bytes += row.toString().toByteArray().size
        check(
            --remaining >= 0 &&
                bytes <= 16L * 1024 * 1024 &&
                row.field("threadId") == task.thread &&
                row.get("data") is JsonObject &&
                row.field("type").isNotBlank() &&
                row.field("type") != "provider/modelFallback" &&
                (!row.has("environmentId") || row.field("environmentId") == task.environment)
        ) {
            mismatch
        }
    }

    private fun JsonObject.field(key: String) =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()

    companion object {
        fun validId(value: String) = Regex("[a-zA-Z0-9_][a-zA-Z0-9_-]{0,159}").matches(value)

        val mismatch
            get() =
                tr(
                    "bb could not confirm the task, model, permissions or history.",
                    "bb не подтвердил задачу, модель, права или историю.",
                )
    }
}
