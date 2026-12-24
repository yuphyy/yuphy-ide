// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

/**
 * Holds the rules of ARCHITECTURE.md: the layers know only what lies further inside, and packages
 * do not go in circles.
 */
internal fun architectureTests() {
    test("architecture: a layer knows only the ones inside it") {
        val inside =
            mapOf(
                "common" to setOf("common"),
                "domain" to setOf("common", "domain"),
                "application" to setOf("common", "domain", "application"),
                "infrastructure" to setOf("common", "domain", "application", "infrastructure"),
                "ui" to setOf("common", "domain", "application", "ui"),
            )
        for ((layer, known) in inside) for (file in filesOf("$DESKTOP.$layer")) for (import in
            file.imports) yes(
            !import.startsWith("$DESKTOP.") || layerOf(import) in known,
            "$file knows $import",
        )
    }

    test("architecture: only the outer layers touch the system and the window") {
        val files = listOf("java.nio.file.Files")
        val window = listOf("androidx.", "java.awt.", "javax.swing.", "com.sun.jna.")
        val network = listOf("java.net.http.", "java.net.Socket", "javax.net.")
        val forbidden =
            mapOf(
                "common" to window + network,
                "domain" to files + window + network,
                "application" to window + network,
                "infrastructure" to listOf("androidx.", "javax.swing."),
                "ui" to network,
            )
        for ((layer, foreign) in forbidden) for (file in filesOf("$DESKTOP.$layer")) {
            for (import in file.imports) yes(foreign.none(import::startsWith), "$file uses $import")
            // a picture from the clipboard becomes a file in ui.system, nothing else in the window
            // does
            if (layer == "ui" && !file.packageName.endsWith(".system"))
                yes("java.nio.file.Files" !in file.imports, "$file works with files itself")
            if (layer != "infrastructure")
                yes("ProcessBuilder(" !in file.text, "$file starts programs itself")
        }
    }

    test("architecture: the engine does not know the program") {
        for (file in filesOf(ENGINE)) for (import in file.imports) yes(
            !import.startsWith("yuphy.") || import.startsWith("$ENGINE."),
            "$file knows $import",
        )
    }

    test("architecture: packages do not go in circles") {
        for (part in
            listOf(
                ENGINE,
                "$DESKTOP.domain",
                "$DESKTOP.application",
                "$DESKTOP.infrastructure",
                "$DESKTOP.ui",
            )) {
            val packages = filesOf(part).groupBy { it.packageName }
            // the root of the engine puts its parts together, and it is allowed to be known by
            // nobody
            val needs =
                packages.mapValues { (name, files) ->
                    files
                        .flatMap { it.imports }
                        .map { it.substringBeforeLast('.') }
                        .filterTo(HashSet()) { it in packages && it != name }
                }
            val left = needs.keys.toMutableSet()
            while (true) if (!left.removeAll { name -> needs.getValue(name).none { it in left } })
                break
            yes(left.isEmpty(), "a circle among $left")
        }
    }
}

private const val DESKTOP = "yuphy.desktop"
private const val ENGINE = "yuphy.engine"

private class SourceFile(private val path: Path) {
    val text: String = Files.readString(path)
    val packageName: String = Regex("(?m)^package ([\\w.]+)").find(text)!!.groupValues[1]
    val imports: List<String> =
        Regex("(?m)^import (?:static )?([\\w.*]+)").findAll(text).map { it.groupValues[1] }.toList()

    override fun toString() = path.fileName.toString()
}

private fun layerOf(import: String) = import.removePrefix("$DESKTOP.").substringBefore('.')

/** Sources of a package and everything under it. The tests run in the folder of the project. */
private fun filesOf(packageName: String): List<SourceFile> {
    val root =
        Path.of("src", "main", if (packageName.startsWith(ENGINE)) "java" else "kotlin")
            .resolve(packageName.replace('.', '/'))
    return Files.walk(root)
        .use { all ->
            all.filter { it.toString().endsWith(".java") || it.toString().endsWith(".kt") }.toList()
        }
        .map(::SourceFile)
        .also { yes(it.isNotEmpty(), "no sources in $root") }
}
