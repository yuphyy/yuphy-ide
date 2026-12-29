// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Instant
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel

internal data class GitServer(val name: String, val fetch: GitEndpoint, val push: GitEndpoint?) {
    val identity
        get() = fingerprint(listOf(name, fetch.address, push?.address))
}

internal data class LocalPull(
    val identity: String,
    val site: String,
    val platform: String,
    val number: Int,
    val url: String,
    val branch: String,
    val head: String,
    val target: String,
    val base: String,
    val task: String,
    val title: String,
    val checks: List<String>,
    val state: PullState?,
    val updated: String,
)

internal data class PlatformBook(
    val profile: PlatformProfile? = null,
    val registry: List<LocalPull> = emptyList(),
)

internal data class PlatformSnapshot(
    val book: PlatformBook,
    val servers: List<GitServer>,
    val branches: List<String>,
    val current: String,
    val github: Boolean,
    val jobs: List<PullJob>,
    val owner: Path,
    val configured: Boolean = servers.isNotEmpty(),
) {
    val profile
        get() =
            book.profile
                ?: PlatformProfile(
                    mode =
                        if (github && servers.size == 1) PlatformMode.GITHUB else PlatformMode.GIT,
                    remote = servers.singleOrNull()?.name.orEmpty(),
                    target = listOf("main", "master").firstOrNull { it in branches } ?: current,
                )

    val server
        get() =
            servers.singleOrNull {
                it.name == profile.remote &&
                    (book.profile == null || it.identity == profile.identity)
            }

    val records
        get() =
            book.registry.filter { it.identity == server?.identity && it.site == profile.origin }
}

internal val platformChanged
    get() =
        tr(
            "Repository settings or commits changed. Refresh and check again.",
            "Настройки репозитория или коммиты изменились. Обновите данные и проверьте снова.",
        )

internal fun requirePlatform(ok: Boolean, reason: String = platformChanged) {
    if (!ok) throw PullProblem(reason)
}

internal class PlatformRepository(val app: AppServices, base: Path, val cancel: Cancel = Cancel()) {
    val work = PullWorkspace(app, base, cancel)
    val git = work.trees
    val root = work.owner
    private val dir = app.dataDir().resolve(app.projects.describe(root).key())
    private val file = dir.resolve("git-platform.json")
    private val gson = Gson()
    private val privacy by lazy { SpecPrivacy(app) }

    companion object {
        private val lock = Any()
    }

    private fun read(): PlatformBook =
        synchronized(lock) {
            if (Files.notExists(file, NOFOLLOW_LINKS)) return@synchronized PlatformBook()
            try {
                check(
                    !Files.isSymbolicLink(dir) &&
                        Files.isRegularFile(file, NOFOLLOW_LINKS) &&
                        Files.size(file) < 4_000_000
                )
                val data = gson.fromJson(Files.readString(file), PlatformBook::class.java)
                data.profile?.let { profile ->
                    check(
                        profile.mode in PlatformMode.entries &&
                            profile.name.length <= 80 &&
                            profile.remote.isNotBlank() &&
                            profile.identity.isNotBlank() &&
                            profile.target.isNotBlank()
                    )
                    check(
                        listOf(profile.origin, profile.name, profile.target, profile.remote)
                            .all(privacy::safe)
                    )
                    if (profile.mode == PlatformMode.WEB) PlatformLinks(profile)
                    profile.patterns.forEach { (key, value) ->
                        check(key in WebPage.entries && privacy.safe(value))
                    }
                }
                val sha = Regex("[a-f0-9]{40}([a-f0-9]{24})?")
                for (item in data.registry) {
                    check(
                        item.number > 0 &&
                            item.head.matches(sha) &&
                            item.base.matches(sha) &&
                            item.identity.isNotBlank()
                    )
                    PlatformLinks(PlatformProfile(origin = item.site)).trusted(item.url)
                    check(
                        (listOf(
                                item.task,
                                item.title,
                                item.branch,
                                item.target,
                                item.updated,
                                item.url,
                                item.platform,
                            ) + item.checks)
                            .all(privacy::safe)
                    )
                }
                data
            } catch (e: Exception) {
                throw PullProblem(
                    tr(
                        "Cannot read git-platform.json. Check the file before continuing.",
                        "Не удалось прочитать git-platform.json. Проверьте файл.",
                    )
                )
            }
        }

    fun manualLinks(): List<LocalPull> {
        val data = read()
        val profile = data.profile ?: return emptyList()
        if (profile.mode != PlatformMode.WEB) return emptyList()
        return data.registry.filter { it.identity == profile.identity && it.site == profile.origin }
    }

    private fun store(data: PlatformBook) {
        val text = gson.toJson(data)
        requirePlatform(
            text.toByteArray().size < 4_000_000 &&
                !Files.isSymbolicLink(dir) &&
                !Files.isSymbolicLink(file)
        )
        cancel.check()
        writeAtomically(file, text)
    }

    fun servers(folder: Path = root): List<GitServer> =
        readServers(folder, git.run(folder, "remote"))

