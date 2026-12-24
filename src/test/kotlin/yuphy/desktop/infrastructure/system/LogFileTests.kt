// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.file.Files
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun logFileTests() {
    test("secrecy: the on-disk log masks messages, exceptions and their causes") {
        val dir = Files.createTempDirectory("log")
        val log = LogFile(dir)
        val cause = IllegalStateException("TOKEN=Grove82River")
        log.write(
            "before-log\npassword=\"Coral97Hill\"\nafter-log",
            IllegalArgumentException(
                "operation failed\nsk-12345678901234567890uvw\nsee trace",
                cause,
            ),
        )
        log.write("next entry", null)
        val text = Files.readString(dir.resolve("log.txt"))
        for (visible in
            listOf(
                "before-log",
                "after-log",
                "operation failed",
                "see trace",
                "next entry",
                "LogFileTests.kt",
            )) yes(visible in text, "lost $visible")
        for (marker in listOf("Coral97Hill", "Grove82River", "12345678901234567890uvw")) yes(
            marker !in text,
            "protected value in log",
        )
    }
}
