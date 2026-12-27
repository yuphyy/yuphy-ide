// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Instant
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GitEndpoint

internal fun connectionFailure(raw: String): String {
    val error = raw.lowercase()
    return when {
        "certificate" in error || "ssl" in error || "tls" in error ->
            tr(
                "Check the corporate certificate and trust chain.",
                "Проверьте корпоративный сертификат и цепочку доверия.",
            )
        "host key" in error || "host identification" in error ->
            tr(
                "Verify the SSH server fingerprint with your administrator.",
                "Сверьте отпечаток SSH-сервера с администратором.",
            )
        "publickey" in error ->
            tr(
                "Check your SSH key, agent and repository permissions.",
                "Проверьте SSH-ключ, агент и доступ к репозиторию.",
            )
        "protected" in error || "rejected" in error ->
            tr(
                "Push refused. Check branch rules and new commits.",
                "Сервер отклонил отправку. Проверьте защиту ветки и новые коммиты.",
            )
        listOf("denied", "authentication", "403", "username", "not found", "401", "password").any {
            it in error
        } ->
            tr(
                "Check the repository, permissions and Git sign-in.",
                "Проверьте репозиторий, права и вход в Git.",
            )
        listOf("resolve", "timed out", "connect", "network", "route").any { it in error } ->
            tr(
                "Server unavailable. Check the network, VPN and address.",
                "Сервер недоступен. Проверьте сеть, VPN и адрес.",
            )
        else ->
            tr(
                "Git did not confirm the operation. Check the repository and refresh.",
                "Git не подтвердил операцию. Проверьте репозиторий и обновите данные.",
            )
    }
}

/** Git can rewrite a literal push URL again even after remote get-url --push. */
private fun TaskTrees.unchangedPushUrl(dir: Path, url: String): Boolean {
    val rules = result(dir, "config", "-z", "--get-regexp", "^url[.].*[.]pushinsteadof$")
    if (rules.code() == 1) return rules.text().isEmpty() && rules.err().isEmpty()
    return rules.ok() &&
        rules
            .text()
            .split('\u0000')
            .filter { it.isNotEmpty() }
            .none { url.startsWith(it.substringAfter('\n', "")) }
}

/** Do not forward Git or server diagnostics, which can contain credential helper output. */
internal fun TaskTrees.exchange(
    dir: Path,
    endpoint: GitEndpoint,
    command: String,
    flags: List<String>,
    vararg tail: String,
): String {
    val url = endpoint.address
    requirePlatform(
        run(dir, "ls-remote", "--get-url", "--", url) == url &&
            (command != "push" || unchangedPushUrl(dir, url)),
        tr(
            "Git rewrites this address. Check the destination.",
            "Git подменяет адрес. Проверьте назначение.",
        ),
    )
    val response =
        result(
            dir,
            "-c",
            "protocol.allow=never",
            "-c",
            "protocol.ssh.allow=always",
            "-c",
            "protocol.https.allow=always",
            "-c",
            "http.followRedirects=false",
            "-c",
            "push.pushOption=",
            "-c",
            "fetch.prune=false",
            command,
            *flags.toTypedArray(),
            "--",
            url,
            *tail,
        )
    if (!response.ok()) throw PullProblem(connectionFailure(response.err()))
    return response.text()
}

internal fun TaskTrees.cloneProject(
    raw: String,
    parent: Path,
    folder: String,
    confirmed: Boolean,
): Path {
    val endpoint =
        GitEndpoint.parse(raw)
            ?: throw PullProblem(
                tr("Use SSH or HTTPS without a password.", "Укажите SSH или HTTPS без пароля.")
            )
    requirePlatform(
        confirmed &&
            folder.length in 1..120 &&
            folder == folder.trim() &&
            !folder.endsWith('.') &&
            folder.lowercase() != ".git" &&
            folder.none { it.isISOControl() || it in "/\\:*?\"<>|" }
    )
    val root = parent.toRealPath()
    val target = root.resolve(folder).normalize()
    requirePlatform(
        target.parent == root &&
            !target.startsWith(app.taskRoot) &&
            Files.notExists(target, NOFOLLOW_LINKS),
        tr(
            "Choose a new folder outside the managed task directories.",
            "Выберите новую папку вне рабочих деревьев задач.",
        ),
    )
    exchange(root, endpoint, "clone", listOf("--no-recurse-submodules", "--no-local"), folder)
    requirePlatform(
        target.toRealPath() == target &&
            Path.of(run(target, "rev-parse", "--show-toplevel")).toRealPath() == target
    )
    return target
}

