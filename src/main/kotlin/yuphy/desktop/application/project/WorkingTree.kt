// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.HexFormat
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.Control
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Secrecy
import yuphy.engine.file.TaskFiles
import yuphy.engine.process.Shell

internal val staleCheck
    get() =
        tr(
            "Inputs or permissions changed. Review the command again.",
            "Входные данные или права изменились. Сверьте команду заново.",
        )
internal val manualCheck
    get() =
        tr(
            "Cannot verify these files safely. Check them manually.",
            "Не удалось безопасно сверить файлы. Проверьте их вручную.",
        )
internal val checkDenied
    get() =
        tr(
            "Check the permissions of the project, task, worker and chat. You can also check manually.",
            "Проверьте права проекта, задачи, исполнителя и чата. Можно проверить вручную.",
        )

internal data class WorkingVersion(
    val head: String,
    val index: String,
    val inputs: String,
    val outputs: String,
    val controls: String,
    val profile: String,
    val runner: String,
    val candidate: String,
    val shell: String,
    val clean: Boolean,
) {
    fun sameInputs(other: WorkingVersion) = copy(outputs = other.outputs) == other
}

/**
 * Includes ignored inputs and untracked files. Never make an exception for an entire build folder.
 */
internal class WorkingTree(private val session: EditSession) {
    private val task = session.task
    private val root = task.dir
    private val app = session.app
    private val request = session.request
    private val git = TaskTrees(app, session.cancel, true)
    private val storage = app.editorStorage

    private fun authority(): String {
        val settings = app.settings.value
        val agent = request.agent?.profile
        val origin = app.projects.describe(task.origin)
        val policy = CapabilityPolicy.current(app, app.projects.describe(root))
        val parent = CapabilityPolicy.current(app, origin)
        val limit = request.access
        check(
            task.environment == "local" &&
                app.gitEnabled(origin) &&
                app.checkAccess() &&
                limit.mayRun() &&
                !request.choice.readOnly &&
                request.choice.control != Control.RESTRICTED &&
                settings.config().maxSteps() > 1 &&
                (agent == null ||
                    agent.role == "work" &&
                        agent.terminal &&
                        agent.control != Control.RESTRICTED &&
                        agent.maxSteps != 1) &&
                policy.mode() == CapabilityPolicy.Mode.TASK &&
                listOf(policy, parent).all {
                    it.decide(limit, CapabilityPolicy.Effect.READ_PROJECT) ==
                        CapabilityPolicy.Decision.ALLOW &&
                        it.decide(limit, CapabilityPolicy.Effect.PROCESS) !=
                            CapabilityPolicy.Decision.DENY
                }
        ) {
            checkDenied
        }
        val catalog = TaskCatalog(app)
        catalog.requireFinished(task)
        val chat = catalog.history(task).chats.singleOrNull()
        if (chat != null) {
            val access =
                if (chat.access.isBlank()) settings.config().access() else Access.of(chat.access)
            check(!chat.archived && access == limit) { checkDenied }
        }
        val version = request.version
        val outline = version.outline
        val team = outline.team.ifEmpty { request.recipients.team }
        val worker = outline.worker.ifEmpty { request.recipients.worker }
        check(
            team == "alone" &&
                outline.spec.criteria.any { it.id == request.criterion } &&
                SpecStore(app, task.origin).current(task) == version &&
                session.currentProfile()
        ) {
            staleCheck
        }
        val plan = DevelopmentChecks(app, git).prerequisites(task, session.progress)
        check(plan?.assignmentStamp == request.stamp) { staleCheck }
        plan?.staffing?.let {
            check(it.current(settings) && it.matchesWorker(worker, team) && it.fits(outline)) {
                staleCheck
            }
        }
        check(session.current()) { staleCheck }
        session.cancel.check()
        return fingerprint(
            listOf(
                settings,
                app.providerKeys.revision,
                policy,
                parent,
                chat?.access,
                request.agent?.version,
                request.choice,
                request.scope,
                limit,
                version.key,
                request.criterion,
                request.stamp,
                worker,
                team,
            )
        )
    }

