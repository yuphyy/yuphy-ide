// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.time.Instant
import yuphy.desktop.common.text
import yuphy.desktop.common.tr

/**
 * One limit of an account. [used] is a share in percent and may be over 100; [resets] is a time in
 * milliseconds.
 */
class UsageLimit(
    val label: String,
    val used: Double,
    val resets: Long?,
    val spent: Long?,
    val room: Long?,
)

/**
 * An account of a provider. [state]: "ok", "not_installed", "unauthenticated", "expired" or
 * "error"; [note] is what to do or what went wrong.
 */
class ProviderAccount(
    val name: String,
    val who: String,
    val plan: String,
    val state: String,
    val note: String,
    val limits: List<UsageLimit>,
)

/** Accounts of one computer of bb, or of a pool of accounts. */
class AccountGroup(
    val name: String,
    val connected: Boolean,
    val list: List<ProviderAccount>,
    val problem: String,
)

class BbUsage(val at: Long, val groups: List<AccountGroup>) {
    /**
     * The limits of the providers that work, one line for the bottom of the window: the fullest
     * ones.
     */
    val fullest: UsageLimit?
        get() = groups.flatMap { it.list }.flatMap { it.limits }.maxByOrNull { it.used }

    /** Limits of the account the agent [provider] works with: the first one that has them. */
    fun of(name: String): ProviderAccount? =
        groups
            .flatMap { it.list }
            .filter { it.limits.isNotEmpty() }
            .let { all -> all.firstOrNull { it.name == name } ?: all.firstOrNull() }

    companion object {
        private fun time(s: String): Long? =
            if (s.isEmpty()) null else runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()

        private fun limits(u: JsonObject): List<UsageLimit> =
            (u.get("windows") as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.mapNotNull { w ->
                    val used =
                        w.get("usedPercent")?.takeIf { it.isJsonPrimitive }?.asDouble
                            ?: return@mapNotNull null
                    val cost = w.get("cost") as? JsonObject
                    UsageLimit(
                        label(w.text("label"), w.text("kind"), w.text("model")),
                        used,
                        time(w.text("resetsAt")),
                        cost?.get("usedUsdCents")?.asDouble?.toLong(),
                        cost?.get("limitUsdCents")?.asDouble?.toLong(),
                    )
                } ?: emptyList()

        /** bb names limits in English. */
        fun label(said: String, kind: String = "", model: String = ""): String {
            val what =
                when {
                    kind == "five-hour" ||
                        said.startsWith("Five-hour") ||
                        said.startsWith("5-hour") -> tr("5 hours", "5 часов")
                    kind == "daily" || said.startsWith("Daily") -> tr("A day", "Сутки")
                    kind == "weekly" || said.startsWith("Weekly") -> tr("A week", "Неделя")
                    said.startsWith("Monthly") -> tr("A month", "Месяц")
                    said == "Current session" -> tr("Current session", "Текущая сессия")
                    else -> return said
                }
            val of =
                model.ifEmpty { said.substringAfter(" · ", "") }.replaceFirstChar { it.uppercase() }
            return if (of.isEmpty()) what else "$what · $of"
        }

        private fun account(
            name: String,
            who: String,
            u: JsonObject?,
            sign: String,
            expired: String,
            wrong: String,
        ): ProviderAccount {
            val state = if (u == null) "error" else u.text("status")
            val note =
                when (state) {
                    "ok" -> wrong
                    "unauthenticated" -> sign
                    "expired" -> expired
                    "error" -> (if (u == null) "" else u.text("message")).ifEmpty { wrong }
                    else -> ""
                }
            return ProviderAccount(
                name,
                who.ifEmpty { u?.let { it.text("accountEmail") } ?: "" },
                u?.let { it.text("planLabel") } ?: "",
                state,
                note,
                if (u == null) emptyList() else limits(u),
            )
        }

        /** The answer of the plugin that draws the card of bb. */
        fun card(o: JsonObject): BbUsage =
            BbUsage(
                System.currentTimeMillis(),
                o.getAsJsonArray("machines")
                    .mapNotNull { it as? JsonObject }
                    .map { m ->
                        AccountGroup(
                            m.text("displayName"),
                            m.text("status") != "disconnected",
                            (m.get("providers") as? JsonArray)
                                ?.mapNotNull { it as? JsonObject }
                                ?.map { p ->
                                    account(
                                        p.text("displayName"),
                                        p.text("accountLabel"),
                                        p.get("usage") as? JsonObject,
                                        p.text("signInHint"),
                                        p.text("expiredHint"),
                                        p.text("refreshError"),
                                    )
                                } ?: emptyList(),
                            m.text("error"),
                        )
                    },
            )

        /** The answer of "bb settings usage": providers of one computer by their ids. */
        fun plain(o: JsonObject, names: Map<String, String>): BbUsage =
            BbUsage(
                System.currentTimeMillis(),
                listOf(
                    AccountGroup(
                        "",
                        true,
                        o.entrySet()
                            .filter { it.value is JsonObject }
                            .map { (id, u) ->
                                account(
                                    names[id]?.ifEmpty { null } ?: id,
                                    "",
                                    u.asJsonObject,
                                    "",
                                    "",
                                    "",
                                )
                            },
                        "",
                    )
                ),
            )
    }
}
