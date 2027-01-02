// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.editor.SearchPaths
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.file.TaskFiles
import yuphy.engine.git.Git

internal val staleEdit
    get() =
        tr(
            "The file, rights or task changed. Check the comparison and start again.",
            "Файл, права или задача изменились. Сверьте изменения и начните заново.",
        )
internal val cannotWrite
    get() =
        tr(
            "This plan allows preview only. Check the task, mode and profile.",
            "В этом плане доступен только просмотр. Проверьте задачу, режим и профиль.",
        )

internal fun byteVersion(bytes: ByteArray): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

internal data class FileStamp(
    val path: String,
    val parent: String,
    val id: String,
    val digest: String,
)

internal class SourceImage(val stamp: FileStamp, val bytes: ByteArray)

internal data class EditBase(
    val task: String,
    val head: String,
    val index: String,
    val revision: String,
    val root: String,
)

internal class EditTree(
    private val app: AppServices,
    val task: WorkTask,
    private val cancel: Cancel,
) {
    val root = task.dir
    val storage = app.editorStorage
    private val git = TaskTrees(app, cancel, true)

    fun identity(file: Path) = checkNotNull(storage.checkedIdentity(file)) { staleEdit }

    fun base(version: Revision): EditBase {
        cancel.check()
        check(version.task == task && task.environment == "local" && git.read(task.id) == task) {
            staleEdit
        }
        git.verify(task)
        check(SpecStore(app, task.origin).current(task) == version) { staleEdit }
        git.clean(root)
        return EditBase(task.id, git.head(root), index(), version.key, identity(root))
    }

    private fun index() = fingerprint(git.run(root, "ls-files", "-v", "--stage", "-z"))

    fun tracked(paths: List<String>) {
        val allowed =
            SearchPaths(root, app.dataDir(), Git(app), cancel)
                .files()
                .filter { candidate ->
                    paths.any { root.resolve(it).toString() == candidate.toString() }
                }
                .toSet()
        check(paths.all { root.resolve(it) in allowed }) { protectedCode }
        for (path in paths) {
            val entry =
                git.run(root, "--literal-pathspecs", "ls-files", "-v", "--stage", "-z", "--", path)
            check(entry.startsWith("H 100") && entry.substringAfter('\t') == path + "\u0000") {
                protectedCode
            }
        }
    }

    fun verify(base: EditBase, access: Access, dirty: Set<String>) {
        cancel.check()
        val policy = CapabilityPolicy.current(app, app.projects.describe(root))
        check(
            policy.mode() == CapabilityPolicy.Mode.TASK &&
                policy.decide(access, CapabilityPolicy.Effect.WRITE) ==
                    CapabilityPolicy.Decision.ALLOW
        ) {
            cannotWrite
        }
        check(task.id == base.task && git.read(task.id) == task && identity(root) == base.root) {
            staleEdit
        }
        git.verify(task)
        check(
            git.head(root) == base.head &&
                index() == base.index &&
                SpecStore(app, task.origin).current(task)?.key == base.revision
        ) {
            staleEdit
        }
        val status =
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
        check(
            status.split('\u0000').all {
                it.isEmpty() || (it.startsWith(" M ") && it.drop(3) in dirty)
            }
        ) {
            staleEdit
        }
        cancel.check()
    }

    fun image(path: String): SourceImage {
        cancel.check()
        check(sourcePath(path)) { protectedCode }
        val file = root.resolve(path)
        check(TaskFiles.safe(root, file) && storage.writable(root, file)) { staleEdit }
        val parent = identity(file.parent)
        val id = identity(file)
        val bytes = read(file)
        check(
            TaskFiles.safe(root, file) && id == identity(file) && parent == identity(file.parent)
        ) {
            staleEdit
        }
        return SourceImage(FileStamp(path, parent, id, byteVersion(bytes)), bytes)
    }

    fun read(file: Path): ByteArray {
        val size = TabContent.MAX_TEXT.toInt()
        val bytes = Files.newInputStream(file, NOFOLLOW_LINKS).use { it.readNBytes(size + 1) }
        check(bytes.size <= size && 0.toByte() !in bytes) { unsupportedEncoding }
        return bytes
    }
}

private val sources =
    setOf("java", "kt", "js", "ts", "py", "go", "rs", "cs", "cpp", "c", "swift", "scala")
private val guarded =
    Regex(
        """(?i)(test|spec\.|fixture|snapshot|golden|benchmark|checkstyle|gradle|junit|mock|__|^build$|^scripts?$|^ci$|^setup\.py$|^noxfile\.py$|\.config\.|^gulpfile\.|^webpack\.|^makefile)"""
    )

internal fun sourcePath(path: String): Boolean =
    path.length in 1..512 &&
        path.substringAfterLast('.') in sources &&
        !Secrecy.isSecretFile(path) &&
        path.none { it.isISOControl() || it in "\\:" } &&
        path.split('/').none { it.isBlank() || it.startsWith(".") || guarded.containsMatchIn(it) }

/** Conservative boundaries for the pilot. Uncertain declarations require a manual edit. */
internal object ProtectedLines {
    private val protected =
        Regex(
            """(?i)(\b(class|interface|enum|public|protected|package|import|export|assert\w*|main|func|fn|fun|def|function|test|describe|expect|require|assertionerror|exit|process|runtime|system|eval)\b|@\w+|#|/\*|\*/|//|[{}]|\\u[0-9a-f])"""
        )
    private val entry = Regex("""(?i)\bmain\b|@\w*test\b|\btest\w*\s*\(|\b(?:describe|it)\s*\(""")
    private val testing = Regex("""(?i)@\w*test\b|\btest\w*\s*\(|\b(?:describe|it)\s*\(""")
    private val declaration =
        Regex("""(?m)^\s*(?!return\b|throw\b)(?:\w[.<>,?\[\]\w]*+\s+){1,5}\w+\s*\(""")
    private val method =
        Regex(
            """^\s*(?:(?:private|static|final|internal|override|suspend|inline|async)\s+)*(?:fun|def|function|[A-Za-z_][\w.<>?,\[\]]*)\s+([A-Za-z_]\w*)\s*\([^()]*\)\s*(?:\{|:)\s*$"""
        )

    fun checkLines(text: String, source: ExactSource, newText: String) {
        val rows = text.lineSequence().take(source.last).toList()
        val previous = rows.take(source.first - 1)
        check(previous.none { testing.containsMatchIn(it) }) { protectedCode }
        val last = previous.lastOrNull { it.isNotBlank() }?.trimEnd().orEmpty()
        check(!last.endsWith("(") && !last.endsWith(",") && !last.endsWith("@")) { protectedCode }
        val lastBoundary = previous.indexOfLast { entry.containsMatchIn(it) }
        if (lastBoundary >= 0) {
            val next =
                previous.indexOfLast { row ->
                    val m = method.matchEntire(row)
                    m != null &&
                        row.trimStart().substringBefore(' ') !in
                            setOf("new", "return", "throw", "else") &&
                        !entry.containsMatchIn(row) &&
                        !guarded.containsMatchIn(m.groupValues[1])
                }
            check(next > lastBoundary) { protectedCode }
        }
        val after =
            newText
                .lineSequence()
                .drop(source.first - 1)
                .take(
                    source.last - source.first + 1 + newText.count { it == '\n' } -
                        text.count { it == '\n' }
                )
                .joinToString("\n")
        check(
            after.isNotBlank() &&
                listOf(source.selection, after).none {
                    protected.containsMatchIn(it) ||
                        declaration.containsMatchIn(it) ||
                        testing.containsMatchIn(it)
                }
        ) {
            protectedCode
        }
    }
}
