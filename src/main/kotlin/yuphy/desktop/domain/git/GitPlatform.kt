// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import java.net.URI
import java.net.URLEncoder
import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy

internal enum class PlatformMode {
    GIT,
    WEB,
    GITHUB;

    fun label() =
        when (this) {
            GIT -> "Git"
            WEB -> tr("Git + Web", "Git + веб")
            GITHUB -> "GitHub CLI"
        }
}

internal enum class WebPage {
    REPOSITORY,
    BRANCH,
    COMMIT,
    COMPARE,
    LIST,
    CREATE,
    REQUEST;

    fun label() =
        when (this) {
            REPOSITORY -> tr("Repository", "Репозиторий")
            BRANCH -> tr("Branch", "Ветка")
            COMMIT -> tr("Commit", "Коммит")
            COMPARE -> tr("Compare", "Сравнение")
            LIST -> tr("Pull requests", "Список PR")
            CREATE -> tr("New PR form", "Форма создания PR")
            REQUEST -> tr("PR by number", "PR по номеру")
        }
}

private fun String.plain() =
    isNotBlank() &&
        length <= 2048 &&
        none { it.isISOControl() || it.category == CharCategory.FORMAT || it == '\\' } &&
        !Secrecy.hasSecret(this) &&
        Secrecy.mask(this) == this

/** Keep the SSH user for Git only. The browser origin is always configured separately. */
@ConsistentCopyVisibility
internal data class GitEndpoint
private constructor(
    val address: String,
    val ssh: Boolean,
    val host: String,
    val groups: List<String>,
    val repository: String,
) {
    val display
        get() =
            (if (ssh) "SSH" else "HTTPS") +
                " · " +
                host +
                "/" +
                (groups + repository).joinToString("/")

    companion object {
        fun parse(raw: String): GitEndpoint? =
            runCatching {
                    require(
                        raw.plain() &&
                            raw.none { it.isWhitespace() || it in "?#" } &&
                            !raw.startsWith("-")
                    )
                    val scp = Regex("""(?:[\w.-]+@)?[\w.-]+:.+""").matches(raw) && "://" !in raw
                    if (scp)
                        require(
                            !Regex("(?i)^(file|http|https|git|ssh|ext|ftp|[a-z]):")
                                .containsMatchIn(raw) && "::" !in raw
                        )
                    val url = URI(if (scp) "ssh://" + raw.replaceFirst(':', '/') else raw)
                    val ssh = url.scheme == "ssh"
                    require(
                        (ssh || url.scheme == "https") &&
                            !url.host.isNullOrBlank() &&
                            url.host.first() != '-'
                    )
                    require(url.port == -1 || url.port in 1..65535)
                    require(
                        url.rawUserInfo == null ||
                            ssh && url.rawUserInfo.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]*"))
                    )
                    val path = url.path.trim('/').removeSuffix(".git")
                    require(
                        path.plain() &&
                            path.none { it in "%?#" } &&
                            !url.rawPath.contains("%2f", true)
                    )
                    val parts = path.split('/')
                    require(parts.all { it.isNotBlank() && it != "." && it != ".." })
                    GitEndpoint(
                        raw,
                        ssh,
                        url.host + if (url.port > 0) ":" + url.port else "",
                        parts.dropLast(1),
                        parts.last(),
                    )
                }
                .getOrNull()
    }
}

internal data class PlatformProfile(
    val mode: PlatformMode = PlatformMode.GIT,
    val name: String = "",
    val remote: String = "",
    val target: String = "",
    val origin: String = "",
    val patterns: Map<WebPage, String> = emptyMap(),
    val refresh: Boolean = false,
    val ai: Boolean = false,
    val identity: String = "",
)

internal data class LinkValues(
    val endpoint: GitEndpoint,
    val branch: String = "",
    val target: String = "",
    val head: String = "",
    val task: String = "",
    val number: Int? = null,
)

internal val unsafeLink
    get() =
        tr(
            "Check the HTTPS site, template and required fields.",
            "Проверьте HTTPS-адрес, шаблон и обязательные поля.",
        )

/** Never let a remote, branch, or pasted note choose a browser destination. */
internal class PlatformLinks(profile: PlatformProfile) {
    private val base = profile.origin.trimEnd('/')
    private val site = runCatching { URI(base) }.getOrNull()
    private val templates = profile.patterns

    init {
        require(
            base.plain() &&
                site != null &&
                site.scheme == "https" &&
                site.rawUserInfo == null &&
                site.host != null &&
                (site.port == -1 || site.port in 1..65535) &&
                site.rawPath.isEmpty() &&
                site.rawQuery == null &&
                site.rawFragment == null &&
                !site.rawAuthority.endsWith(':')
        ) {
            unsafeLink
        }
    }

    fun trusted(address: String): String {
        val url = runCatching { URI(address) }.getOrNull()
        require(
            address.plain() &&
                url != null &&
                url.scheme == "https" &&
                url.rawAuthority == site?.rawAuthority &&
                url.rawUserInfo == null &&
                !url.rawPath.startsWith("//") &&
                url.path.split('/').none { it == ".." || it == "." } &&
                url.path.plain() &&
                !url.path.startsWith("//") &&
                url.rawFragment == null &&
                !Regex("""(?i)%(?:0[a-d]|00|25|5c)""").containsMatchIn(address)
        ) {
            unsafeLink
        }
        for (pair in url.query.orEmpty().split('&')) {
            val name = pair.substringBefore('=')
            require(
                !Regex(
                        "(?i)(token|secret|pass|key|auth|credential|redirect|return|next|url|sig|code|session)"
                    )
                    .containsMatchIn(name) &&
                    !pair.contains("://") &&
                    !pair.substringAfter('=').startsWith("//") &&
                    pair.none { it.isISOControl() }
            ) {
                unsafeLink
            }
        }
        return url.toASCIIString()
    }

    private fun encode(value: String): String {
        require(value.plain() && value != "." && value != "..") { unsafeLink }
        return URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")
    }

    fun expand(page: WebPage, data: LinkValues): String {
        val pattern =
            templates[page].orEmpty().ifBlank { if (page == WebPage.REPOSITORY) "/" else "" }
        require(pattern.plain()) { unsafeLink }
        val template = pattern.replace("https://{host}/", "$base/")
        val absolute = if (template.startsWith("/")) base + template else template
        require(absolute.startsWith("$base/")) { unsafeLink }
        val query = absolute.indexOf('?')
        val address =
            Regex("""\{([A-Za-z]+)}""").replace(absolute) { match ->
                val endpoint = data.endpoint
                when (match.groupValues[1]) {
                    "host" -> encode(checkNotNull(site).rawAuthority)
                    "project" -> encode(endpoint.groups.firstOrNull().orEmpty())
                    "namespace" -> {
                        require(endpoint.groups.isNotEmpty()) { unsafeLink }
                        if (query >= 0 && match.range.first > query)
                            encode(endpoint.groups.joinToString("/"))
                        else endpoint.groups.joinToString("/") { encode(it) }
                    }
                    "repository" -> encode(endpoint.repository)
                    "sourceBranch" -> encode(data.branch)
                    "targetBranch" -> encode(data.target)
                    "commit" -> encode(data.head)
                    "taskId" -> encode(data.task)
                    "prId" -> encode(data.number?.takeIf { it > 0 }?.toString().orEmpty())
                    else -> throw IllegalArgumentException(unsafeLink)
                }
            }
        return trusted(address)
    }
}
