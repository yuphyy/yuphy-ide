// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.material.MaterialWork
import yuphy.engine.material.ReadRequest
import yuphy.engine.material.SourceRef

internal enum class EvidenceKind {
    SELECTION,
    DECLARATION,
    NEARBY,
    MATCH,
    TEST;

    fun title() =
        when (this) {
            SELECTION -> tr("Selected lines", "Выбранные строки")
            DECLARATION -> tr("Possible definition", "Возможное определение")
            NEARBY -> tr("Next to definition", "Рядом с определением")
            MATCH -> tr("Text match", "Совпадение текста")
            TEST -> tr("Possible test", "Возможный тест")
        }
}

internal data class CodeEvidence(
    val file: String,
    val line: Int,
    val version: String,
    val text: String,
    val kind: EvidenceKind,
) {
    val address
        get() = "$file:$line"
}

internal data class CodeContext(
    val target: CodeEvidence?,
    val candidates: List<CodeEvidence>,
    val related: List<CodeEvidence>,
    val skipped: Int,
    val truncated: Boolean,
    val versions: List<SourceRef>,
) {
    fun verify(cancel: Cancel) {
        versions.forEach {
            cancel.check()
            it.pin(cancel)
        }
    }
}

internal data class CodeScope(
    val symbol: String,
    val path: String = "",
    val first: Int = 0,
    val last: Int = first,
) {
    val valid
        get() =
            (symbol.isNotBlank() || first > 0) &&
                symbol.length <= 120 &&
                (symbol.isEmpty() ||
                    symbol.matches(Regex("""[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*(?:\([^()]*\))?"""))) &&
                (path.isEmpty() && first == 0 ||
                    path.isNotBlank() &&
                        path.split('/').none {
                            it in listOf(".", "..", "") ||
                                it.startsWith(".") ||
                                ':' in it ||
                                '\\' in it ||
                                Secrecy.isSecretFile(it)
                        }) &&
                first >= 0 &&
                last >= first &&
                (first != 0 || last == 0)

    companion object {
        fun suggest(text: String): CodeScope {
            val path =
                Regex("""(?:[\w.-]+/)+[\w.-]+\.[a-zA-Z0-9]+(?::\d+(?:-\d+)?)?""")
                    .find(text)
                    ?.value
                    .orEmpty()
            val lines = path.substringAfter(':', "").split('-')
            val name =
                Regex("""\b[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*\([^()\n]{0,80}\)""")
                    .find(text)
                    ?.value
                    .orEmpty()
            return CodeScope(
                name,
                path.substringBefore(':'),
                lines.first().toIntOrNull() ?: 0,
                lines.last().toIntOrNull() ?: 0,
            )
        }
    }
}

