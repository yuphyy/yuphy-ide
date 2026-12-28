// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import yuphy.desktop.common.OS_NAME
import yuphy.desktop.testing.*

/** The publish job runs on Linux, where both bash and GNU sha256sum are available. */
internal fun releaseTests() {
    if (!OS_NAME.startsWith("linux")) return
    fun runNodeTests(file: String) {
        val process = ProcessBuilder("node", "--test", file).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        yes(process.waitFor() == 0, output)
    }
    test("CI reuses only complete checks for the exact merged tree") {
        runNodeTests("scripts/ci-plan.test.js")
    }
    test("Source launchers, documentation and the npm package agree") {
        runNodeTests("scripts/distribution.test.js")
    }
    test("Release packages have matching checksums, with both text and binary runner formats") {
        val dir = Files.createTempDirectory("release files ")
        val archives =
            listOf("linux-x64.tar.gz", "mac-arm64.tar.gz", "windows-x64.zip").map {
                "yuphy-1.0.0-$it"
            }
        val names = archives + listOf("yuphy-ide-1.0.0.tgz", "yuphy.exe")
        fun hash(name: String) =
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(name.toByteArray()))
        val manifest = dir.resolve("SHA256SUMS")
        fun publish(): Boolean {
            val script = Path.of("scripts", "release-checksums.sh")
            val process =
                ProcessBuilder("bash", script.toString(), "1.0.0", dir.toString())
                    .redirectErrorStream(true)
                    .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val ok = process.waitFor() == 0
            yes(ok == Files.isRegularFile(manifest), output)
            return ok
        }
        try {
            for (name in names) Files.writeString(dir.resolve(name), name)
            for (name in archives) {
                val separator = if (name.endsWith(".zip")) " *" else "  "
                Files.writeString(dir.resolve("$name.sha256"), hash(name) + separator + name + "\n")
            }
            val exe = dir.resolve("yuphy.exe")
            Files.writeString(exe, "")
            yes(!publish())
            Files.writeString(exe, "yuphy.exe")
            val other = Files.writeString(dir.resolve("private.txt"), "unexpected")
            yes(!publish())
            Files.delete(other)
            val linux = archives.first()
            Files.writeString(dir.resolve(linux), "changed")
            yes(!publish())
            Files.writeString(dir.resolve(linux), linux)
            Files.writeString(dir.resolve("$linux.sha256"), hash(linux) + "  yuphy.exe")
            yes(!publish())
            Files.writeString(dir.resolve("$linux.sha256"), hash(linux) + "  " + linux)
            yes(publish())
            same(names.map { hash(it) + "  " + it }.toSet(), Files.readAllLines(manifest).toSet())
        } finally {
            Files.list(dir).use { files -> files.forEach { Files.delete(it) } }
            Files.delete(dir)
        }
    }
}
