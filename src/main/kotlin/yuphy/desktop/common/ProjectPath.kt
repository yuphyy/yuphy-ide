// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.common

import java.nio.file.InvalidPathException
import java.nio.file.Path

/** A command line, a saved path or a second launcher can use an incompatible encoding. */
fun projectPath(name: String): Path? =
    try {
        if (name.isEmpty() || '\uFFFD' in name) null else Path.of(name)
    } catch (_: InvalidPathException) {
        null
    }
