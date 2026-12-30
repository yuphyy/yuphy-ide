// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.plannedPaths
import yuphy.desktop.application.spec.SpecPrivacy
import yuphy.desktop.application.spec.SpecStore
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.api.CapabilityPolicy.Effect
import yuphy.engine.common.Cancel
import yuphy.engine.file.TaskFiles
import yuphy.engine.mcp.TaskMcp

private const val MAX_BYTES = 256 * 1024

internal class PageProblem(val reason: String) : Exception(reason)

internal val stalePage
    get() =
        tr(
            "The task, file or permissions changed. Check the page again.",
            "Задача, файл или права изменились. Проверьте страницу заново.",
        )

internal data class PageChoice(val path: String, val page: Int, val method: TaskMcp.Method)

internal class PagePreview(
    val choice: PageChoice,
    val head: String,
    val branch: String,
    val first: Int,
    val last: Int,
    val size: Int,
    val call: TaskMcp,
) {
    private val used = java.util.concurrent.atomic.AtomicBoolean()

    fun claim() = used.compareAndSet(false, true)
}

/** Resolve only a commit in the managed task. Never open a working file through a mutable path. */
internal class TaskPages(private val scope: ProjectScope, val access: Access) {
    private val app = scope.services
    private val policy = CapabilityPolicy.current(app, scope.project)
    private val id = scope.taskId
    private val settings = app.settings.value

    fun current(): Boolean =
        id != null &&
            !scope.disposed &&
            app.taskWorkspace(scope.project) &&
            policy == CapabilityPolicy.current(app, scope.project) &&
            policy.mode() == CapabilityPolicy.Mode.TASK &&
            policy.role() == "" &&
            settings === app.settings.value &&
            listOf(Effect.READ_SELECTED, Effect.READ_PROJECT).all {
                policy.decide(access, it) == CapabilityPolicy.Decision.ALLOW
            }

    private fun validate(choice: PageChoice) {
        val path = choice.path
        if (
            choice.page !in 1..10000 ||
                path.length > 512 ||
                path != path.trim() ||
                path.split('/').any {
                    it.startsWith('.') || it.endsWith(' ') || it.endsWith('.')
                } ||
                path.substringAfterLast('.', "").lowercase() !in setOf("txt", "md", "kt", "java") ||
                runCatching { plannedPaths(path) }.getOrNull() != listOf(path) ||
                path.any { it.isISOControl() || it.category == CharCategory.FORMAT || it == '\\' }
        )
            throw PageProblem(
                tr(
                    "Enter a relative text file path and a positive page number.",
                    "Укажите относительный путь к текстовому файлу и положительный номер страницы.",
                )
            )
    }

    private fun verify(trees: TaskTrees, choice: PageChoice): Pair<String, String> {
        if (!current()) throw PageProblem(stalePage)
        val task = trees.read(requireNotNull(id))
        check(task.dir == scope.base)
        trees.verify(task)
        val file = task.dir.resolve(choice.path)
        if (
            !TaskFiles.safe(task.dir, file) ||
                !Files.isRegularFile(file, NOFOLLOW_LINKS) ||
                trees
                    .result(
                        task.dir,
                        "-c",
                        "core.fsmonitor=false",
                        "check-ignore",
                        "--no-index",
                        "-q",
                        "--",
                        choice.path,
                    )
                    .code() != 1
        )
            throw PageProblem(
                tr(
                    "Choose a regular file in this task outside hidden and ignored paths.",
                    "Выберите обычный файл задачи вне скрытых и игнорируемых путей.",
                )
            )
        val version = SpecStore(app, task.origin).read(task).active?.key.orEmpty()
        return trees.head(task.dir) to fingerprint(listOf(task, version, scope.project.key()))
    }

    private fun read(trees: TaskTrees, choice: PageChoice, head: String): Pair<String, String> {
        val path = choice.path
        val record =
            trees
                .raw(
                    scope.base,
                    "--no-replace-objects",
                    "--literal-pathspecs",
                    "ls-tree",
                    "-z",
                    "-l",
                    head,
                    "--",
                    path,
                )
                .text()
        val match =
            Regex(
                    """100(?:644|755) blob ([0-9a-f]{40}|[0-9a-f]{64}) +([0-9]+)\t""" +
                        Regex.escape(path) +
                        "\u0000"
                )
                .matchEntire(record)
                ?: throw PageProblem(
                    tr(
                        "Choose a text file from the latest commit.",
                        "Выберите текстовый файл из последнего коммита.",
                    )
                )
        val (blob, size) = match.destructured
        if (size.toLong() !in 1L..MAX_BYTES.toLong())
            throw PageProblem(
                tr("Choose a non-empty file up to 256 KiB.", "Выберите непустой файл до 256 КиБ.")
            )
        val data = trees.raw(scope.base, "--no-replace-objects", "cat-file", "blob", blob).out()
        check(data.size == size.toInt())
        val decoded = data.toString(StandardCharsets.UTF_8)
        val text = decoded.removePrefix("\uFEFF")
        val privacy = SpecPrivacy(app)
        if (
            !data.contentEquals(decoded.toByteArray()) ||
                text.isEmpty() ||
                !privacy.safe(path) ||
                !privacy.safe(text) ||
                text.lineSequence().any { !privacy.safe(it) }
        )
            throw PageProblem(
                tr(
                    "The file may contain private or non-text data. Choose another UTF-8 file.",
                    "В файле возможны секреты или нетекстовые данные. Выберите другой файл UTF-8.",
                )
            )
        val lines =
            text
                .removeSuffix("\n")
                .removeSuffix("\r")
                .lineSequence()
                .drop((choice.page - 1) * TaskMcp.LINES)
                .take(TaskMcp.LINES)
                .toList()
        val excerpt = lines.joinToString("\n")
        if (lines.isEmpty() || excerpt.codePointCount(0, excerpt.length) > TaskMcp.LIMIT)
            throw PageProblem(
                tr(
                    "Page missing or over 8,000 characters. Choose another page.",
                    "Страницы нет или она длиннее 8 000 символов. Выберите другую страницу.",
                )
            )
        return blob to excerpt
    }

    private fun source(choice: PageChoice, trees: TaskTrees): Pair<String, TaskMcp.Source> {
        trees.cancel.check()
        validate(choice)
        val (head, revision) = verify(trees, choice)
        val (blob, text) = read(trees, choice, head)
        val task = trees.read(requireNotNull(id))
        check(task.dir == scope.base && current())
        return head to
            TaskMcp.Source(
                task.common,
                task.id,
                task.path,
                revision + "@" + head,
                policy,
                access,
                choice.path,
                blob,
                choice.page,
                text,
            )
    }

    fun prepare(choice: PageChoice, cancel: Cancel): PagePreview {
        val trees = TaskTrees(app, cancel, true)
        val (head, source) = source(choice, trees)
        val call = TaskMcp(choice.method, source)
        cancel.check()
        return PagePreview(
            choice,
            head,
            trees.read(requireNotNull(id)).branch,
            source.first(),
            source.last(),
            source.excerpt().toByteArray().size,
            call,
        )
    }

    fun execute(preview: PagePreview, cancel: Cancel, confirmed: Boolean): TaskMcp.Result {
        check(preview.claim() && confirmed && preview.choice.method == preview.call.method())
        val trees = TaskTrees(app, cancel, true)
        val (head, source) = source(preview.choice, trees)
        check(head == preview.head)
        val result = preview.call.call(confirmed, source, cancel, ::current)
        val (now, revision) = verify(trees, preview.choice)
        cancel.check()
        check(current() && source.revision() == revision + "@" + now)
        return result
    }
}
