// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.git.GitStyle

/** Brings the long branches to what the server has before something is done with them. */
class GitFlowUpdates(private val commands: BranchCommands, private val reader: GitFlowReader) {
    /** Asks the server for news. Without a network the work goes on with what is here. */
    fun fetch(c: Cancel): String {
        val server = reader.server() ?: return ""
        val out = commands.server(c, BranchCommands.NETWORK, "fetch", "--tags", server)
        return if (out.ok()) ""
        else
            "\n" +
                tr(
                    "The server did not answer, so the news from it is not here: ",
                    "Сервер не ответил, поэтому свежего с него здесь нет: ",
                ) +
                GitMessages.explain(out.text()).lineSequence().first()
    }

    /**
     * Brings a branch to what the server has, if it has nothing of its own. Returns what is wrong,
     * or null.
     */
    fun bringUpToDate(name: String): String? {
        val server = reader.server()
        val far = if (server == null) null else "refs/remotes/$server/$name".takeIf(commands::has)
        if (!commands.hasLocal(name)) {
            if (far == null) return tr("There is no branch $name.", "Ветки $name нет.")
            return commands.git("branch", "--track", name, "$server/$name").let {
                if (it.ok()) null else GitMessages.explain(it.text())
            }
        }
        if (far == null) return null
        val (ahead, behind) = commands.distance("refs/heads/$name", far) ?: return null
        if (behind == 0) return null
        if (ahead > 0)
            return tr(
                "$name has new commits both here and on the server. Go to it and update it first.",
                "В $name есть новые коммиты и здесь, и на сервере. Сначала перейдите в неё и обновите.",
            )
        val out =
            if (GitStyle.currentBranch(commands.base) == name)
                commands.git("merge", "--ff-only", far)
            else commands.git("fetch", ".", "$far:refs/heads/$name")
        return if (out.ok()) null else GitMessages.explain(out.text())
    }
}
