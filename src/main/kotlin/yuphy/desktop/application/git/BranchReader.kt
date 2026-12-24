// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.common.text
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.domain.git.ShelvedChanges
import yuphy.engine.common.Product
import yuphy.engine.git.Git

/** Reads the branches of the project. */
class BranchReader(private val git: Git, private val base: Path) {
    fun branches(): List<Branch> {
        val servers = lines("remote")
        val out =
            git.run(
                base,
                "for-each-ref",
                "--sort=-committerdate",
                "--format=" + FIELDS.joinToString("%00") { "%($it)" },
                "refs/heads",
                "refs/remotes",
            )
        if (!out.ok()) throw IOException(GitMessages.explain(out.text()))
        return parse(out.text(), servers)
    }

    private fun lines(vararg args: String): List<String> =
        git.run(base, *args).let {
            if (it.ok()) it.text().lines().filter(String::isNotBlank) else emptyList()
        }

    /** Changes that were put aside by this program, by the names of their branches. */
    fun shelved(): List<Pair<ShelvedChanges, String>> {
        val out = git.run(base, "stash", "list", "--format=%H%x00%ct%x00%gs")
        if (!out.ok()) return emptyList()
        return out.text().lines().mapNotNull { l ->
            val f = l.split('\u0000')
            if (f.size < 3) null
            else ShelvedChanges(f[0], f[1].toLongOrNull() ?: 0) to f[2].substringAfter(": ")
        }
    }

    companion object {
        /**
         * Stands before the name of the branch in the message of the changes that were put aside.
         */
        const val MARK = Product.ID + ": "

        /** The changes on [branch] were put aside by this program, maybe under its old name. */
        fun isPutAside(message: String, branch: String) =
            message == MARK + branch || message == Product.OLD_ID + ": " + branch

        private val FIELDS =
            listOf(
                "refname",
                "HEAD",
                "upstream:short",
                "upstream:track,nobracket",
                "committerdate:unix",
                "authorname",
                "symref",
                "worktreepath",
                "contents:subject",
            )
        private val AHEAD = Regex("ahead (\\d+)")
        private val BEHIND = Regex("behind (\\d+)")

        fun parse(text: String, servers: List<String>): List<Branch> =
            text.lines().mapNotNull { l ->
                val f = l.split('\u0000')
                if (f.size < FIELDS.size || f[6].isNotEmpty())
                    return@mapNotNull null // origin/HEAD is only another name
                val local = f[0].startsWith("refs/heads/")
                val name = f[0].removePrefix("refs/heads/").removePrefix("refs/remotes/")
                val here = f[1].trim() == "*"
                Branch(
                    name,
                    if (local) ""
                    else
                        servers.filter { name.startsWith("$it/") }.maxByOrNull { it.length }
                            ?: name.substringBefore('/'),
                    here,
                    f[2],
                    f[3] == "gone",
                    AHEAD.find(f[3])?.groupValues?.get(1)?.toInt() ?: 0,
                    BEHIND.find(f[3])?.groupValues?.get(1)?.toInt() ?: 0,
                    f[4].toLongOrNull() ?: 0,
                    f[5],
                    f[8],
                    !here && f[7].isNotEmpty(),
                )
            }
    }
}
