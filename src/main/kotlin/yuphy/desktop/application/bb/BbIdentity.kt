// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel

/** Read-only inventory. Never resolve a machine by its human-readable name. */
internal class BbIdentity(private val client: BbClient, private val cancel: Cancel) {
    data class Folder(val project: String, val id: String)

    data class Instance(val server: String, val cli: String, val version: String)

    private fun ask(vararg command: String): JsonElement {
        cancel.check()
        return client.ask(*command, seconds = 8).also { cancel.check() }
    }

    fun instance(): Instance {
        cancel.check()
        val cli = version(client.version(8))
        val server = serverId()
        val running = version(ask("settings", "version").asJsonObject.field("currentVersion"))
        return Instance(server, cli, running)
    }

    fun serverId() = id(ask("status").asJsonObject.field("serverId"))

    fun connected(host: String) {
        val machine =
            ask("machine", "list")
                .asJsonArray
                .singleOrNull { it.asJsonObject.field("id") == id(host) }
                ?.asJsonObject
        check(
            machine != null &&
                machine.field("type") == "persistent" &&
                machine.field("status") == "connected"
        ) {
            tr(
                "Reconnect the registered bb machine and check its ID.",
                "Подключите зарегистрированный компьютер bb и проверьте его ID.",
            )
        }
    }

    fun folder(host: String, project: String, path: String, branch: String): Folder {
        val rows =
            ask(
                    "environment",
                    "list",
                    "--host",
                    id(host),
                    "--status",
                    "ready",
                    "--limit",
                    LIMIT.toString(),
                )
                .asJsonArray
        check(rows.size() < LIMIT) {
            tr(
                "The bb environment list may be incomplete.",
                "Список окружений bb может быть неполным.",
            )
        }
        val selected = select(rows, host, project, path, branch)
        // Project folders can grant access outside the worktree even when additionalPaths is empty.
        val extras = ask("project", "folder", "list", selected.project, "--host", host)
        check(extras.isJsonArray && extras.asJsonArray.size() == 0) {
            tr(
                "Use a bb project with no extra folders on this machine.",
                "Выберите проект bb без дополнительных папок на этом компьютере.",
            )
        }
        return selected
    }

    fun verifyRoot(folder: Folder, path: String) =
        root(ask("environment", "repos", folder.id).asJsonObject, path)

    companion object {
        private const val LIMIT = 100
        private val identifier = Regex("[A-Za-z0-9][A-Za-z0-9_.:-]{0,159}")

        private fun id(s: String) =
            s.also {
                check(identifier.matches(it)) {
                    tr("bb did not confirm the ID.", "bb не подтвердил идентификатор.")
                }
            }

        private fun version(value: String) =
            value.trim().removePrefix("v").also {
                check(Regex("0[.](51|52)[.][0-9]+").matches(it)) {
                    tr(
                        "Check the bb CLI and server versions. This check supports 0.51 and 0.52.",
                        "Сверьте версии команды и сервера bb. Проверка поддерживает 0.51 и 0.52.",
                    )
                }
            }

        private fun JsonObject.field(key: String): String =
            get(key)
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString
                .orEmpty()

        private fun JsonObject.flag(key: String, expected: Boolean) =
            get(key)?.let {
                it.isJsonPrimitive && it.asJsonPrimitive.isBoolean && it.asBoolean == expected
            } == true

        fun readyWorktree(entry: JsonObject) =
            entry.field("status") == "ready" &&
                entry.field("hostLifecycle") == "active" &&
                (entry.get("lifecycle") as? JsonObject)?.field("phase") == "active" &&
                entry.flag("isGitRepo", true) &&
                entry.flag("isWorktree", true) &&
                (entry.get("additionalPaths") as? JsonArray)?.size() == 0

        fun select(
            rows: JsonArray,
            host: String,
            project: String,
            path: String,
            branch: String,
        ): Folder {
            val entry =
                rows
                    .map { it.asJsonObject }
                    .singleOrNull {
                        it.field("hostId") == id(host) &&
                            it.field("path") == path &&
                            (project.isEmpty() || it.field("projectId") == project)
                    }
            check(entry != null && entry.field("branchName") == branch && readyWorktree(entry)) {
                tr(
                    "Check that the bb machine is active and has one active, ready environment for this folder and branch without extra folders.",
                    "Проверьте, что компьютер bb активен и для этой папки и ветки есть одно активное готовое окружение без других папок.",
                )
            }
            return Folder(id(entry.field("projectId")), id(entry.field("id")))
        }

        fun root(result: JsonObject, path: String) {
            val main = result.getAsJsonArray("repos")?.singleOrNull()?.asJsonObject
            check(
                result.flag("truncated", false) &&
                    main != null &&
                    main.field("source") == "main" &&
                    main.field("path") == path &&
                    main.field("rootPath") == path
            ) {
                tr(
                    "bb must confirm this folder as the only Git root.",
                    "bb должен подтвердить эту папку как единственный корень Git.",
                )
            }
        }
    }
}
