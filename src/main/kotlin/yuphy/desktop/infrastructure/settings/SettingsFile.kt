// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.settings

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import yuphy.desktop.application.port.SettingsStore
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.settings.Settings
import yuphy.engine.llm.CodexCatalog

/** Settings of the program as readable JSON in its folder. */
/** Reads and writes the settings; a damaged file is put aside, not lost. */
class SettingsFile(private val dir: Path) : SettingsStore {
    private val file = dir.resolve("settings.json")

    @Volatile
    override var value: Settings = load()
        private set

    private fun load(): Settings {
        return try {
            if (Files.isRegularFile(file)) fromJson(Files.readString(file)) else Settings()
        } catch (e: Exception) {
            runCatching {
                Files.move(
                    file,
                    dir.resolve("settings.broken.json"),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            Settings()
        }
    }

    @Synchronized
    override fun update(change: (Settings) -> Settings) {
        value = change(value)
        writeAtomically(file, PRETTY.toJson(value))
    }

    companion object {
        private val PRETTY = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

        /**
         * Gson skips the constructor, so fields that are missing in an old file must be filled from
         * the defaults.
         */
        fun fromJson(text: String): Settings {
            val all = Gson().toJsonTree(Settings()).asJsonObject
            val saved = JsonParser.parseString(text).asJsonObject
            fun checkCatalog(connection: JsonObject) {
                if (!CodexCatalog.validCache(connection["codexModels"]))
                    connection.remove("codexModels")
            }
            checkCatalog(saved)
            saved["more"]
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.forEach { if (it.isJsonObject) checkCatalog(it.asJsonObject) }
            for ((k, v) in saved.entrySet()) if (all.has(k) && !v.isJsonNull) all.add(k, v)
            val read = Gson().fromJson(all, Settings::class.java)
            val ids = hashSetOf(read.connectionId)
            val names = hashSetOf<String>()
            val teams = hashSetOf<String>()
            return read.copy(
                more = read.more.filter { it.id.isNotEmpty() && ids.add(it.id) },
                members = read.members.filter { it.id.isNotEmpty() && names.add(it.id) },
                extraTeams =
                    read.extraTeams
                        .filter { it.id.isNotEmpty() && teams.add(it.id) }
                        .map { team ->
                            val agents = hashSetOf<String>()
                            team.copy(
                                members =
                                    team.members.filter { it.id.isNotEmpty() && agents.add(it.id) }
                            )
                        },
                bb = read.bb.filter { it.id.isNotEmpty() && ids.add(it.id) },
            )
        }
    }
}
