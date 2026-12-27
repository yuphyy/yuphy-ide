// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import yuphy.desktop.application.git.TaskReview
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.common.tr

/** Only a reviewed, in-memory pass can move the checked out target, never a saved report. */
internal fun TrialIntegration.accept(
    checked: CheckedTrial,
    input: CheckInput,
    confirmed: Boolean,
): TrialResult =
    storage.exclusive {
        val run = checked.consume(input, confirmed)
        val candidate = checkNotNull(run.candidate)
        val target = run.plan.target
        val report = checkNotNull(run.checks)
        check(report.passed && input.valid)
        check(git.branch(origin) == target.branch && git.head(origin) == target.head) {
            tr(
                "Open the original target branch at the checked commit first.",
                "Сначала откройте целевую ветку на проверенном коммите в исходной папке.",
            )
        }
        // Once the final validation succeeds, let Git finish this single local operation.
        TaskReview(TaskTrees(app, localOnly = true)).fastForward(
            origin,
            target.branch,
            target.head,
            candidate.commit,
        ) {
            verifyCandidate(run)
            requireCriteria(run)
            app.requireTrialAccess(origin, run)
            git.idle(origin)
            git.clean(origin)
            token.check()
        }
        try {
            storage.save(
                run.copy(
                    state = TrialState.ACCEPTED,
                    checks = report.copy(acceptedAt = Instant.now().toString()),
                )
            )
        } catch (e: Exception) {
            throw IllegalStateException(
                tr(
                    "Merged locally. Could not save the receipt. Check Git before continuing.",
                    "Изменения перенесены локально. Не удалось записать решение. Проверьте Git перед продолжением.",
                ),
                e,
            )
        }
    }
