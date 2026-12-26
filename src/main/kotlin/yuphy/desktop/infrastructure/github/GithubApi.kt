// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.github

import com.google.gson.*
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher

internal fun githubProblem(error: String): PullProblem =
    PullProblem(
        when {
            error.contains("rate limit", true) || "429" in error ->
                tr("GitHub rate limit. Try again later.", "Лимит GitHub исчерпан. Повторите позже.")
            "401" in error || "gh auth login" in error || "GH_TOKEN" in error ->
                tr(
                    "Sign in with gh auth login in a terminal.",
                    "Войдите через gh auth login в терминале.",
                )
            "403" in error || "404" in error || "FORBIDDEN" in error || "NOT_FOUND" in error ->
                tr(
                    "Check repository, branch and GitHub permissions.",
                    "Проверьте репозиторий, ветку и права на GitHub.",
                )
            "409" in error || "422" in error || "405" in error ->
                tr(
                    "GitHub rejected the operation. Refresh and check the branch rules.",
                    "GitHub отклонил операцию. Обновите данные и проверьте правила ветки.",
                )
            else ->
                tr(
                    "No valid GitHub response. Check the network and refresh before retrying.",
                    "Нет ответа от GitHub. Проверьте сеть и обновите данные перед повтором.",
                )
        }
    )

/** Use the user's gh session. Neither credentials nor user text crosses the argument list. */
internal class GithubApi(private val processes: ProcessLauncher, private val home: Path) {
    fun call(
        cancel: Cancel,
        path: String,
        data: Any? = null,
        method: String = "POST",
    ): JsonElement {
        cancel.check()
        val command =
            listOf("gh", "api", "--hostname", "github.com", path) +
                if (data != null) listOf("--method", method, "--input", "-") else emptyList()
        val process =
            try {
                processes.startSeparate(
                    command,
                    mapOf(
                        "GH_PROMPT_DISABLED" to "1",
                        "GH_NO_UPDATE_NOTIFIER" to "1",
                        "GH_DEBUG" to "",
                    ),
                    home,
                )
            } catch (e: IOException) {
                throw PullProblem(
                    tr(
                        "Install GitHub CLI (gh) and restart the IDE.",
                        "Установите GitHub CLI (gh) и перезапустите IDE.",
                    )
                )
            }
        val stop = Runnable { process.destroyForcibly() }
        cancel.onCancel(stop)
        try {
            val limit = 12 * 1024 * 1024
            val output =
                java.util.concurrent.FutureTask { process.inputStream.readNBytes(limit + 1) }
            val error = java.util.concurrent.FutureTask { process.errorStream.readNBytes(65536) }
            Thread.startVirtualThread(output)
            Thread.startVirtualThread(error)
            val input =
                java.util.concurrent.FutureTask {
                    process.outputStream.use {
                        if (data != null) it.write(Gson().toJson(data).toByteArray())
                    }
                }
            Thread.startVirtualThread(input)
            if (!process.waitFor(40, TimeUnit.SECONDS))
                throw PullProblem(
                    tr(
                        "GitHub timed out. Refresh before retrying.",
                        "GitHub не ответил вовремя. Перед повтором обновите данные.",
                    )
                )
            cancel.check()
            if (process.exitValue() != 0)
                throw githubProblem(String(error.get(2, TimeUnit.SECONDS), Charsets.UTF_8))
            input.get(2, TimeUnit.SECONDS)
            val bytes = output.get(2, TimeUnit.SECONDS)
            if (bytes.size > limit)
                throw PullProblem(
                    tr(
                        "Response too large. Open on GitHub.",
                        "Слишком большой ответ. Откройте на GitHub.",
                    )
                )
            val json = JsonParser.parseString(String(bytes, Charsets.UTF_8))
            if (json.isJsonObject && json.asJsonObject.has("errors"))
                throw githubProblem(json.asJsonObject["errors"].toString())
            return json
        } finally {
            cancel.remove(stop)
            if (process.isAlive) process.destroyForcibly()
        }
    }
}

internal fun JsonObject.child(key: String) =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()

internal fun JsonObject.text(key: String) =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

internal fun JsonObject.nodes() =
    getAsJsonArray("nodes")?.mapNotNull { it.takeIf { it.isJsonObject }?.asJsonObject }.orEmpty()

internal fun JsonObject.total() = text("totalCount").toIntOrNull() ?: 0
