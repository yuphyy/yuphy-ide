// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import java.net.URI
import java.net.URLEncoder

/** Pages of a git server that open in a browser. */
object ReviewPage {
    /**
     * "git@host:team/shop.git" as an address for a browser, without a name and a password that may
     * stand in it.
     */
    fun repository(remote: String): String? {
        val t = remote.trim().removeSuffix("/").removeSuffix(".git")
        val scp = Regex("^(?:[^@/\\s]+@)?([A-Za-z0-9.-]+):(?!/)(.+)$").matchEntire(t)
        if (scp != null && "://" !in t && scp.groupValues[1].length > 1)
            return "https://${scp.groupValues[1]}/${scp.groupValues[2]}"
        val u = runCatching { URI.create(t) }.getOrNull() ?: return null
        val path = u.path?.trimEnd('/') ?: return null
        if (u.host == null || path.length < 2) return null
        return when (u.scheme) {
            "http",
            "https" -> "${u.scheme}://${u.host}${if (u.port > 0) ":" + u.port else ""}$path"
            "ssh",
            "git" -> "https://${u.host}$path"
            else -> null
        }
    }

    /**
     * The page where a review is asked. An unknown server may name it itself when it gets a branch.
     */
    fun request(web: String?, branch: String, into: String, said: String): String? {
        val host =
            web?.let { runCatching { URI.create(it).host }.getOrNull() }?.lowercase() ?: return null
        fun e(s: String) = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20")
        fun path(s: String) = s.split('/').joinToString("/") { e(it) }
        // the words of a server are not trusted further than its own pages
        val own =
            said
                .lines()
                .filter { it.startsWith("remote:") }
                .flatMap { Regex("https?://\\S+").findAll(it).map { m -> m.value }.toList() }
                .firstOrNull { l ->
                    runCatching { URI.create(l).host }.getOrNull()?.lowercase() == host
                }
        return when {
            "github" in host -> "$web/compare/${path(into)}...${path(branch)}?expand=1"
            "gitlab" in host || own?.contains("/-/merge_requests/") == true ->
                "$web/-/merge_requests/new?merge_request%5Bsource_branch%5D=${e(branch)}&merge_request%5Btarget_branch%5D=${e(into)}"
            host == "bitbucket.org" -> "$web/pull-requests/new?source=${e(branch)}&dest=${e(into)}"
            "gitea" in host || "forgejo" in host || host == "codeberg.org" ->
                "$web/compare/${path(into)}...${path(branch)}"
            else -> own
        }
    }
}
