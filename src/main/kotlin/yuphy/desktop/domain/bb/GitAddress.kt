// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import yuphy.desktop.common.tr

/** Addresses of git repositories: one place may be written in several ways. */
object GitAddress {
    /** "git@github.com:me/shop.git" and "https://github.com/me/shop" are the same place. */
    fun same(a: String, b: String): Boolean =
        a.isNotBlank() && b.isNotBlank() && plain(a) == plain(b)

    private fun plain(url: String): String {
        var s = url.trim().trimEnd('/').removeSuffix(".git").trimEnd('/')
        val scheme = s.substringBefore("://", "")
        if (scheme.isNotEmpty()) s = s.substringAfter("://")
        val first = s.substringBefore('/')
        if ('@' in first) s = s.substringAfter('@')
        // "host:path" of ssh, but not "C:\path"; the port of an address says nothing about the
        // repository
        s =
            if (scheme.isNotEmpty()) s.replaceFirst(Regex("^([^/:]+):\\d+/"), "$1/")
            else s.replaceFirst(Regex("^([^/:]{2,}):/?"), "$1/")
        return s.lowercase()
    }

    /**
     * The project of bb with the same repository. A name of a host may be different: it may come
     * from the configuration of ssh.
     */
    fun findProject(all: List<BbProject>, addresses: List<String>): BbProject {
        all.firstOrNull { p -> addresses.any { same(it, p.git) } }
            ?.let {
                return it
            }
        fun tail(url: String) = plain(url).split('/').takeLast(2).joinToString("/")
        val close =
            all.filter { p -> p.git.isNotEmpty() && addresses.any { tail(it) == tail(p.git) } }
        if (close.size == 1) return close[0]
        throw BbException(
            if (addresses.isEmpty())
                tr(
                    "The project here has no address of a git server, so its pair in bb was not found. Choose the project of bb in the settings.",
                    "У проекта здесь нет адреса git-сервера, поэтому пара в bb не нашлась. Выберите проект bb в настройках.",
                )
            else
                tr(
                    "There is no project in bb with this repository. Add it in bb, or choose another project in the settings.",
                    "В bb нет проекта с этим репозиторием. Добавьте его в bb или выберите другой проект в настройках.",
                ) +
                    "\n" +
                    tr("In bb: ", "В bb: ") +
                    all.joinToString { it.name }.ifEmpty { tr("no projects", "проектов нет") }
        )
    }
}
