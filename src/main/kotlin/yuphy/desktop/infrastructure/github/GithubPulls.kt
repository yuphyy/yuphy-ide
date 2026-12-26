// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.github

import com.google.gson.JsonObject
import java.net.URLEncoder
import java.nio.file.Path
import yuphy.desktop.application.port.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.process.ProcessLauncher

internal class GithubPulls(processes: ProcessLauncher, home: Path) : PullRequests {
    private val api = GithubApi(processes, home)

    private fun root(repo: String): String {
        require(PullRemote.github("https://github.com/$repo") == repo)
        return "repos/$repo"
    }

    private fun query(
        repo: String,
        query: String,
        cancel: Cancel,
        parameter: Pair<String, Any?>,
    ): JsonObject {
        root(repo)
        val variables =
            mapOf(
                "owner" to repo.substringBefore('/'),
                "name" to repo.substringAfter('/'),
                parameter,
            )
        val result =
            api.call(cancel, "graphql", mapOf("query" to query, "variables" to variables))
                .asJsonObject
                .child("data")
                .child("repository")
        if (!result.text("nameWithOwner").equals(repo, true)) throw githubProblem("404")
        return result
    }

    override fun page(repo: String, after: String?, cancel: Cancel): PullPage {
        val result = query(repo, PullQuery.list, cancel, "after" to after)
        val list = result.getAsJsonObject("pullRequests")
        val info = list.child("pageInfo")
        return PullPage(
            list.nodes().map { PullQuery.pull(result, it) },
            info.text("endCursor").takeIf {
                info.text("hasNextPage").toBoolean() && it.isNotBlank()
            },
        )
    }

    override fun details(repo: String, number: Int, cancel: Cancel): PullDetails =
        PullQuery.read(query(repo, PullQuery.detail, cancel, "number" to number)).also {
            require(it.pull.revision.number == number)
        }

    override fun files(revision: PullRevision, cancel: Cancel): List<PullFile> {
        val files = mutableListOf<PullFile>()
        for (page in 1..10) {
            val response =
                api.call(
                        cancel,
                        "${root(revision.repo)}/pulls/${revision.number}/files?per_page=50&page=$page",
                    )
                    .asJsonArray
            for (item in response) {
                val file = item.asJsonObject
                val path = file.text("filename")
                val before = file.text("previous_filename")
                val patch =
                    if (
                        Secrecy.isSecretFile(path) ||
                            Secrecy.isSecretFile(before) ||
                            Secrecy.mask(path) != path
                    )
                        ""
                    else Secrecy.mask(file.text("patch"))
                files.add(
                    PullFile(Secrecy.mask(path), file.text("status"), patch, Secrecy.mask(before))
                )
            }
            if (response.size() < 50) break
        }
        return files
    }

    override fun branch(repo: String, branch: String, cancel: Cancel): String? {
        val result =
            query(
                repo,
                """query(${'$'}owner:String!,${'$'}name:String!,${'$'}branch:String!){
            repository(owner:${'$'}owner,name:${'$'}name){nameWithOwner ref(qualifiedName:${'$'}branch){target{oid}}}
        }""",
                cancel,
                "branch" to "refs/heads/$branch",
            )
        return result.child("ref").child("target").text("oid").ifBlank { null }
    }

    private fun encode(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

    override fun existing(draft: PullDraft, cancel: Cancel): Int? =
        with(draft) {
            val head = source.substringBefore('/') + ":" + branch
            val path = "${root(repo)}/pulls?state=open&head=${encode(head)}&base=${encode(target)}"
            api.call(cancel, path)
                .asJsonArray
                .map { it.asJsonObject }
                .firstOrNull {
                    it.child("head").child("repo").text("full_name").equals(source, true) &&
                        it.child("head").text("ref") == branch &&
                        it.child("base").text("ref") == target
                }
                ?.text("number")
                ?.toInt()
        }

    override fun create(draft: PullDraft, cancel: Cancel): Int =
        with(draft) {
            val data =
                mutableMapOf<String, Any>(
                    "title" to title,
                    "body" to body,
                    "base" to target,
                    "draft" to draft.draft,
                    "head" to branch,
                )
            if (source != repo) {
                data["head"] = source.substringBefore('/') + ":" + branch
                data["head_repo"] = source.substringAfter('/')
            }
            api.call(cancel, "${root(repo)}/pulls", data).asJsonObject.text("number").toInt()
        }

    override fun comment(revision: PullRevision, note: PullNote, cancel: Cancel) {
        val data = mutableMapOf<String, Any>("body" to note.text)
        val type =
            if (note.path.isNotBlank()) {
                data.putAll(
                    mapOf(
                        "path" to note.path,
                        "line" to note.line,
                        "side" to "RIGHT",
                        "commit_id" to revision.head,
                    )
                )
                "pulls"
            } else "issues"
        val result =
            api.call(cancel, "${root(revision.repo)}/$type/${revision.number}/comments", data)
        if (result.asJsonObject.text("id").isBlank()) throw githubProblem("")
    }

    override fun merge(revision: PullRevision, method: MergeMethod, cancel: Cancel) {
        val data = mapOf("sha" to revision.head, "merge_method" to method.name.lowercase())
        val result =
            api.call(cancel, "${root(revision.repo)}/pulls/${revision.number}/merge", data, "PUT")
        if (!result.asJsonObject.text("merged").toBoolean())
            throw PullProblem(
                tr(
                    "Merge not confirmed. Refresh the request.",
                    "Слияние не подтверждено. Обновите запрос.",
                )
            )
    }
}
