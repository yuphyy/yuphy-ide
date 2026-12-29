// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.flag
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.engine.common.Cancel

/**
 * Follows a task of bb until it has nothing more to do. A broken connection is found again: the
 * work goes on there without it.
 */
internal class BbTaskWatcher(
    private val client: BbClient,
    private val task: BbTask,
    private val log: BbEventTranslator,
    private val cancel: Cancel,
    private val machine: String = "",
    private val whileRunning: () -> Unit = {},
) {
    /** The branch the work will be compared with. */
    var mergeBase = ""
        private set

    /** The model bb has used. */
    var model = ""
        private set

    private enum class Details {
        SHOW,
        SEPARATE,
        LISTS,
    }

    @Volatile var bound: BoundThread? = null
    private var initialStatus: String? = null
    private var known = false
    private var detailsSource = Details.SHOW

    /** The number of the last record of the log. */
    fun lastRecord(): Long {
        var n = maxOf(task.from, task.last)
        while (true) {
            val more = records(n)
            if (more.isEmpty()) return n
            n = more.maxOf { it.get("seq")?.asLong ?: 0 }
            if (more.size < PAGE) return n
        }
    }

    private fun records(after: Long): List<JsonObject> {
        bound?.let {
            it.checkServer(client, cancel)
            checkedDetails()
        }
        val page =
            client.ask(
                "thread",
                "log",
                task.thread,
                "--after-seq",
                after.toString(),
                "--limit",
                PAGE.toString(),
                seconds = if (bound != null) 12 else 60,
            )
        if (page !is JsonArray) throw unreadableLog()
        val records = page.objects()
        // A server that repeats a page must not trap the final read in an endless loop.
        if (records.size != page.size()) throw unreadableLog()
        var previous = after
        for (record in records) {
            val seq = record.text("seq").toLongOrNull() ?: throw unreadableLog()
            val thread = record.text("threadId")
            val environment = record.text("environmentId")
            if (
                seq <= previous ||
                    thread.isNotEmpty() && thread != task.thread ||
                    task.environment.isNotEmpty() &&
                        environment.isNotEmpty() &&
                        environment != task.environment
            )
                throw unreadableLog()
            bound?.checkRecord(record)
            previous = seq
        }
        return records
    }

    private fun unreadableLog() =
        BbException(
            tr(
                "Could not read the task history. Check the task in bb, then choose Continue in this chat.",
                "Не удалось прочитать историю задачи. Проверьте её в bb и нажмите «Продолжить» в этом чате.",
            )
        )

    /** Returns the status of the task at its end. */
    fun watch(): String {
        val pace = Pace()
        while (true) {
            val more = read(logPage = true) { records(maxOf(task.from, log.seq)) }
            more.forEach(log::take)
            pace.read(more.isEmpty())
            if (more.size >= PAGE) continue
            if (pace.timeToLook() || log.outcome != null) {
                val status = initialStatus ?: read { look() }
                initialStatus = null
                ended(status, pace)?.let {
                    return it
                }
            }
            cancel.sleep(pace.pause())
        }
    }

    // Retry only the failed read. A successful log poll must not reset the deadline for a
    // failing status request, and delivering a clarification must never be replayed.
    private fun <T> read(logPage: Boolean = false, fetch: () -> T): T {
        val started = System.nanoTime()
        var wait = 0L
        while (true) {
            cancel.check()
            try {
                if (wait > 0) bound?.verify(client, cancel)
                val result = fetch()
                // Old servers can omit both IDs in log entries. Check the binding before replay.
                if (wait > 0 && logPage) {
                    checkedDetails()
                    initialStatus = null
                }
                if (wait > 0) log.status(tr("Reconnected to bb.", "Связь с bb восстановлена."))
                return result
            } catch (lost: ConnectionLostException) {
                cancel.check()
                val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                wait = minOf(30_000L, maxOf(1000L, wait) * 2)
                if (elapsed + wait > PATIENCE)
                    throw BbException(
                        tr(
                            "Could not reconnect to bb. When the connection is back, choose Continue in this chat to check the original task.",
                            "Не удалось восстановить связь с bb. Когда связь появится, нажмите «Продолжить» в этом чате, чтобы проверить исходную задачу.",
                        )
                    )
                log.status(
                    tr(
                        "Connection to bb lost. Reconnecting to the same task…",
                        "Связь с bb оборвалась. Снова подключаюсь к той же задаче…",
                    )
                )
                cancel.sleep(wait)
            }
        }
    }

    /** The status when it is the last one, or null. */
    private fun ended(status: String, pace: Pace): String? {
        if (status == "idle" && log.waits.isNotEmpty()) {
            pace.idle = 0 // the next turn begins with the answer of the user
            return null
        }
        if (status == "idle" || status == "error") {
            // a task that was only sent may still look idle
            if (log.outcome == null && status == "idle" && ++pace.idle < IDLE_LOOKS) return null
            // the last records may have come after the previous look at the log
            while (true) {
                val rest = read(logPage = true) { records(maxOf(task.from, log.seq)) }
                if (rest.isEmpty()) {
                    if (
                        status == "idle" &&
                            log.problem == null &&
                            (log.outcome !in setOf("completed", "failed", "interrupted") ||
                                log.outcome == "completed" && log.unfinishedCommand)
                    )
                        throw unreadableLog()
                    return status
                }
                rest.forEach(log::take)
            }
        }
        pace.idle = 0
        if (
            status in listOf("running", "active", "busy") &&
                log.outcome == null &&
                log.waits.isEmpty()
        )
            whileRunning()
        if (status == "pending")
            log.status(tr("Waits for its turn in bb…", "Ждёт своей очереди в bb…"))
        if (status == RETRY)
            log.status(
                tr(
                    "The provider of the model has refused, bb will try again by itself…",
                    "Провайдер модели отказал, bb попробует ещё раз сам…",
                )
            )
        return null
    }

    // Older versions omit some identifiers. A missing field must never erase an existing binding.
    private fun checkedDetails(checkAccess: Boolean = true): JsonObject {
        val response = details()
        bound?.checkDetails(response)
        val thread = response.get("thread") as? JsonObject ?: response
        val environment = response.get("environment") as? JsonObject
        fun match(expected: String, actual: String) {
            if (expected.isNotEmpty() && actual.isNotEmpty() && expected != actual)
                throw missingDetails()
        }
        val project = thread.text("projectId")
        val id = thread.text("environmentId")
        // New personal tasks may not have an environment yet. Once bound, require evidence.
        if (
            thread.text("id") != task.thread ||
                task.thread.isBlank() ||
                task.environment.isNotEmpty() &&
                    id.isBlank() &&
                    environment?.text("id").isNullOrBlank() ||
                task.path.isNotEmpty() && environment?.text("path").isNullOrBlank()
        )
            throw missingDetails()
        match(task.project, project)
        match(task.environment, id)
        match(machine, thread.text("hostId"))
        if (environment != null) {
            match(task.project.ifEmpty { project }, environment.text("projectId"))
            match(task.environment.ifEmpty { id }, environment.text("id"))
            match(machine, environment.text("hostId"))
            match(task.path, environment.text("path"))
        }
        val mode = (response.get("executionOptions") as? JsonObject)?.text("permissionMode")
        if (
            checkAccess &&
                mode == "full" &&
                task.access != "full" &&
                (task.mirror || task.access in listOf("auto", "accept-edits"))
        )
            throw BbException(
                tr(
                    "bb reports full access for a restricted task. Check its permissions in bb before continuing.",
                    "bb сообщил о полном доступе для задачи с ограничениями. Перед продолжением проверьте права в bb.",
                )
            )
        return response
    }

    fun verify(resuming: Boolean) {
        // A new message will set its own mode. The old turn may have had one-time full access.
        if (!resuming) read { checkedDetails(checkAccess = false) }
        else if (task.path.isEmpty() && task.environment.isEmpty()) {
            // Interrupted just after spawn. Obtain the first binding before reading any records.
            initialStatus = read { look() }
        } else read { checkedDetails() }
    }

    /** Asks bb about the task itself. */
    private fun look(): String {
        val o = checkedDetails()
        val thread = o.get("thread") as? JsonObject ?: o
        if (task.environment.isEmpty()) task.environment = thread.text("environmentId")
        (o.get("environment") as? JsonObject)?.let { e ->
            task.path = e.text("path").ifEmpty { task.path }
            task.environment = e.text("id").ifEmpty { task.environment }
            task.branch = e.text("branchName").ifEmpty { task.branch }
            mergeBase = e.text("mergeBaseBranch")
            log.root = task.path
        }
        if (task.project.isEmpty()) task.project = thread.text("projectId")
        if (!known)
            (o.get("executionOptions") as? JsonObject)?.let {
                known = true
                model = it.text("model")
                val mode = it.text("permissionMode")
                if (!task.mirror && task.access != "full" && mode in listOf("auto", "accept-edits"))
                    task.normalMode = mode
            }
        val again = (thread.get("failedTurn") as? JsonObject)?.flag("retryQueued") == true
        return if (again) RETRY else thread.text("status")
    }

    fun requireBound(): String {
        check(bound != null && BoundThread.validId(task.thread))
        return checkedDetails().getAsJsonObject("thread").text("status")
    }

    private fun details(): JsonObject {
        if (bound != null)
            return client.ask("thread", "show", task.thread, seconds = 12).asJsonObject
        if (detailsSource == Details.SHOW) {
            try {
                val response = client.ask("thread", "show", task.thread) as? JsonObject
                val thread = response?.let { it.get("thread") as? JsonObject ?: it }
                if (thread != null && thread.text("status").isNotBlank()) {
                    return response
                }
                // A changed response shape is recoverable via the two read-only lists.
                detailsSource = Details.LISTS
            } catch (e: BbException) {
                detailsSource = fallback(e)
            }
        }
        val thread =
            client
                .ask("thread", "list", "--thread", task.thread, "--include-hidden")
                .objects()
                .singleOrNull { it.text("id") == task.thread }
        if (thread == null || thread.text("status").isBlank()) throw missingDetails()
        val result = JsonObject()
        result.add("thread", thread)
        val id = thread.text("environmentId")
        if (id.isNotEmpty()) result.add("environment", environment(id, thread))
        return result
    }

    private fun environment(id: String, thread: JsonObject): JsonObject {
        if (detailsSource == Details.SEPARATE) {
            try {
                val environment = client.ask("environment", "show", id) as? JsonObject
                if (environment == null || environment.text("id") != id) throw missingDetails()
                return environment
            } catch (e: BbException) {
                detailsSource = fallback(e)
            }
        }
        val project = thread.text("projectId").ifEmpty { task.project }
        if (project.isBlank() || task.project.isNotEmpty() && task.project != project)
            throw missingDetails()
        return listedEnvironment(id, project)
    }

    private fun listedEnvironment(id: String, project: String): JsonObject {
        val starts = mutableSetOf<String>()
        var offset = 0
        while (true) {
            cancel.check()
            val page =
                client
                    .ask(
                        "environment",
                        "list",
                        "--project",
                        project,
                        "--limit",
                        PAGE.toString(),
                        "--offset",
                        offset.toString(),
                    )
                    .objects()
            val found = page.filter { it.text("id") == id }
            if (found.isNotEmpty()) {
                val match = found.singleOrNull() ?: throw missingDetails()
                if (match.text("projectId") != project || !match.has("path")) throw missingDetails()
                return match
            }
            // Some servers ignore the offset. Never poll the same page forever.
            if (page.size < PAGE || !starts.add(page.first().text("id"))) throw missingDetails()
            offset += page.size
        }
    }

    private fun fallback(error: BbException): Details {
        if (error is ConnectionLostException || error.code !in listOf("", "error")) throw error
        // bb 0.52 maps workEnvironmentIds, which a 0.51 server does not send.
        if (
            detailsSource == Details.SHOW &&
                error.message == "Cannot read properties of undefined (reading 'map')"
        )
            return Details.SEPARATE
        // Both show commands check the full environment schema. The list accepts older servers.
        if (missingEnvironmentFields(error)) return Details.LISTS
        throw error
    }

    private fun missingEnvironmentFields(error: BbException): Boolean {
        val issues =
            runCatching { JsonParser.parseString(error.message).objects() }.getOrNull()
                ?: return false
        return issues.any { issue ->
            val path = issue.get("path") as? JsonArray
            val field = path?.singleOrNull()?.takeIf { it.isJsonPrimitive }?.asString
            when (field) {
                "additionalPaths",
                "statusMessage" ->
                    issue.text("code") == "invalid_type" &&
                        issue.text("message").endsWith("received undefined")
                "heldBy" -> issue.text("code") == "invalid_union"
                else -> false
            }
        }
    }

    private fun missingDetails() =
        BbException(
            tr(
                "Cannot confirm the original bb task. Check its project, computer and folder in bb.",
                "Не удалось подтвердить исходную задачу bb. Проверьте проект, компьютер и папку в bb.",
            )
        )

    /**
     * How often to ask: every look starts a program on the server, so a long work is asked about
     * less often.
     */
    private class Pace {
        /** So many looks in a row the task had nothing to do. */
        var idle = 0
        private var looks = 0
        private var quiet = 0

        fun read(nothing: Boolean) {
            quiet = if (nothing) quiet + 1 else 0
        }

        fun timeToLook(): Boolean = looks++ % 5 == 0 || quiet >= 5 && quiet % 3 == 0

        fun pause(): Long = if (quiet > 10) 4000 else if (looks > 12) 2500 else 1000
    }

    private companion object {
        const val PAGE = 200
        const val RETRY = "retry"
        const val IDLE_LOOKS = 5
        const val PATIENCE = 10 * 60_000L
    }
}
