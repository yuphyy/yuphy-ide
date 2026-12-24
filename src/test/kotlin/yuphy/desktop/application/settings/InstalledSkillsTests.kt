// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.settings

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun installedSkillsTests() {
    test("skills: archives are added, a bad one is named and does not stop the others") {
        val dir = Files.createTempDirectory("skills")
        val skills = InstalledSkills(dir.resolve("installed"))
        yes(skills.list().isEmpty())
        val bad = Files.writeString(dir.resolve("bad.zip"), "not an archive")
        val outcome = skills.add(listOf(bad, archive(dir, "alpha"), archive(dir, "beta")))
        yes(!outcome.good && outcome.text.startsWith("bad.zip: "), outcome.text)
        same(listOf("alpha", "beta"), skills.list().map { it.name() })
        same("Added: alpha", skills.add(listOf(archive(dir, "alpha"))).text)
        same(null, skills.remove("alpha"))
        same(listOf("beta"), skills.list().map { it.name() })
    }
}

private fun archive(dir: Path, name: String): Path {
    val file = dir.resolve("$name.zip")
    ZipOutputStream(Files.newOutputStream(file)).use { zip ->
        zip.putNextEntry(ZipEntry("$name/SKILL.md"))
        zip.write("---\nname: $name\ndescription: What $name does\n---\nDo it.\n".toByteArray())
    }
    return file
}
