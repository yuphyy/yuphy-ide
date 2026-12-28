// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import com.google.gson.annotations.SerializedName
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.domain.bb.BbAgent
import yuphy.desktop.domain.bb.BbCatalog
import yuphy.desktop.domain.bb.BbModel
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.GeneratedFile
import yuphy.desktop.domain.chat.MemoryNote
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.RosterMember
import yuphy.desktop.domain.chat.TodoItem
import yuphy.desktop.domain.chat.TokenUsage
import yuphy.desktop.domain.git.FinishPlan
import yuphy.desktop.domain.settings.AgentTeam
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.desktop.ui.state.ATTRIBUTION
import yuphy.engine.api.CodexModel

/** Holds the rules of AGENTS.md that a program can check. The tests run in the project folder. */
internal fun repositoryTests() {
    releaseTests()
    test("repository: files saved by older versions keep opening") {
        val now = SAVED.flatMapTo(sortedSetOf(), ::savedFields)
        val agreed = read(SAVED_FIELDS).lines().filterTo(sortedSetOf(), ::isField)
        val lost = agreed - now
        yes(lost.isEmpty(), "older files lose $lost: keep the names with @SerializedName")
        val fresh = now - agreed
        yes(fresh.isEmpty(), "new fields, add them to $SAVED_FIELDS:\n" + fresh.joinToString("\n"))
    }

    test("repository: a Russian text stands next to the English one") {
        for (file in sources()) if (file.toString().endsWithNone(RUSSIAN_ALLOWED)) {
            val rest = withoutTranslations(read(file))
            val line = rest.lines().indexOfFirst { CYRILLIC.containsMatchIn(it) }
            yes(line < 0, "$file:${line + 1} has Russian outside of tr(…), count(…) and Lang.t(…)")
        }
    }

    test("repository: files stay readable") {
        for (file in sources()) {
            val lines = read(file).lines().size
            yes(lines <= MAX_LINES, "$file has $lines lines, the limit is $MAX_LINES")
        }
        yes(read(RULES).length <= MAX_RULES, "$RULES goes into every request of an agent")
    }

    test("repository: a swallowed error says why") {
        for (file in sources()) yes(
            !Regex("catch \\([^)]*\\)\\s*\\{\\s*}").containsMatchIn(read(file)),
            "$file has an empty catch without a reason",
        )
    }

    test("repository: what the program never does") {
        val forbidden =
            mapOf(
                "opens a port" to Regex("\\b(ServerSocket|HttpServer|ServerSocketChannel)\\b"),
                "pushes by force" to Regex("\"--force(-with-lease)?\"|\"\\+(HEAD|refs)"),
                "writes numbers by the language of the system" to
                    Regex("(String\\.format\\(\"|\\.format\\(\")[^\\n]*%[\\d$,.]*[df]"),
            )
        for (file in sources()) for ((what, sign) in forbidden) yes(
            !sign.containsMatchIn(read(file)),
            "$file $what",
        )
    }

    test("repository: colors of the window come from the theme") {
        for (file in sources()) if ("ui" in file.map(Path::toString) && !file.isIn("theme"))
            yes("Color(0x" !in read(file), "$file has a color of its own")
    }

    test("repository: only the agreed libraries") {
        val libraries =
            Regex("(?m)^ +\\w*[iI]mplementation\\(\"?([\\w.]+(?::[\\w.-]+)?)")
                .findAll(read(Path.of("build.gradle.kts")))
                .map { it.groupValues[1] }
                .toList()
        same(LIBRARIES, libraries)
    }

    test("repository: the old name stands only where people have it on their disks") {
        for (file in sources()) if (file.toString().endsWithNone(OLD_NAME_ALLOWED))
            yes(
                !Regex("(?i)digital[ ._-]?agent|цифров\\S* агент").containsMatchIn(read(file)),
                "$file has the old name, take it from Product",
            )
    }

    test("repository: the application carries the license and the same credit as the source") {
        for (name in listOf("LICENSE", "NOTICE.md", "THIRD-PARTY.md")) {
            val copy = checkNotNull(Chat::class.java.getResource("/META-INF/yuphy/$name")) { name }
            same(read(Path.of(name)), copy.openStream().bufferedReader().use { it.readText() })
        }
        yes("> $ATTRIBUTION" in read(Path.of("NOTICE.md")).lines(), "check the author credit")
    }

    test("repository: one version everywhere") {
        val version =
            Regex("\"version\": *\"([^\"]+)\"").find(read(Path.of("package.json")))!!.groupValues[1]
        for (name in listOf("README.md", "docs/INSTALL.md", "docs/INSTALL.ru.md")) {
            val named =
                Regex("releases/download/v([\\d.]+)/yuphy-ide-([\\d.]+)\\.tgz")
                    .findAll(read(Path.of(name)))
                    .flatMapTo(HashSet()) { it.groupValues.drop(1) }
            same(setOf(version), named)
        }
        val described =
            read(Path.of("CHANGELOG.md")).split("\n## ").any {
                it.startsWith("$version\n") && CYRILLIC.containsMatchIn(it)
            }
        yes(described, "CHANGELOG.md does not tell in two languages about $version")
    }

    test("repository: the documents tell the truth") {
        for ((english, russian) in
            listOf(
                "docs/ARCHITECTURE.md" to "docs/ARCHITECTURE.ru.md",
                "docs/INSTALL.md" to "docs/INSTALL.ru.md",
            )) same(headings(english), headings(russian))
        val all =
            Files.walk(Path.of("")).use { paths ->
                paths
                    .filter { p -> p.none { it.toString() in GENERATED } }
                    .map { "/" + it.toString().replace('\\', '/') }
                    .toList()
            }
        for (name in
            listOf(
                "AGENTS.md",
                "docs/CONTEXT.md",
                "docs/ARCHITECTURE.md",
                "docs/ARCHITECTURE.ru.md",
            )) for (file in
            FILE_IN_TEXT.findAll(read(Path.of(name))).map { it.groupValues[1] }) yes(
            all.any { it.endsWith("/$file") },
            "$name speaks of $file, and there is no such file",
        )
    }
}

