// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import yuphy.desktop.common.count
import yuphy.desktop.common.tr

/** What bb should know about the project that is open here. */
class LocalProjectState(
    /** An ordinary chat: there is no project. */
    val talk: Boolean,
    /** Git addresses of the project. */
    val addresses: List<String>,
    /**
     * The branch of the git server the current one follows, "origin/main"; empty when it is not
     * there.
     */
    val upstream: String,
    val branch: String,
    /** Commits that are not on the git server, and files that are not in a commit. */
    val ahead: Int,
    val uncommitted: Int,
) {
    /** bb takes the code from the git server: what is only here, it cannot see. */
    fun invisibleToBb(): String {
        if (branch.isNotEmpty() && upstream.isEmpty())
            return tr(
                "The branch $branch is only on your computer, so bb began from its main branch. Push it if the agent needs your code.",
                "Ветка $branch есть только на вашем компьютере, поэтому bb начал со своей основной. Если агенту нужен ваш код, отправьте её на сервер git.",
            )
        val bits =
            listOfNotNull(
                if (ahead > 0) count(ahead, "commit", "commits", "коммит", "коммита", "коммитов")
                else null,
                if (uncommitted > 0)
                    count(
                        uncommitted,
                        "uncommitted file",
                        "uncommitted files",
                        "незакоммиченный файл",
                        "незакоммиченных файла",
                        "незакоммиченных файлов",
                    )
                else null,
            )
        return if (bits.isEmpty()) ""
        else
            tr(
                "bb does not see what is only on your computer: ",
                "bb не видит то, что есть только на вашем компьютере: ",
            ) + bits.joinToString(", ") + "."
    }

    companion object {
        /** An ordinary conversation, or a project whose files go to bb by themselves. */
        fun unknown(talk: Boolean) = LocalProjectState(talk, emptyList(), "", "", 0, 0)
    }
}
