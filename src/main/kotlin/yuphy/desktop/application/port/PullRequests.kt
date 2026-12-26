// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import java.io.IOException
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel

class PullProblem(message: String) : IOException(message)

interface PullRequests {
    fun page(repo: String, after: String?, cancel: Cancel): PullPage

    fun details(repo: String, number: Int, cancel: Cancel): PullDetails

    fun files(revision: PullRevision, cancel: Cancel): List<PullFile>

    fun branch(repo: String, branch: String, cancel: Cancel): String?

    fun existing(draft: PullDraft, cancel: Cancel): Int?

    fun create(draft: PullDraft, cancel: Cancel): Int

    fun comment(revision: PullRevision, note: PullNote, cancel: Cancel)

    fun merge(revision: PullRevision, method: MergeMethod, cancel: Cancel)
}