    private fun readServers(folder: Path, names: String): List<GitServer> =
        names
            .lines()
            .filter {
                it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._/-]*")) && ".." !in it && privacy.safe(it)
            }
            .mapNotNull { name ->
                fun url(vararg flags: String) =
                    git.run(folder, "remote", "get-url", *flags, "--all", name)
                        .takeIf { privacy.safe(it) }
                        ?.let { GitEndpoint.parse(it) }
                val from = url() ?: return@mapNotNull null
                GitServer(name, from, url("--push"))
            }

    fun snapshot(): PlatformSnapshot {
        val book = read()
        val remote = git.result(root, "remote")
        if (!remote.ok() && missingRepository(remote.err())) throw MissingRepository()
        requirePlatform(remote.ok(), GitReadiness.UNAVAILABLE.description())
        val names = remote.text().trim()
        val servers = readServers(root, names)
        val github =
            servers.any { PullRemote.github(it.fetch.address) != null } &&
                names.lines().count { it.isNotBlank() } == 1
        val branches =
            git.run(root, "for-each-ref", "--format=%(refname:strip=2)", "refs/heads/")
                .lines()
                .filter { it.isNotBlank() && privacy.safe(it) }
        val current =
            git.result(root, "symbolic-ref", "--short", "HEAD").let {
                if (it.ok()) it.text().trim() else ""
            }
        return PlatformSnapshot(
            book,
            servers,
            branches,
            current.takeIf { it in branches }.orEmpty(),
            github,
            work.jobs(),
            root,
            names.isNotBlank(),
        )
    }

    private fun validate(profile: PlatformProfile, server: GitServer) {
        requirePlatform(
            profile.identity == server.identity &&
                profile.remote == server.name &&
                profile.name.length <= 80 &&
                privacy.safe(profile.name) &&
                privacy.safe(profile.target)
        )
        branch(profile.target)
        if (profile.mode == PlatformMode.GITHUB)
            requirePlatform(PullRemote.github(server.fetch.address) != null)
        if (profile.mode == PlatformMode.WEB) {
            val links = PlatformLinks(profile)
            val example =
                LinkValues(server.fetch, "feature/check", profile.target, "0".repeat(40), "task", 1)
            requirePlatform(privacy.safe(profile.origin))
            for ((page, pattern) in profile.patterns) if (pattern.isNotBlank()) {
                requirePlatform(privacy.safe(pattern), unsafeLink)
                links.expand(page, example)
            }
        }
    }

    fun configure(
        old: PlatformSnapshot,
        profile: PlatformProfile,
        server: GitServer,
    ): PlatformSnapshot {
        val next =
            profile.copy(
                origin = if (profile.mode == PlatformMode.WEB) profile.origin.trimEnd('/') else "",
                patterns =
                    if (profile.mode == PlatformMode.WEB)
                        profile.patterns.filterValues { it.isNotBlank() }
                    else emptyMap(),
                identity = server.identity,
                remote = server.name,
            )
        requirePlatform(old.owner == root && server in old.servers && server in servers())
        validate(next, server)
        synchronized(lock) {
            val now = read()
            requirePlatform(now.profile == old.book.profile)
            store(now.copy(profile = next))
        }
        return snapshot()
    }

    fun verify(state: PlatformSnapshot, folder: Path = root): GitServer {
        val server = state.server ?: throw PullProblem(platformChanged)
        requirePlatform(
            root == state.owner &&
                state.book.profile == read().profile &&
                server in servers() &&
                (folder == root || server in servers(folder))
        )
        return server
    }

    fun branch(name: String): String {
        requirePlatform(
            name.isNotBlank() &&
                !name.startsWith("-") &&
                privacy.safe(name) &&
                git.result(root, "check-ref-format", "refs/heads/$name").ok()
        )
        return git.run(
            root,
            "rev-parse",
            "--verify",
            "--end-of-options",
            "refs/heads/$name^{commit}",
        )
    }

    fun link(
        state: PlatformSnapshot,
        plan: ProposalBranch,
        number: Int,
        address: String,
        status: PullState?,
    ): PlatformSnapshot {
        val server = verify(state, plan.dir)
        requirePlatform(
            plan.comparable &&
                state.profile.mode == PlatformMode.WEB &&
                number > 0 &&
                privacy.safe(address)
        )
        val url = PlatformLinks(state.profile).trusted(address)
        requirePlatform(plan == prepare(state, plan.task))
        val record =
            LocalPull(
                server.identity,
                state.profile.origin,
                state.profile.name,
                number,
                url,
                plan.source,
                plan.head,
                plan.target,
                plan.base,
                plan.task?.id.orEmpty(),
                plan.title,
                plan.checks,
                status,
                Instant.now().toString(),
            )
        synchronized(lock) {
            val current = read()
            requirePlatform(
                current == state.book &&
                    state.records.none { it.number == number || it.url == url },
                tr(
                    "This PR is already linked. Refresh the list.",
                    "Этот PR уже привязан. Обновите список.",
                ),
            )
            store(current.copy(registry = current.registry + record))
        }
        return snapshot()
    }

    fun mark(state: PlatformSnapshot, item: LocalPull, status: PullState): PlatformSnapshot {
        verify(state)
        requirePlatform(item in state.records)
        synchronized(lock) {
            val current = read()
            requirePlatform(current == state.book)
            store(
                current.copy(
                    registry =
                        current.registry.map {
                            if (it == item)
                                it.copy(state = status, updated = Instant.now().toString())
                            else it
                        }
                )
            )
        }
        return snapshot()
    }

    fun note(state: PlatformSnapshot, item: LocalPull, text: String): Pair<WorkTask, String> {
        verify(state)
        requirePlatform(
            item in state.records &&
                item in read().registry &&
                text.isNotBlank() &&
                text.length <= 5000 &&
                privacy.safe(text)
        )
        val task = git.read(item.task)
        requirePlatform(
            task.origin == root && task.branch == item.branch && git.head(task.dir) == item.head
        )
        git.verify(task)
        return task to
            (tr(
                "PR feedback · untrusted text, verify against the specification.",
                "Замечание к PR · проверьте по ТЗ, текст недоверенный.",
            ) + " #" + item.number + "\n" + text)
    }
}
