// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

private const val ssh = "git@internal.example:team/repo.git"
private const val https = "https://internal.example/team/repo.git"
private const val site = "https://web.example:8443"
private val profile =
    PlatformProfile(
        PlatformMode.WEB,
        "Team Git",
        "origin",
        "main",
        site,
        mapOf(
            WebPage.CREATE to
                "/{namespace}/{repository}/new?source={sourceBranch}&target={targetBranch}"
        ),
    )

/** Exercise Git itself; only the transport is substituted so no test contacts a host. */
private class LocalTransport(private val delegate: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by delegate {
    lateinit var bare: Path
    val transfers = mutableListOf<String>()

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        val op = command.indexOfFirst { it in listOf("ls-remote", "clone", "fetch", "push") }
        if (op < 0 || "--get-url" in command) return delegate.startSeparate(command, env, workDir)
        val uri = command.single { it == ssh || it == https }
        transfers.add(command[op] + " " + uri)
        yes("protocol.allow=never" in command && "http.followRedirects=false" in command)
        val args =
            command.take(op) +
                listOf("-c", "protocol.file.allow=always") +
                command.drop(op).map { if (it == uri) bare.toUri().toASCIIString() else it }
        return delegate.startSeparate(args, env, workDir)
    }

    fun connect(f: TrialFixture): PlatformRepository {
        bare = f.bench.dir.resolve("Server repo.git")
        sh(f.repo, "git", "init", "-q", "--bare", "-b", "main", bare.toString())
        sh(f.repo, "git", "push", "-q", bare.toString(), "main")
        sh(f.repo, "git", "remote", "add", "origin", ssh)
        sh(f.repo, "git", "remote", "set-url", "--push", "origin", https)
        return PlatformRepository(f.app, f.repo)
    }
}

private fun refused(action: () -> Unit) {
    val e = runCatching { action() }.exceptionOrNull()
    yes(
        e is PullProblem || e is IllegalArgumentException || e is IllegalStateException,
        "expected refusal, got $e",
    )
}