    fun snapshot(procedure: Procedure): WorkingVersion {
        session.cancel.check()
        check(task.environment == "local" && git.read(task.id) == task) { staleCheck }
        git.verify(task)
        val authority = authority()
        val head = git.head(root)
        val index = index()
        for (name in procedure.outputs) {
            check(
                TaskFiles.safe(root, root.resolve(name)) &&
                    git.result(root, "check-ignore", "-q", "--", name).ok() &&
                    git.run(root, "--literal-pathspecs", "ls-files", "-z", "--", name).isEmpty()
            ) {
                manualCheck
            }
        }
        val inputs = sortedMapOf<String, String>()
        val outputs = sortedMapOf<String, String>()
        val folder = storage.checkedIdentity(root) ?: error(manualCheck)
        var bytes = 0L
        var entries = 0
        val buffer = ByteArray(64 * 1024)
        fun visit(dir: Path) {
            check(root.relativize(dir).nameCount <= 64) { manualCheck }
            Files.newDirectoryStream(dir).use { paths ->
                for (path in paths) {
                    session.cancel.check()
                    if (dir == root && path.fileName.toString() == ".git") continue
                    val name = root.relativize(path).joinToString("/")
                    check(
                        ++entries <= 25000 &&
                            name.length <= 1024 &&
                            TaskFiles.safe(root, path) &&
                            !Secrecy.isSecretFile(name)
                    ) {
                        manualCheck
                    }
                    if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
                        visit(path)
                        continue
                    }
                    val before = attributes(path)
                    val id = storage.checkedIdentity(path) ?: error(manualCheck)
                    check(before.isRegularFile && before.size() <= MAX_BYTES - bytes) {
                        manualCheck
                    }
                    val digest = MessageDigest.getInstance("SHA-256")
                    Files.newInputStream(path, NOFOLLOW_LINKS).use { stream ->
                        while (true) {
                            session.cancel.check()
                            val count = stream.read(buffer)
                            if (count < 0) break
                            bytes += count
                            check(bytes <= MAX_BYTES) { manualCheck }
                            digest.update(buffer, 0, count)
                        }
                    }
                    val after = attributes(path)
                    check(
                        TaskFiles.safe(root, path) &&
                            id == storage.checkedIdentity(path) &&
                            before.size() == after.size() &&
                            before.lastModifiedTime() == after.lastModifiedTime()
                    ) {
                        staleCheck
                    }
                    val target = if (name in procedure.outputs) outputs else inputs
                    target[name] =
                        fingerprint(
                            listOf(
                                id,
                                after.lastModifiedTime().toString(),
                                Files.isExecutable(path),
                                HexFormat.of().formatHex(digest.digest()),
                            )
                        )
                }
            }
        }
        visit(root)
        val clean =
            git.run(
                    root,
                    "-c",
                    "core.fsmonitor=false",
                    "status",
                    "--porcelain=v1",
                    "-z",
                    "--untracked-files=all",
                    "--ignore-submodules=none",
                )
                .isEmpty()
        // A changed test or build script invalidates baseline comparisons even for a new consent.
        val runner = inputs.filterKeys { name -> name != request.scope.path || !sourcePath(name) }
        val candidate = TrialStorage(app, task.origin).read()
        git.verify(task)
        check(
            folder == storage.checkedIdentity(root) &&
                head == git.head(root) &&
                index == index() &&
                git.read(task.id) == task &&
                authority == authority()
        ) {
            staleCheck
        }
        return WorkingVersion(
            head,
            index,
            fingerprint(listOf(folder, inputs)),
            fingerprint(outputs),
            authority,
            fingerprint(
                listOf(
                    1,
                    procedure,
                    request.agent?.version,
                    request.criterion,
                    request.version.key,
                    task.id,
                )
            ),
            fingerprint(runner),
            fingerprint(listOf(candidate?.id, candidate?.candidate, candidate?.state)),
            Shell(app).toolName(),
            clean,
        )
    }

    private fun index() = fingerprint(git.run(root, "ls-files", "-v", "--stage", "-z"))

    private fun attributes(path: Path) =
        Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)

    companion object {
        private const val MAX_BYTES = 256L * 1024 * 1024
    }
}
