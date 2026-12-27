// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.git.blocked
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel

internal fun trialActionTests() {
    test(
        "A conflict question is limited to involved tasks, excludes private paths and never edits or sends"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                val path = "Общий файл.txt"
                change(a, path to "left", ".env" to "one")
                change(b, path to "right", ".env" to "two")
                val c = git.create(repo, "main", "C", "other")
                change(c, "c.txt" to "later")
                val refs = trial.targets()
                val run =
                    trial.build(
                        main,
                        sources + c.trialSource(store.read().decisions.getValue(c.id)),
                    )
                same(TrialState.CONFLICT, run.state)
                same(listOf(a.id, b.id), run.participants().map { it.id })
                val message = trial.clarification(run, b)
                yes(path in message && "agent/a" in message && "agent/b" in message)
                yes(".env" !in message && "agent/c" !in message)
                blocked { trial.clarification(run, c) }
                blocked { trial.clarification(run.copy(paths = listOf("elsewhere")), b) }
                blocked { trial.returnForChanges(run, true) }
                same(refs, trial.targets())
                same("left", Files.readString(a.dir.resolve(path)))
                same("right", Files.readString(b.dir.resolve(path)))
                yes(bench.provider.requests.isEmpty())
                change(b, path to "left", ".env" to "one")
                blocked { trial.clarification(run, a) }
                val fresh = build()
                same(TrialState.READY, fresh.state)
                same(null, fresh.checks)
                same(TrialState.CONFLICT, trial.storage.history.read().single().state)
                same(main.head, git.head(repo))
            }
        }
    }
    test(
        "Returning a tested result revokes the old decision, keeps files and requires a new run after corrections"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val run = contract()
                val config = CheckInput(listOf("git rev-parse HEAD"), 25)
                val tested = CheckedTrial.run(app, repo, run, config, true)
                tested.review()
                val checked = tested.result
                val before = trial.localDiff(checked)
                yes("Мой клиент.kt" in before.diff && "String = seats()" in before.diff)
                yes(bench.provider.requests.isEmpty())
                blocked { trial.returnForChanges(checked, false) }
                same(checked, trial.latest())
                val stop = Cancel().also { it.cancel() }
                yes(
                    runCatching {
                            TrialIntegration(app, repo, stop).returnForChanges(checked, true)
                        }
                        .isFailure
                )
                same(checked, trial.latest())
                val returned = trial.returnForChanges(checked, true)
                same(TrialState.RETURNED, returned.state)
                same(returned, TrialIntegration(app, repo).latest())
                blocked { trial.accept(tested, config, true) }
                blocked { CheckedTrial.run(app, repo, returned, config, true) }
                same(main.head, git.head(repo))
                yes(Files.isRegularFile(Path.of(returned.folder!!).resolve("API.kt")))
                yes(trial.clarification(returned, b).isNotBlank())
                trial.discard(returned, true)
                val receipt = TrialIntegration(app, repo).storage.history.read().single()
                same(TrialState.RETURNED, receipt.state)
                same(checked.checks!!.id, receipt.run)
                same(checked.candidate!!.commit, receipt.commit)
                same(listOf("0"), receipt.results)
                yes(receipt.verified)
                change(b, "Мой клиент.kt" to "val seatsLeft: Int = seats()\n")
                val fresh = build()
                yes(
                    fresh.id != receipt.trial &&
                        fresh.candidate!!.commit != receipt.commit &&
                        fresh.checks == null
                )
                val pass = CheckedTrial.run(app, repo, fresh, config, true)
                blocked { trial.accept(pass, config, true) }
                pass.review()
                val accepted = trial.accept(pass, config, true)
                same(fresh.candidate!!.commit, git.head(repo))
                trial.discard(accepted, true)
                same(
                    listOf(TrialState.ACCEPTED, TrialState.RETURNED),
                    trial.storage.history.read().map { it.state },
                )
                TrialFixture().use { other -> yes(other.trial.storage.history.read().isEmpty()) }
            }
        }
    }
    test(
        "Dirty targets block only acceptance, moved heads and edited candidates invalidate the preview"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val run = contract()
                same(TargetCheck(), trial.availability(run))
                val file = repo.resolve("Example.kt")
                Files.writeString(file, "my changes")
                val dirty = trial.availability(run)
                yes(!dirty.stale && dirty.blocker != null)
                val config = CheckInput(listOf("git rev-parse HEAD"), 25)
                val checked = CheckedTrial.run(app, repo, run, config, true)
                yes(checked.result.checks!!.passed)
                same("my changes", Files.readString(file))
                sh(repo, "git", "add", ".")
                sh(repo, "git", "commit", "-qm", "new target")
                yes(trial.availability(checked.result).stale)
                blocked { trial.localDiff(checked.result) }
                blocked { trial.clarification(checked.result, a) }
                blocked { trial.returnForChanges(checked.result, true) }
                checked.review()
                blocked { trial.accept(checked, config, true) }
                same("my changes", Files.readString(file))
            }
        }
    }
    test(
        "Reruns archive failures and skipped commands without storing skipped command text or executable decisions"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val trialRun = contract()
                val input =
                    CheckInput(
                        listOf("git rev-parse --verify refs/heads/absent", "echo unused"),
                        15,
                    )
                val fail = CheckedTrial.run(app, repo, trialRun, input, true).result
                val repeat = CheckedTrial.run(app, repo, fail, input, true).result
                val receipt = trial.storage.history.read().single()
                same(fail.checks!!.id, receipt.run)
                same(
                    listOf(fail.checks.commands.first().exitCode.toString(), "NOT_RUN"),
                    receipt.results,
                )
                yes(!receipt.verified && "unused" !in receipt.toString())
                same(listOf(input.commands.first(), ""), receipt.labels)
                Files.writeString(Path.of(repeat.folder!!).resolve("API.kt"), "local")
                yes(trial.availability(repeat).stale)
                blocked { trial.discard(repeat, true) }
                same(listOf(receipt), trial.storage.history.read())
            }
        }
    }
}
