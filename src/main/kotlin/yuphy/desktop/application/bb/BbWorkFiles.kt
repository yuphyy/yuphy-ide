// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import yuphy.desktop.application.port.BbClient
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.engine.common.Product

/** Who signs a commit of the program. */
class GitAuthor(val name: String, val email: String) {
    companion object {
        val PROGRAM = GitAuthor(Product.NAME, "agent@localhost")
    }
}

/** What a task has changed in its folder on the computer of bb. */
object BbWorkFiles {
    /**
     * Puts everything that is done, commits and uncommitted files, into one commit under its own
     * name. Neither the branch of bb nor its files and index are touched. Returns the git addresses
     * of the repository there.
     */
    fun commitWork(
        client: BbClient,
        w: BbTask,
        mergeBase: String,
        title: String,
        author: GitAuthor,
    ): List<String> {
        val name = ShellText.quote(author.name)
        val mail = ShellText.quote(author.email)
        val out =
            client.script(
                """
                git() { command git --no-pager -c core.quotepath=false -c color.ui=false "${'$'}@"; }
                has() { git merge-base --is-ancestor "${'$'}1" "${'$'}2" 2>/dev/null; }
                h=${'$'}(git rev-parse HEAD) || exit 1
                m=${ShellText.quote(mergeBase)}
                b=
                [ -n "${'$'}m" ] && b=${'$'}(git merge-base HEAD "${'$'}m" 2>/dev/null)
                [ -n "${'$'}b" ] || b=${'$'}h
                i=${'$'}(git rev-parse --absolute-git-dir)/yuphy.index
                GIT_INDEX_FILE="${'$'}i" git read-tree HEAD || exit 1
                GIT_INDEX_FILE="${'$'}i" git add -A || exit 1
                t=${'$'}(GIT_INDEX_FILE="${'$'}i" git write-tree) || exit 1
                r=${ShellText.quote(w.ref)}
                p=${'$'}(git rev-parse -q --verify "${'$'}r^{commit}")
                new() { GIT_AUTHOR_NAME=$name GIT_AUTHOR_EMAIL=$mail GIT_COMMITTER_NAME=$name GIT_COMMITTER_EMAIL=$mail git commit-tree "${'$'}t" "${'$'}@" -m ${ShellText.quote(title)}; }
                # every next one follows the previous one, so the branch here only moves forward
                if [ -n "${'$'}p" ] && has "${'$'}h" "${'$'}p" && [ "${'$'}(git rev-parse "${'$'}p^{tree}")" = "${'$'}t" ]; then c=${'$'}p
                elif [ -z "${'$'}p" ] || has "${'$'}p" "${'$'}h"; then
                  if [ "${'$'}(git rev-parse "${'$'}h^{tree}")" = "${'$'}t" ]; then c=${'$'}h; else c=${'$'}(new -p "${'$'}h"); fi
                elif has "${'$'}h" "${'$'}p"; then c=${'$'}(new -p "${'$'}p")
                else c=${'$'}(new -p "${'$'}h" -p "${'$'}p"); fi
                [ -n "${'$'}c" ] || exit 1
                git update-ref "${'$'}r" "${'$'}c" || exit 1
                echo "${'$'}b"; echo "${'$'}c"; git remote -v
                echo $PART; git diff --no-renames --numstat -z "${'$'}b" "${'$'}c"
                echo $PART; git diff --no-renames --name-status -z "${'$'}b" "${'$'}c"
            """
                    .trimIndent(),
                w,
            )
        if (!out.ok) throw BbException(out.err.trim().ifEmpty { "git: ${out.code}" })
        val (head, sizes, kinds) =
            out.text.split("$PART\n").also {
                if (it.size != 3) throw BbException("git: " + out.text.take(200))
            }
        val lines = head.trim().lines()
        w.base = lines[0]
        w.commit = lines[1]
        w.files = files(sizes, kinds)
        return lines.drop(2).mapNotNull { it.split(Regex("\\s+")).getOrNull(1) }.distinct()
    }

    /** Both texts of a file: where the work began and as it is now. */
    fun texts(client: BbClient, w: BbTask, f: RemoteFile): Pair<String, String> {
        fun show(commit: String, no: Boolean) =
            if (no) ":"
            else "git --no-pager show " + ShellText.quote("$commit:${f.path}") + " || exit 1"
        val out =
            client.script(
                show(w.base, f.created) + "\nprintf '\\n%s\\n' $PART\n" + show(w.commit, f.deleted),
                w,
            )
        if (!out.ok) throw BbException(out.err.trim().ifEmpty { "git show: ${out.code}" })
        val at = out.text.indexOf("\n$PART\n")
        return out.text.substring(0, at) to out.text.substring(at + PART.length + 2)
    }

    private const val PART = "=====yuphy====="

    fun files(sizes: String, kinds: String): MutableList<RemoteFile> {
        val how = HashMap<String, String>()
        kinds.split('\u0000').chunked(2).forEach { if (it.size == 2) how[it[1]] = it[0] }
        return sizes.split('\u0000').mapNotNullTo(ArrayList()) { l ->
            val f = l.split('\t', limit = 3)
            if (f.size < 3) null
            else
                RemoteFile().also {
                    it.path = f[2]
                    it.added = f[0].toIntOrNull() ?: 0
                    it.removed = f[1].toIntOrNull() ?: 0
                    it.binary = f[0] == "-"
                    it.created = how[f[2]] == "A"
                    it.deleted = how[f[2]] == "D"
                }
        }
    }
}