/** Literal evidence only. No language server, execution or working-directory changes. */
internal class CodeSearch(
    private val root: Path,
    private val owner: SourceRef.Owner,
    private val cancel: Cancel,
    private val safe: (String) -> Boolean,
) {
    fun find(paths: Sequence<Path>, query: CodeScope): CodeContext {
        require(query.valid) {
            tr("Choose a symbol or file and line range.", "Укажите символ либо файл и строки.")
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45)
        return MaterialWork.batch(cancel, deadline) { batch ->
            Scan(query, batch, deadline).run(paths)
        }
    }

    private inner class Scan(
        val query: CodeScope,
        val batch: MaterialWork.Batch,
        val deadline: Long,
    ) {
        val symbol = query.symbol.substringBefore('(').substringAfterLast('.')
        val literal = Regex("""(?<![\w$])${Regex.escape(symbol)}(?![\w$])""")
        val signature =
            query.symbol.substringAfter('(', "").substringBefore(')').filterNot {
                it.isWhitespace()
            }
        val qualifier = query.symbol.substringBefore('(').substringBeforeLast('.', "")

        fun accepts(it: CodeEvidence): Boolean {
            if (query.path.isNotBlank() && it.file != query.path) return false
            if (
                qualifier.isNotBlank() &&
                    !("/" + it.file.substringBeforeLast('.')).endsWith(
                        "/" + qualifier.replace('.', '/')
                    )
            )
                return false
            if ('(' !in query.symbol) return true
            val args = declaration.find(it.text.trim())?.groupValues?.get(1) ?: return false
            return args.filterNot { it.isWhitespace() } == signature ||
                args.split(',').joinToString(",") { arg ->
                    arg.trim().substringAfter(":").trim().substringBeforeLast(' ').filterNot {
                        it.isWhitespace()
                    }
                } == signature
        }

        val declaration =
            Regex(
                """^(?:(?:public|private|protected|open|override|final|static|abstract|internal|suspend|synchronized|inline|async)\s+)*(?:fun|def|function|[A-Za-z_][\w.<>?,\[\]]*)\s+${Regex.escape(symbol)}\s*\(([^()]*)\)"""
            )
        val selected = mutableListOf<CodeEvidence>()
        val definitions = mutableListOf<CodeEvidence>()
        val matches = mutableListOf<CodeEvidence>()
        val refs = mutableMapOf<String, SourceRef>()
        var bytes = 0
        var skipped = 0
        var truncated = false
        var cut = false
        var hidden = false

        fun run(paths: Sequence<Path>): CodeContext {
            var count = 0
            var scanned = 0L
            for (file in paths) {
                cancel.check()
                val name = root.relativize(file).joinToString("/")
                val explicit = name == query.path
                if (symbol.isEmpty() && !explicit) continue
                if (
                    name.split("/").any { it.startsWith(".") } ||
                        !safe(name) ||
                        Secrecy.isSecretFile(name)
                )
                    continue
                if (file.fileName.toString().substringAfterLast('.', "").lowercase() !in extensions)
                    continue
                if (++count > 60000 || scanned > 128L * 1024 * 1024 || truncated) {
                    truncated = true
                    break
                }
                try {
                    val source =
                        SourceRef.local(
                            root,
                            file,
                            SourceRef.Origin.PROJECT,
                            owner,
                            null,
                            16L * 1024 * 1024,
                        )
                    scanned += source.size()
                    read(source, explicit)
                } catch (e: IOException) {
                    cancel.check()
                    skipped++
                    if (explicit) hidden = true
                }
            }
            val choices =
                definitions.filter(::accepts).filter {
                    query.first == 0 || it.line in query.first..query.last
                }
            val exact =
                if (query.first > 0)
                    selected.firstOrNull()?.takeIf {
                        selected.size == query.last - query.first + 1 &&
                            !cut &&
                            (symbol.isEmpty() ||
                                choices.singleOrNull()?.line in query.first..query.last)
                    }
                else choices.singleOrNull()
            val target =
                exact?.takeUnless { hidden || truncated || (skipped > 0 && query.path.isEmpty()) }
            val linked =
                (selected + matches.filterNot { it.address == target?.address })
                    .distinctBy { it.address }
                    .sortedWith(
                        compareBy(
                            {
                                it.file.substringBeforeLast('/', "") !=
                                    target?.file?.substringBeforeLast('/', "")
                            },
                            { it.kind != EvidenceKind.SELECTION },
                            { it.kind != EvidenceKind.NEARBY },
                            { it.kind == EvidenceKind.TEST },
                            { it.file },
                            { it.line },
                        )
                    )
            val relevant =
                linked.filter {
                    it.kind == EvidenceKind.SELECTION ||
                        it.file.substringBeforeLast('/', "") ==
                            target?.file?.substringBeforeLast('/', "") ||
                        it.text.contains(symbol) && symbol.isNotEmpty()
                }
            val versions = (definitions + relevant).mapNotNull { refs[it.file] }.distinct()
            return CodeContext(
                target,
                definitions.sortedWith(compareBy({ it.file }, { it.line })),
                relevant,
                skipped,
                truncated || cut || hidden,
                versions,
            )
        }

        fun read(source: SourceRef, explicit: Boolean) {
            val range = ReadRequest.Range.lines(1, Int.MAX_VALUE)
            val request =
                ReadRequest(
                    source,
                    owner,
                    range,
                    ReadRequest.Purpose.PREVIEW,
                    "coding",
                    "",
                    Int.MAX_VALUE,
                    32768,
                    deadline,
                    cancel,
                ) {
                    !cancel.isCancelled
                }
            var cursor: ReadRequest.Cursor? = null
            val name = source.name()
            val test = name.substringAfterLast('/').contains("test", true) || "/test/" in name
            val sibling = query.path.substringAfterLast('/').substringBeforeLast('.')
            var continued = false
            var around = 0
            var comment = false
            var quoted = false
            val quote = "\"\"\""
            val language =
                name.substringAfterLast('.') in
                    setOf("java", "kt", "kts", "cs", "go", "ts", "js", "c", "cpp", "scala", "py")
            do {
                cancel.check()
                val report =
                    if (!explicit && !test && cursor == null)
                        request.codeMatches(batch, symbol) ?: return
                    else request.codePreview(cursor, batch)
                cancel.check()
                val block = report.block() ?: throw SourceRef.denied()
                val at = block.location()
                val next = report.next()
                val split = next != null && next.skip() > 0
                if (block.omitted() || report.unknownCoverage() || !safe(block.text())) {
                    skipped++
                    if (explicit) hidden = true
                    return
                }
                if (split || continued) {
                    skipped++
                    if (explicit) cut = true
                }
                val text = block.text()
                if (
                    explicit ||
                        test ||
                        comment ||
                        quoted ||
                        text.contains(quote) ||
                        text.contains("/*") ||
                        text.contains(symbol)
                ) {
                    for ((index, line) in text.lineSequence().withIndex()) {
                        cancel.check()
                        val no = at.first() + index
                        if (no > at.last() || continued && index == 0 || split && no == at.last())
                            continue
                        val trimmed = line.trim()
                        val blocked = comment || quoted || "/*" in trimmed || quote in trimmed
                        if (
                            !comment &&
                                quote in trimmed &&
                                !trimmed.startsWith("//") &&
                                trimmed.split(quote).size % 2 == 0
                        )
                            quoted = !quoted
                        if (!quoted && "/*" in trimmed) comment = true
                        if ("*/" in trimmed) comment = false
                        if (explicit && no in query.first..query.last) {
                            bytes += line.toByteArray().size + name.toByteArray().size + 160
                            if (bytes > 2097152) {
                                truncated = true
                                return
                            }
                            refs.putIfAbsent(name, source.withDigest(at.diskVersion()))
                            selected.add(
                                CodeEvidence(
                                    name,
                                    no,
                                    at.diskVersion(),
                                    line,
                                    EvidenceKind.SELECTION,
                                )
                            )
                        }
                        val kind =
                            when {
                                symbol.isNotEmpty() && literal.containsMatchIn(line) ->
                                    when {
                                        language &&
                                            !blocked &&
                                            trimmed.substringBefore(' ') !in
                                                setOf("return", "throw", "new", "yield") &&
                                            declaration.containsMatchIn(trimmed) ->
                                            EvidenceKind.DECLARATION
                                        test -> EvidenceKind.TEST
                                        else -> EvidenceKind.MATCH
                                    }
                                explicit &&
                                    no in (around + 1)..(around + 2) &&
                                    around > 0 &&
                                    trimmed.isNotBlank() -> EvidenceKind.NEARBY
                                test &&
                                    sibling.isNotEmpty() &&
                                    name.substringAfterLast('/').contains(sibling) &&
                                    '(' in line -> EvidenceKind.TEST
                                else -> continue
                            }
                        bytes += line.toByteArray().size + name.toByteArray().size + 160
                        if (bytes > 2097152) {
                            truncated = true
                            return
                        }
                        refs.putIfAbsent(name, source.withDigest(at.diskVersion()))
                        val evidence = CodeEvidence(name, no, at.diskVersion(), line, kind)
                        when (kind) {
                            EvidenceKind.DECLARATION -> {
                                definitions.add(evidence)
                                around =
                                    if (
                                        explicit &&
                                            query.first == 0 &&
                                            accepts(evidence) &&
                                            trimmed.endsWith("{")
                                    )
                                        no
                                    else 0
                            }
                            EvidenceKind.SELECTION -> error("selection")
                            else -> matches.add(evidence)
                        }
                    }
                }
                cursor = next
                continued = split
            } while (cursor != null)
        }
    }

    private companion object {
        val extensions =
            setOf(
                "java",
                "kt",
                "kts",
                "js",
                "ts",
                "jsx",
                "tsx",
                "go",
                "py",
                "rs",
                "c",
                "cpp",
                "cs",
                "h",
                "hpp",
                "rb",
                "php",
                "swift",
                "scala",
                "html",
                "css",
                "xml",
                "toml",
                "gradle",
                "properties",
                "sql",
                "sh",
                "yaml",
                "yml",
                "json",
                "txt",
                "md",
            )
    }
}