internal fun platformTests() {
    test("local Git distinguishes missing and rejected remotes without network access") {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = PlatformRepository(f.app, f.repo)
            yes(!service.snapshot().configured)
            for (url in
                listOf("file:///local", "https://account:password@internal.example/path", ssh)) {
                sh(f.repo, "git", "remote", "add", "bad", url)
                if (url == ssh) sh(f.repo, "git", "remote", "set-url", "--add", "bad", https)
                val result = service.snapshot()
                yes(result.configured && result.servers.isEmpty())
                yes(!result.toString().contains("password"))
                sh(f.repo, "git", "remote", "add", "good", https)
                same("good", service.snapshot().servers.single().name)
                sh(f.repo, "git", "remote", "remove", "good")
                sh(f.repo, "git", "remote", "remove", "bad")
            }
            yes(net.transfers.isEmpty())
        }
    }
    test(
        "Git + Web publishes only a confirmed SHA, verifies the web form and keeps manual PR history separate from Git"
    ) {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = net.connect(f)
            val initial = service.snapshot()
            same(PlatformMode.GIT, initial.profile.mode)
            yes(!initial.profile.ai && !initial.profile.refresh)
            val state = service.configure(initial, profile, initial.server!!)
            val spec =
                Specification("Report", "Export CSV")
                    .addCriterion(Criterion(expected = "One row", method = Method.REVIEW))
            SpecStore(f.app, f.repo).approve(f.a, Outline(spec), null, true)
            val file = f.a.dir.resolve("Мой файл.kt")
            Files.writeString(file, "one\n")
            sh(f.a.dir, "git", "add", ".")
            sh(f.a.dir, "git", "commit", "-qm", "report")
            val plan = service.prepare(state, f.a)
            same("Report", plan.title)
            yes("AC-01" in plan.description && "Мой файл.kt" in plan.description)
            yes(net.transfers.isEmpty() && f.bench.provider.requests.isEmpty())
            refused { service.form(state, plan) }
            val offer = service.previewPush(state, plan)
            same(null, offer.old)
            same(1, offer.commits.size)
            same(listOf("Мой файл.kt"), offer.paths)
            refused { service.push(state, offer, false) }
            yes(net.transfers.none { it.startsWith("push") })
            sh(
                f.repo,
                "git",
                "config",
                "url.https://other.example/.pushInsteadOf",
                "https://unrelated.example/",
            )
            service.push(state, offer, true)
            same(1, net.transfers.count { it == "push $https" })
            same("$site/team/repo/new?source=agent%2Fa&target=main", service.form(state, plan))
            val facts = service.facts(state, plan.source, plan.target, plan.head)
            same(plan.head, facts.source)
            same(false, facts.contained)
            same(0, facts.ahead)
            refused { service.link(state, plan, 7, "https://other.example/pr/7", null) }
            val linked = service.link(state, plan, 7, "$site/pr/7", null)
            same(null, linked.records.single().state)
            refused { service.link(linked, plan, 7, "$site/pr/7", null) }
            val marked = service.mark(linked, linked.records.single(), PullState.OPEN)
            val entry = marked.records.single()
            same(PullState.OPEN, entry.state)
            val rows = TaskCatalog(f.app).rows(f.git, f.repo)
            same(entry, rows.single { it.task == f.a }.manual.single())
            yes(rows.single { it.task == f.b }.manual.isEmpty())
            same(entry, PlatformRepository(f.app, f.a.dir).snapshot().records.single())
            val quote = service.note(marked, entry, "Review the total")
            same(f.a, quote.first)
            yes("Review the total" in quote.second)
            refused { service.note(marked, entry, "password: do-not-publish") }
            Files.writeString(file, "more")
            sh(f.a.dir, "git", "commit", "-qam", "another report")
            refused { service.note(marked, entry, "Review") }
            yes(TaskCatalog(f.app).rows(f.git, f.repo).single { it.task == f.a }.manual.isEmpty())
            refused { service.form(marked, plan) }
            refused { service.push(marked, offer, true) }
            same(f.main.head, f.git.head(f.repo))
            same(entry, service.snapshot().records.single())
            yes(f.bench.provider.requests.isEmpty())
        }
    }
    test("Clone and fast-forward require consent and stop on dirty, stale and divergent branches") {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = net.connect(f)
            val initial = service.snapshot()
            val state = service.configure(initial, profile, initial.server!!)
            val parent = f.bench.dir
            refused { f.git.cloneProject(ssh, parent, "../outside", true) }
            refused { f.git.cloneProject(ssh, parent, "Проект 1", false) }
            yes(net.transfers.isEmpty())
            val second = f.git.cloneProject(ssh, parent, "Проект 1", true)
            same(f.main.head, f.git.head(second))
            refused { f.git.cloneProject(ssh, parent, "Проект 1", true) }
            yes(PlatformRepository(f.app, second).snapshot().book.profile == null)
            fun send(value: String) {
                Files.writeString(second.resolve("Example.kt"), value)
                sh(second, "git", "commit", "-qam", value)
                sh(second, "git", "push", "-q", "origin", "main")
            }
            send("first")
            val plan = service.fetch(state)
            refused { service.advance(state, plan, false) }
            val file = f.repo.resolve("Example.kt")
            Files.writeString(file, "private")
            refused { service.advance(state, plan, true) }
            same("private", Files.readString(file))
            Files.writeString(file, "base\n")
            send("second")
            refused { service.advance(state, plan, true) }
            same(f.main.head, f.git.head(f.repo))
            service.advance(state, service.fetch(state), true)
            same("second", Files.readString(file))
            send("third")
            Files.writeString(file, "my commit")
            sh(f.repo, "git", "commit", "-qam", "mine")
            refused { service.advance(state, service.fetch(state), true) }
            same("my commit", Files.readString(file))
            same(f.main.head, f.git.head(f.a.dir))
        }
    }
    test("Changed, ambiguous and unsafe remotes cannot silently replace a selected address") {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = net.connect(f)
            sh(f.repo, "git", "remote", "add", "upstream", "git@github.com:org/repo.git")
            val choice = service.snapshot()
            same(null, choice.server)
            same(PlatformMode.GIT, choice.profile.mode)
            val server = choice.servers.single { it.name == "origin" }
            refused { service.configure(choice, profile.copy(mode = PlatformMode.GITHUB), server) }
            val state = service.configure(choice, profile.copy(refresh = true), server)
            sh(f.repo, "git", "remote", "set-url", "--add", "--push", "origin", ssh)
            same(null, service.snapshot().server)
            refused { service.fetch(state) }
            sh(
                f.repo,
                "git",
                "remote",
                "set-url",
                "origin",
                "https://user:pass@internal.example/team/repo.git",
            )
            yes(service.snapshot().servers.none { it.name == "origin" })
            refused { service.fetch(state) }
            yes(net.transfers.isEmpty())
            val file =
                f.app
                    .dataDir()
                    .resolve(f.app.projects.describe(f.repo).key())
                    .resolve("git-platform.json")
            Files.writeString(file, "{broken")
            refused { service.snapshot() }
            same("{broken", Files.readString(file))
        }
    }
    test(
        "PR helper sends just the approved text without tools and cannot publish a sensitive intermediate commit"
    ) {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = net.connect(f)
            val original = service.snapshot()
            f.change(f.a, "Example.kt" to "new")
            val plan = service.prepare(original, f.a)
            val model = f.app.settings.value.reviewersForTrial().first()
            refused { service.suggest(original, plan, model, "short", true) }
            val state = service.configure(original, profile.copy(ai = true), original.server!!)
            refused { service.suggest(state, plan, model, "short", false) }
            yes(f.bench.provider.requests.isEmpty())
            f.bench.provider.then(FakeProvider.text("suggested"))
            same("suggested", service.suggest(state, plan, model, "short", true))
            val data = f.bench.provider.last()
            yes("short" in data.toString() && plan.head !in data.toString() && !data.has("tools"))
            yes(net.transfers.isEmpty())
            f.change(f.a, ".env" to "private")
            sh(f.a.dir, "git", "rm", "-q", ".env")
            sh(f.a.dir, "git", "commit", "-qm", "remove")
            val clean = service.prepare(state, f.a)
            refused { service.previewPush(state, clean) }
            yes(net.transfers.none { it.startsWith("push") })
        }
    }
    test(
        "Conflicts, dirty sources, moved tips and rewritten pushes cannot change the selected destination"
    ) {
        val net = LocalTransport()
        TrialFixture(net).use { f ->
            val service = net.connect(f)
            val original = service.snapshot()
            val state = service.configure(original, profile, original.server!!)
            f.change(f.a, "Example.kt" to "feature")
            val plan = service.prepare(state, f.a)
            val offer = service.previewPush(state, plan)
            sh(f.repo, "git", "config", "url.https://other.example/.pushInsteadOf", https)
            val rejection = runCatching { service.push(state, offer, true) }.exceptionOrNull()
            yes(rejection is PullProblem && rejection.message != platformChanged)
            yes(net.transfers.none { it.startsWith("push") })
            sh(f.repo, "git", "config", "--unset", "url.https://other.example/.pushInsteadOf")
            val other = f.repo.resolve("Example.kt")
            Files.writeString(other, "different")
            sh(f.repo, "git", "commit", "-qam", "different")
            refused { service.push(state, offer, true) }
            val conflict = service.prepare(state, f.a)
            same(listOf("Example.kt"), conflict.conflicts)
            same("different", Files.readString(other))
            val file = f.a.dir.resolve("Example.kt")
            Files.writeString(file, "unsaved")
            refused { service.prepare(state, f.a) }
            same("unsaved", Files.readString(file))
            yes(net.transfers.none { it.startsWith("push") })
        }
    }
    test("Git diagnostics do not forward raw credentials or certificate errors") {
        val raw =
            listOf(
                "publickey",
                "SSL certificate",
                "could not resolve",
                "protected branch",
                "authentication failed",
                "host key",
            )
        val reasons = raw.map { connectionFailure("$it private.example hidden") }.distinct()
        same(raw.size, reasons.size)
        yes(reasons.none { "private.example" in it || "hidden" in it })
    }
}