private const val MAX_LINES = 450
private const val MAX_RULES = 8_000
private val RULES = Path.of("AGENTS.md")
private val SAVED_FIELDS = Path.of("src", "test", "resources", "saved-fields.txt")
private val GENERATED =
    setOf("build", ".git", ".gradle", ".kotlin", ".jdk", ".idea", "node_modules")
private val CYRILLIC = Regex("[А-Яа-яЁё]")

/** `domain/Chat.kt` in a text; names of files of a user's project stand in plain quotes there. */
private val FILE_IN_TEXT = Regex("`([\\w./-]+\\.(?:kt|kts|java|js|yml|ps1|bat|sh|txt))`")

private val LIBRARIES =
    listOf(
        "compose.desktop.currentOs",
        "com.google.code.gson:gson",
        "net.java.dev.jna:jna",
        "org.apache.pdfbox:pdfbox",
    )

/** They look for Russian words in what people write, or name the languages. */
private val RUSSIAN_ALLOWED =
    listOf(
        "agent/Commands.java",
        "agent/Handover.java",
        "agent/Memory.java",
        "agent/SystemPrompt.java",
        "common/Secrecy.java",
        "document/Documents.java",
        "content/Markdown.java",
        "pdf/PdfForm.java",
        "git/BranchNames.kt",
        "git/CodeHistory.java",
        "llm/Efforts.java",
        "settings/CommitsPage.kt",
        "settings/GeneralPage.kt",
        "skill/AutoSkills.java",
        "tool/ToolResult.java",
    )

/** The name itself, a comment about a file with it and the variable people may have set. */
private val OLD_NAME_ALLOWED =
    listOf("common/Product.java", "agent/Handover.java", "system/HomeFolder.kt")

/** Everything that Gson writes to the disk. A new class of this kind belongs here. */
private val SAVED: List<Class<*>> =
    listOf(
        AnswerPart::class.java,
        BbAgent::class.java,
        BbCatalog::class.java,
        BbModel::class.java,
        BbServer::class.java,
        BbTask::class.java,
        Chat::class.java,
        ChatState::class.java,
        CodexModel::class.java,
        Connection::class.java,
        EditedFile::class.java,
        FinishPlan::class.java,
        GeneratedFile::class.java,
        MemoryNote::class.java,
        Message::class.java,
        RemoteFile::class.java,
        RosterMember::class.java,
        Settings::class.java,
        AgentTeam::class.java,
        TeamMember::class.java,
        TodoItem::class.java,
        TokenUsage::class.java,
        Class.forName("yuphy.desktop.application.bb.BbModelCatalog\$Saved"),
        Class.forName("yuphy.desktop.application.bb.ProjectMirror\$Notes"),
    )

/** "Settings.theme: String" for every field in the file. */
private fun savedFields(type: Class<*>): List<String> =
    type.declaredFields
        .filterNot { Modifier.isStatic(it.modifiers) || Modifier.isTransient(it.modifiers) }
        .map { field ->
            val name = field.getAnnotation(SerializedName::class.java)?.value ?: field.name
            val kind = field.genericType.typeName.replace(Regex("(?:[a-z]\\w*\\.)+"), "")
            "${type.simpleName}.$name: $kind"
        }

private fun isField(line: String) = line.isNotBlank() && !line.startsWith("#")

private fun read(file: Path): String = Files.readString(file)

private fun sources(): List<Path> =
    Files.walk(Path.of("src", "main")).use { all ->
        all.filter { it.toString().endsWith(".java") || it.toString().endsWith(".kt") }.toList()
    }

private fun Path.isIn(folder: String) = parent.fileName.toString() == folder

private fun String.endsWithNone(names: List<String>) =
    names.none { replace('\\', '/').endsWith("/$it") }

private fun headings(document: String): Int =
    read(Path.of(document)).lines().count { it.startsWith("## ") }

/** The source without the calls that hold both languages. */
private fun withoutTranslations(source: String): String {
    val out = StringBuilder(source)
    var from = 0
    while (true) {
        val call = TRANSLATION.find(out, from) ?: return out.toString()
        val end = endOfCall(out, call.range.last + 1)
        for (i in call.range.first until end) if (out[i] != '\n') out[i] = ' '
        from = end
    }
}

private val TRANSLATION = Regex("\\b(?:tr|count|Lang\\.t|Lang\\.both)\\(")

/** The place after the bracket that closes the call; brackets inside texts do not count. */
private fun endOfCall(source: CharSequence, begin: Int): Int {
    var depth = 1
    var text = false
    var i = begin
    while (i < source.length && depth > 0) {
        when (source[i]) {
            '\\' -> i++
            '"' -> text = !text
            '(' -> if (!text) depth++
            ')' -> if (!text) depth--
        }
        i++
    }
    return minOf(i, source.length)
}
