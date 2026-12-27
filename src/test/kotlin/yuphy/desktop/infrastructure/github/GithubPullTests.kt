// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.github

import com.google.gson.JsonParser
import java.io.*
import java.nio.file.Path
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.domain.git.*
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher

private class Response(val out: String, val input: ByteArrayOutputStream) : Process() {
    override fun getOutputStream() = input

    override fun getInputStream() = out.byteInputStream()

    override fun getErrorStream() = InputStream.nullInputStream()

    override fun waitFor() = 0

    override fun exitValue() = 0

    override fun destroy() = Unit
}

private class Cli : ProcessLauncher {
    val stdin = ByteArrayOutputStream()
    var command = listOf<String>()
    var response = "{}"

    override fun start(command: List<String>, workDir: Path): Process =
        error("separate streams required")

    override fun startWithEnvironment(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process = error("separate streams required")

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        this.command = command
        stdin.reset()
        if (response.isBlank()) throw IOException("sensitive stderr")
        same("1", env["GH_PROMPT_DISABLED"])
        return Response(response, stdin)
    }

    override fun environment() = emptyMap<String, String>()

    fun payload() = JsonParser.parseString(stdin.toString(Charsets.UTF_8)).asJsonObject
}

private fun response() =
    JsonParser.parseString(
            """
    {"nameWithOwner":"Owner/Demo","mergeCommitAllowed":true,"viewerPermission":"WRITE",
    "pullRequest":{"number":2,"id":"PR_2","state":"OPEN","title":"New","author":{"login":"dev"},
    "baseRefName":"main","baseRefOid":"base","headRefName":"fix","headRefOid":"head","headRepository":{"nameWithOwner":"fork/demo"},
    "mergeable":"MERGEABLE","mergeStateStatus":"CLEAN","changedFiles":1,"additions":2,"deletions":0,
    "last":{"nodes":[{"commit":{"oid":"head","statusCheckRollup":{"state":"SUCCESS","contexts":{"totalCount":2,"nodes":[
      {"name":"tests","status":"COMPLETED","conclusion":"SUCCESS","isRequired":true,"startedAt":"2026-01-02T10:00:00Z","completedAt":"2026-01-02T10:01:02Z","detailsUrl":"https://github.com/owner/demo/actions/runs/1"},
      {"name":"release","startedAt":"2026-01-02T10:00:01Z","completedAt":"2026-01-02T10:00:00Z","status":"COMPLETED","conclusion":"SKIPPED","isRequired":false,"detailsUrl":"https://github.com.example.org"}
    ]}}}}]},
    "comments":{"totalCount":2,"nodes":[{"body":"first"}]},
    "reviews":{"totalCount":1,"nodes":[{"state":"APPROVED","commit":{"oid":"old"}}]},
    "reviewThreads":{"totalCount":1,"nodes":[{"isResolved":true,"comments":{"totalCount":1,"nodes":[{"path":"a b.txt","line":7,"body":"feedback"}]}}]}
    }}
"""
        )
        .asJsonObject

fun githubPullTests() {
    test(
        "GitHub: review age, truncated discussion, resolved lines, allowed methods and optional skips"
    ) {
        val repo = response()
        val detail = PullQuery.read(repo)
        val p = detail.pull
        same(null, p.blocker)
        same(listOf(MergeMethod.MERGE), p.methods)
        same("", p.checks.last().duration)
        same("1:02", p.checks.first().duration)
        yes(p.checks.first().link.isNotBlank())
        same("", p.checks.last().link)
        same(CheckState.SKIPPED, p.checks.last().state)
        yes(detail.partial && detail.discussion[1].outdated && detail.discussion.last().resolved)
        same(7, detail.discussion.last().line)
        val optional = p.checks.last()
        for (required in listOf(true, null)) yes(
            p.copy(checks = listOf(p.checks.first(), optional.copy(required = required))).blocker !=
                null
        )
        yes(p.copy(checks = listOf(optional)).blocker != null)
        val node = repo.child("pullRequest")
        node.add(
            "latestOpinionatedReviews",
            JsonParser.parseString(
                """{"totalCount":1,"nodes":[{"state":"APPROVED","commit":{"oid":"old"}}]}"""
            ),
        )
        yes(PullQuery.read(repo).pull.blocker != null)
        node
            .child("latestOpinionatedReviews")
            .nodes()
            .first()
            .addProperty("state", "CHANGES_REQUESTED")
        same("CHANGES_REQUESTED", PullQuery.read(repo).pull.review)
        repo.addProperty("viewerPermission", "READ")
        yes(PullQuery.read(repo).pull.methods.isEmpty())
        repo
            .child("pullRequest")
            .child("last")
            .nodes()
            .first()
            .child("commit")
            .addProperty("oid", "old")
        yes(!PullQuery.read(repo).pull.checksComplete)
    }
    test(
        "GitHub: JSON stdin carries drafts and pinned SHA without exposing review text on the command line"
    ) {
        val cli = Cli()
        val api = GithubPulls(cli, Path.of("."))
        val cancel = Cancel()
        val r = pullSample().revision
        cli.response = """{"id":1}"""
        val body = "external feedback\n\"quoted\""
        api.comment(r, PullNote(body, "a b.txt", 4), cancel)
        yes(cli.command.take(4) == listOf("gh", "api", "--hostname", "github.com"))
        yes(cli.command.none { it.contains("feedback") })
        same(r.head, cli.payload().text("commit_id"))
        same(body, cli.payload().text("body"))
        same("RIGHT", cli.payload().text("side"))
        cli.response = """{"merged":true}"""
        api.merge(r, MergeMethod.SQUASH, cancel)
        same("squash", cli.payload().text("merge_method"))
        same(r.head, cli.payload().text("sha"))
        yes("PUT" in cli.command)
        cli.response = """{"number":9}"""
        same(
            9,
            api.create(
                PullDraft(r.repo, r.target, r.source, r.branch, r.head, "draft", body, true),
                cancel,
            ),
        )
        same("fork:feature/new", cli.payload().text("head"))
        same("true", cli.payload().text("draft"))
        same("demo", cli.payload().text("head_repo"))
    }
    test("GitHub: mask server errors, do not follow links or reveal patches of secret paths") {
        val cli = Cli()
        val api = GithubPulls(cli, Path.of("."))
        val r = pullSample().revision
        val key = "ghp_" + "a".repeat(34)
        cli.response =
            """[{"filename":".env","patch":"private"},{"filename":"a b.txt","patch":"+$key"}]"""
        val files = api.files(r, Cancel())
        same("", files[0].patch)
        yes(key !in files[1].patch)
        for (error in listOf("401", "403", "rate limit", "offline")) yes(
            key !in githubProblem("$error $key").message.orEmpty()
        )
        cli.response = ""
        val failure = runCatching { api.details(r.repo, 1, Cancel()) }.exceptionOrNull()
        yes(failure is PullProblem && "sensitive" !in failure.message.orEmpty())
        val cancelled =
            runCatching { api.details(r.repo, 1, Cancel().apply { cancel() }) }.exceptionOrNull()
        yes(cancelled is Cancel.Cancelled)
    }
}
