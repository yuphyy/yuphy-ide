// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import yuphy.engine.file.SkippedFolders

/** Scripts for the computer where the copy of a project stands. */
internal object MirrorScripts {
    private val q = ShellText::quote

    /** Prints the private folder of this program there. */
    const val PRIVATE_HOME =
        "umask 077; mkdir -p \"\$HOME/.yuphy/tmp\" && chmod 700 \"\$HOME/.yuphy\" && cd \"\$HOME/.yuphy\" && pwd -P"
    const val HOME = "$PRIVATE_HOME && git --version"

    /**
     * Makes the folder of a chat equal to a shot. Prints "OK", the folder of the repository and the
     * folder of the chat, or "MISSING" when older commits are not there.
     *
     * @param folder of the project among the copies
     * @param source a command that prints the packed commits in base64; empty when they are there
     *   already
     */
    fun update(
        folder: String,
        name: String,
        chat: String,
        branch: String,
        shot: MirrorStore.Shot,
        source: String,
    ): String =
        """
            umask 077
            m=${q(folder)}/${q(name)}
            w=${q("$folder/chats/$chat")}/${q(name)}
            if [ ! -d "${'$'}m/.git" ]; then
              mkdir -p "${'$'}m" && git init -q "${'$'}m" || exit 1
              printf '%s\n' ${SkippedFolders.NAMES.sorted().joinToString(" ") { q("$it/") }} >"${'$'}m/.git/info/exclude"
            fi
            cd "${'$'}m" || exit 1
            git config user.name ${q(MirrorStore.NAME)}; git config user.email ${q(MirrorStore.MAIL)}; git config core.autocrlf false; git config gc.auto 0; git config commit.gpgsign false
            if [ -n "${if (source.isEmpty()) "" else "1"}" ]; then
              f=${'$'}(mktemp)
              ${source.ifEmpty { ":" }} | base64 -d >"${'$'}f"
              ${if (source.startsWith("cat ")) "rm -f " + source.removePrefix("cat ") else ":"}
              git bundle verify "${'$'}f" >/dev/null 2>&1 || { rm -f "${'$'}f"; echo MISSING; exit 0; }
              git fetch -q --no-tags "${'$'}f" '+refs/up/*:refs/up/*' || exit 1
              rm -f "${'$'}f"
            fi
            git cat-file -e ${shot.commit}^{commit} 2>/dev/null && git cat-file -e ${shot.head}^{commit} 2>/dev/null || { echo MISSING; exit 0; }
            if [ ! -e "${'$'}w/.git" ]; then
              git worktree prune
              mkdir -p "${'$'}{w%/*}" && git worktree add -q --detach "${'$'}w" ${shot.head} || exit 1
            fi
            cd "${'$'}w" || exit 1
            git add -A >/dev/null 2>&1
            b=${q("refs/heads/chat-$chat/$branch")}
            old=${'$'}(git symbolic-ref -q HEAD)
            if [ -n "${'$'}old" ] && [ "${'$'}old" != "${'$'}b" ]; then git checkout -q --detach 2>/dev/null; git update-ref -d "${'$'}old"; fi
            git symbolic-ref HEAD "${'$'}b" && git reset -q --hard ${shot.commit} && git reset -q ${shot.head} || exit 1
            echo "OK ${'$'}m"
            echo "${'$'}w"
    """
            .trimIndent()

    /**
     * Collects what the agent has changed since the commit [now], whose files stand on [head].
     * Prints four lines: the tree of the files, the branch, the last commit of the agent if it has
     * made any, and a commit with the changed files if there are any. The packed commits follow.
     */
    fun collect(now: String, head: String, ref: String, own: String): String =
        """
            i=${'$'}(git rev-parse --absolute-git-dir)/yuphy.index
            GIT_INDEX_FILE="${'$'}i" git read-tree --reset $now || exit 1
            GIT_INDEX_FILE="${'$'}i" git add -A 2>/dev/null || exit 1
            t=${'$'}(GIT_INDEX_FILE="${'$'}i" git write-tree) || exit 1
            h=${'$'}(git rev-parse -q --verify 'HEAD^{commit}')
            git merge-base --is-ancestor $head "${'$'}h" 2>/dev/null || h=
            [ "${'$'}h" = $head ] && h=
            echo "${'$'}t"
            echo "${'$'}(git symbolic-ref -q HEAD)"
            echo "${'$'}h"
            c=
            set --
            if [ "${'$'}t" != "${'$'}(git rev-parse $now^{tree})" ]; then
              c=${'$'}(git commit-tree "${'$'}t" -p $now -m "The work of the agent") || exit 1
              git update-ref $ref "${'$'}c" || exit 1
              set -- $ref
            fi
            echo "${'$'}c"
            if [ -n "${'$'}h" ]; then git update-ref $own "${'$'}h" || exit 1; set -- "${'$'}@" $own; fi
            [ "${'$'}#" = 0 ] || git bundle create - "${'$'}@" ^$now ^$head 2>/dev/null
    """
            .trimIndent()

    /** Removes the folder of a chat and the ones of its team. */
    fun forget(folder: String, chat: String, prune: Boolean): String =
        "cd ${q(folder)} || exit 0\nrm -rf \"chats/\"${q(chat)} \"chats/\"${q("$chat-")}*" +
            if (!prune) ""
            else
                "\nfor m in */; do [ -d \"\${m}.git\" ] && git -C \"\$m\" worktree prune; done; exit 0"
}
