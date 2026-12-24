// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test

internal fun homeFolderTests() {
    test(
        "the folder of the program: a new one, the one of Digital Agent, the one that is asked for"
    ) {
        val user = Files.createTempDirectory("user")
        val own = user.resolve(".yuphy")
        val old = user.resolve(".digital-agent")
        fun home(vararg variables: Pair<String, String>) = HomeFolder.find(mapOf(*variables), user)
        same(own, home())
        // a server of bb on the same computer keeps its copies there: that is not our work
        Files.createDirectories(own.resolve("tmp"))
        use(old)
        same(old, home())
        use(own)
        same(own, home())
        same(Path.of("/x"), home("YUPHY_HOME" to "/x", "DIGITAL_AGENT_HOME" to "/y"))
        same(Path.of("/y"), home("YUPHY_HOME" to "", "DIGITAL_AGENT_HOME" to "/y"))
    }
}

private fun use(folder: Path) {
    Files.writeString(Files.createDirectories(folder).resolve("settings.json"), "{}")
}
