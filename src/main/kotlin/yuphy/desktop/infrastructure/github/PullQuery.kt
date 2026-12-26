// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.github

import com.google.gson.JsonObject
import java.time.Duration
import java.time.Instant
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Secrecy

internal object PullQuery {
    private fun fields(rule: String = "") =
        """
      id number title state isDraft author{login} createdAt updatedAt
      headRefName headRefOid headRepository{nameWithOwner} baseRefName baseRefOid
      additions deletions changedFiles mergeable mergeStateStatus reviewDecision mergeQueueEntry{id}
      latestOpinionatedReviews(first:50){totalCount nodes{state commit{oid}}}
      last:commits(last:1){ nodes { commit {oid statusCheckRollup{state contexts(first:50){totalCount nodes{
        ... on CheckRun {$rule name status conclusion startedAt completedAt detailsUrl}
        ... on StatusContext {$rule context state targetUrl}
      }}}}}}
    """

    private const val info =
        """
      nameWithOwner viewerPermission mergeCommitAllowed squashMergeAllowed rebaseMergeAllowed
    """
    val list =
        """query(${'$'}owner:String!,${'$'}name:String!,${'$'}after:String){
        repository(owner:${'$'}owner,name:${'$'}name){ $info
            pullRequests(first:20,after:${'$'}after,orderBy:{field:UPDATED_AT,direction:DESC}){
                pageInfo{hasNextPage endCursor} nodes{ ${fields()} }
            }
        }
    }"""
    val detail =
        """query(${'$'}owner:String!,${'$'}name:String!,${'$'}number:Int!){
        repository(owner:${'$'}owner,name:${'$'}name){ $info
          pullRequest(number:${'$'}number){ ${fields("isRequired(pullRequestNumber:\$number)")} body
            commits(last:100){totalCount nodes{commit{oid messageHeadline author{name}}}}
            comments(last:50){totalCount nodes{author{login} body}}
            reviews(last:50){totalCount nodes{author{login} state body commit{oid}}}
            reviewThreads(last:50){totalCount nodes{isResolved isOutdated comments(first:20){totalCount nodes{author{login} body path line}}}}
          }
        }
    }"""

    private fun JsonObject.clean(key: String) = Secrecy.mask(text(key))

    private fun JsonObject.login() = child("author").clean("login")

    private fun JsonObject.check(): PullCheck {
        val kind = text("conclusion").ifBlank { text("status").ifBlank { text("state") } }
        val state =
            when (kind) {
                "QUEUED",
                "PENDING",
                "REQUESTED",
                "WAITING" -> CheckState.QUEUED
                "IN_PROGRESS" -> CheckState.RUNNING
                "CANCELLED" -> CheckState.CANCELLED
                "TIMED_OUT",
                "ERROR",
                "FAILURE",
                "ACTION_REQUIRED",
                "STARTUP_FAILURE" -> CheckState.FAILED
                "SKIPPED",
                "NEUTRAL" -> CheckState.SKIPPED
                "SUCCESS" -> CheckState.PASSED
                else -> CheckState.UNKNOWN
            }
        val duration =
            runCatching {
                    val elapsed =
                        Duration.between(
                            Instant.parse(text("startedAt")),
                            Instant.parse(text("completedAt")),
                        )
                    if (elapsed.isNegative || state == CheckState.SKIPPED) ""
                    else
                        "${elapsed.toMinutes()}:" +
                            elapsed.toSecondsPart().toString().padStart(2, '0')
                }
                .getOrDefault("")
        val url = text("detailsUrl").ifEmpty { text("targetUrl") }
        return PullCheck(
            clean("name").ifBlank { clean("context") },
            state,
            duration,
            url.takeIf { it.matches(Regex("""https://github\.com/[a-zA-Z0-9_./#-]+""")) }.orEmpty(),
            text("isRequired").toBooleanStrictOrNull(),
        )
    }

    private fun JsonObject.review(head: String): String {
        val decision = text("reviewDecision")
        val opinions = child("latestOpinionatedReviews")
        val latest = opinions.nodes()
        if (latest.size != opinions.total()) return "UNKNOWN"
        if (latest.any { it.text("state") == "CHANGES_REQUESTED" }) return "CHANGES_REQUESTED"
        if (latest.any { it.text("state") == "APPROVED" && it.child("commit").text("oid") != head })
            return "OUTDATED"
        return decision
    }

    fun pull(repo: JsonObject, node: JsonObject): PullRequest =
        with(node) {
            val methods = buildList {
                if (repo.text("viewerPermission") in listOf("WRITE", "MAINTAIN", "ADMIN")) {
                    if (repo.text("mergeCommitAllowed").toBoolean()) add(MergeMethod.MERGE)
                    if (repo.text("squashMergeAllowed").toBoolean()) add(MergeMethod.SQUASH)
                    if (repo.text("rebaseMergeAllowed").toBoolean()) add(MergeMethod.REBASE)
                }
            }
            val state = PullState.valueOf(text("state"))
            val revision =
                PullRevision(
                    repo.text("nameWithOwner").lowercase(),
                    text("number").toInt(),
                    text("id"),
                    child("headRepository").text("nameWithOwner").lowercase(),
                    clean("headRefName"),
                    text("headRefOid"),
                    clean("baseRefName"),
                    text("baseRefOid"),
                )
            require(
                revision.id.isNotBlank() && revision.head.isNotBlank() && revision.base.isNotBlank()
            )
            val commit = child("last").nodes().singleOrNull()?.child("commit") ?: JsonObject()
            val rollup = commit.child("statusCheckRollup")
            val contexts = rollup.child("contexts")
            val checks = contexts.nodes().map { it.check() }
            PullRequest(
                revision,
                clean("title"),
                login(),
                if (state == PullState.OPEN && text("isDraft").toBoolean()) PullState.DRAFT
                else state,
                text("createdAt"),
                text("updatedAt"),
                text("changedFiles").toInt(),
                text("additions").toInt(),
                text("deletions").toInt(),
                checks,
                rollup.text("state"),
                checks.size == contexts.total() && revision.head == commit.text("oid"),
                review(revision.head),
                text("mergeable"),
                text("mergeStateStatus"),
                methods,
                child("mergeQueueEntry").text("id").isNotBlank(),
            )
        }

    fun read(repo: JsonObject): PullDetails {
        val node = repo.child("pullRequest")
        val pull = pull(repo, node)
        var partial = false
        fun JsonObject.items(key: String): List<JsonObject> {
            val connection = child(key)
            return connection.nodes().also { if (it.size != connection.total()) partial = true }
        }
        val commits =
            node.items("commits").map { item ->
                val commit = item.child("commit")
                commit.text("oid").take(8) +
                    "  " +
                    commit.clean("messageHeadline") +
                    "  ·  " +
                    commit.child("author").clean("name")
            }
        val comments = buildList {
            node.items("comments").forEach { add(PullComment(it.login(), it.clean("body"))) }
            node.items("reviews").forEach {
                add(
                    PullComment(
                        it.login(),
                        it.clean("body"),
                        outcome = it.text("state"),
                        outdated = it.child("commit").text("oid") != pull.revision.head,
                    )
                )
            }
            for (thread in node.items("reviewThreads")) {
                for (comment in thread.items("comments")) add(
                    PullComment(
                        comment.login(),
                        comment.clean("body"),
                        comment.clean("path"),
                        comment.text("line").toIntOrNull() ?: 0,
                        thread.text("isResolved").toBoolean(),
                        outdated = thread.text("isOutdated").toBoolean(),
                    )
                )
            }
        }
        return PullDetails(pull, node.clean("body"), commits, comments, partial)
    }
}