internal data class PublicationFacts(
    val source: String?,
    val target: String?,
    val time: String,
    val contained: Boolean?,
    val ahead: Int?,
    val behind: Int?,
)

internal data class Transfer(
    val server: GitServer,
    val branch: String,
    val local: String,
    val incoming: String,
)

internal fun PlatformRepository.remoteHead(url: GitEndpoint, branch: String): String? {
    requirePlatform(
        branch.isNotBlank() && git.result(root, "check-ref-format", "refs/heads/$branch").ok()
    )
    val ref = "refs/heads/$branch"
    val text = git.exchange(root, url, "ls-remote", listOf("--heads", "--refs"), ref).trimEnd()
    if (text.isEmpty()) return null
    val head = text.substringBefore('\t')
    requirePlatform(text == "$head\t$ref" && head.matches(Regex("[0-9a-f]{40}([0-9a-f]{24})?")))
    return head
}

internal fun PlatformRepository.facts(
    state: PlatformSnapshot,
    source: String,
    target: String,
    head: String,
): PublicationFacts {
    val server = verify(state)
    val published = server.push?.let { remoteHead(it, source) }
    val destination = remoteHead(server.fetch, target)
    val contains =
        destination?.let {
            when (git.result(root, "merge-base", "--is-ancestor", head, it).code()) {
                0 -> true
                1 -> false
                else -> null
            }
        }
    val distance =
        published?.let {
            git.result(root, "rev-list", "--left-right", "--count", "$head...$it")
                .takeIf { it.ok() }
                ?.text()
                ?.trim()
                ?.split('\t')
        }
    return PublicationFacts(
        published,
        destination,
        Instant.now().toString(),
        contains,
        distance?.firstOrNull()?.toIntOrNull(),
        distance?.getOrNull(1)?.toIntOrNull(),
    )
}

internal fun PlatformRepository.fetch(state: PlatformSnapshot): Transfer {
    val server = verify(state)
    val branch = state.profile.target
    val local = branch(branch)
    val there =
        remoteHead(server.fetch, branch)
            ?: throw PullProblem(tr("No such branch on the server.", "На сервере нет такой ветки."))
    val tracking = "refs/remotes/" + server.name + "/" + branch
    requirePlatform(
        git.result(root, "check-ref-format", tracking).ok() &&
            !git.result(root, "symbolic-ref", "-q", tracking).ok()
    )
    git.exchange(
        root,
        server.fetch,
        "fetch",
        listOf("--no-tags", "--no-recurse-submodules", "--no-write-fetch-head"),
        "refs/heads/$branch:$tracking",
    )
    requirePlatform(git.run(root, "rev-parse", "--verify", tracking) == there)
    return Transfer(server, branch, local, there)
}

internal fun PlatformRepository.advance(
    state: PlatformSnapshot,
    plan: Transfer,
    confirmed: Boolean,
) {
    requirePlatform(
        confirmed &&
            plan.server == verify(state) &&
            plan.branch == state.profile.target &&
            remoteHead(plan.server.fetch, plan.branch) == plan.incoming
    )
    requirePlatform(
        git.result(root, "merge-base", "--is-ancestor", plan.local, plan.incoming).ok(),
        tr(
            "Branches diverged. Compare them in Git Flow.",
            "Ветки разошлись. Сравните их в Git Flow.",
        ),
    )
    git.idle(root)
    git.clean(root)
    requirePlatform(git.branch(root) == plan.branch && git.head(root) == plan.local)
    git.run(root, "merge", "--ff-only", "--no-autostash", "--no-overwrite-ignore", plan.incoming)
    requirePlatform(git.head(root) == plan.incoming)
}
