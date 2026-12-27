// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.GsonBuilder
import java.nio.ByteBuffer
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import yuphy.desktop.application.chat.ContextPreference
import yuphy.desktop.application.git.TaskReview
import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy

internal fun digestOf(text: String): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

/**
 * One reference can only name a changed line. File names and destinations never come from the
 * model.
 */
internal data class ReviewLine(
    val path: String,
    val number: Int,
    val removed: Boolean,
    val tasks: List<String>,
)

internal data class CandidateEvidence(
    val json: String,
    val digest: String,
    val lines: List<ReviewLine>,
    val withheld: Int,
    val preference: String?,
    val diff: String = "",
)

internal typealias ReviewPrivacy = yuphy.desktop.application.spec.SpecPrivacy

private const val MAX_FILES = 32
private const val MAX_EVIDENCE = 48000
private const val MAX_BLOB = 1_048_576
private val hunk = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@.*""")
private val regular = setOf("100644", "100755", "000000")

private data class SourceFacts(val id: String, val commit: String, val goal: String?)

private data class Patch(val path: String, val tasks: List<String>, val diff: List<String>)

private data class EvidenceCommand(
    val index: Int,
    val command: String,
    val state: TrialCheckState,
    val exitCode: Int?,
)

/**
 * Read immutable Git objects only. Skip whole files when safe disclosure or line attribution is
 * uncertain.
 */
internal class CandidateDiff(
    private val service: TrialIntegration,
    private val privacy: ReviewPrivacy,
) {
    private val git = service.git
    private val origin = service.origin
    private val filter = ContextFilter(service.app)

    fun collect(run: TrialResult): CandidateEvidence {
        val candidate = checkNotNull(run.candidate)
        val tasks = run.plan.sources.map { git.read(it.id) }
        val consent = ContextPreference(service.app, tasks.first()).read()
        val sources =
            tasks.mapIndexed { i, task ->
                SourceFacts(
                    task.id,
                    run.plan.sources[i].head,
                    consent?.let { filter.field(task.goal, 500) },
                )
            }
        val base = run.plan.target.head
        val owners =
            run.plan.sources.associate {
                it.id to TaskReview(git).compare(origin, it.base, it.head).toSet()
            }
        val references = mutableListOf<ReviewLine>()
        val patches = mutableListOf<Patch>()
        var room = MAX_EVIDENCE / 2
        for (path in run.paths.take(MAX_FILES)) {
            service.token.check()
            val ids = owners.filterValues { path in it }.keys.toList()
            if (
                ids.isEmpty() ||
                    !filter.safe(path) ||
                    Secrecy.isSecretFile(path) ||
                    path.startsWith(':') ||
                    path.contains('\\') ||
                    path.split('/').any { it in listOf("", ".", "..", ".git") }
            )
                continue
            val directories =
                listOf(origin, Path.of(run.folder!!)) + tasks.filter { it.id in ids }.map { it.dir }
            if (directories.any { ignored(it, path) }) continue
            val raw = patch(base, candidate.commit, path) ?: continue
            val refs = mutableListOf<ReviewLine>()
            val lines =
                numbered(raw) { line, removed ->
                    refs.add(ReviewLine(path, line, removed, ids))
                    refs.size + references.size
                }
            val size = lines.sumOf { it.length + 5 }
            if (refs.isEmpty() || size > room) continue
            references.addAll(refs)
            patches.add(Patch(path, ids, lines))
            room -= size
        }
        check(references.isNotEmpty()) {
            tr(
                "No shareable changed lines. Inspect the files locally.",
                "Нет доступных для передачи строк. Проверьте файлы локально.",
            )
        }
        val checks = run.checks
        val commands =
            checks?.commands?.mapIndexed { i, c ->
                EvidenceCommand(i + 1, filter.field(c.command, 300), c.state, c.exitCode)
            }
        val omitted = run.paths.size - patches.size
        val data =
            linkedMapOf(
                "target" to base,
                "candidate" to candidate.commit,
                "tree" to candidate.tree,
                "sources" to sources,
                "checksVerified" to (checks?.passed == true),
                "commands" to commands,
                "omittedFiles" to omitted,
                "patches" to patches,
            )
        val json = GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create().toJson(data)
        check(json.length <= MAX_EVIDENCE && privacy.safe(json)) {
            tr(
                "The review is too large or may contain secrets.",
                "Слишком много данных для ревью или возможны секреты.",
            )
        }
        val diff =
            patches.joinToString("\n\n") { patch ->
                patch.path +
                    "\n" +
                    patch.diff.joinToString("\n") { it.replaceFirst(Regex("""^\[\d+\] """), "") }
            }
        return CandidateEvidence(json, digestOf(json), references, omitted, consent, diff)
    }

    fun forTask(task: yuphy.desktop.application.git.WorkTask, head: String): Map<String, String> {
        val paths = TaskReview(git).compare(task.dir, task.base, head)
        val safe = linkedMapOf<String, String>()
        var remaining = 20000
        for (path in paths.take(MAX_FILES)) {
            if (
                path.startsWith(':') ||
                    path.contains('\\') ||
                    !filter.safe(path) ||
                    Secrecy.isSecretFile(path) ||
                    ignored(task.dir, path) ||
                    ignored(origin, path)
            )
                continue
            val raw = patch(task.base, head, path) ?: continue
            if (raw.length <= remaining) {
                safe[path] = raw
                remaining -= raw.length
            }
        }
        return safe
    }

    private fun ignored(folder: Path, path: String): Boolean =
        git.result(folder, "check-ignore", "--no-index", "--", path).code() != 1

    private fun patch(base: String, head: String, path: String): String? {
        val literal = ":(literal)$path"
        fun diff(vararg options: String) =
            git.raw(
                    origin,
                    "diff",
                    "--no-renames",
                    "--no-ext-diff",
                    "--no-textconv",
                    "--no-color",
                    *options,
                    base,
                    head,
                    "--",
                    literal,
                )
                .out()
        val meta = diff("--raw", "--no-abbrev", "-z").toString(Charsets.UTF_8)
        val fields = meta.substringBefore('\u0000').removePrefix(":").split(' ')
        if (
            fields.size != 5 ||
                meta.substringAfter('\u0000') != path + "\u0000" ||
                fields.take(2).any { it !in regular }
        )
            return null
        for (id in fields.subList(2, 4).filterNot { it.all { c -> c == '0' } }) {
            check(id.matches(Regex("[0-9a-f]{40}([0-9a-f]{24})?")))
            if (git.run(origin, "cat-file", "-s", id).toLong() > MAX_BLOB) return null
            val content = decode(git.raw(origin, "cat-file", "blob", id).out()) ?: return null
            if (!privacy.safe(content)) return null
        }
        val text =
            decode(
                diff(
                    "--unified=2",
                    "--output-indicator-new=+",
                    "--output-indicator-old=-",
                    "--output-indicator-context= ",
                )
            ) ?: return null
        return text.takeIf { it.length <= MAX_EVIDENCE && privacy.safe(it) }
    }

    private fun decode(bytes: ByteArray): String? =
        try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            // A non-UTF-8 blob cannot be quoted faithfully.
            null
        }

    private fun numbered(text: String, ref: (Int, Boolean) -> Int): List<String> = buildList {
        var old = 0
        var next = 0
        var active = false
        for (line in text.lineSequence()) {
            val match = hunk.matchEntire(line)
            if (match != null) {
                active = true
                old = match.groupValues[1].toInt()
                next = match.groupValues[2].toInt()
                add(line)
            } else if (active)
                when (line.firstOrNull()) {
                    '+' -> add("[${ref(next,false)}] +${next++} " + line.drop(1))
                    '-' -> add("[${ref(old,true)}] -${old++} " + line.drop(1))
                    ' ' -> {
                        old++
                        next++
                        add(line)
                    }
                }
        }
    }
}
