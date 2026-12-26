// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import java.nio.file.Path
import yuphy.engine.api.ProjectInfo

/** Projects that are open now. */
interface ProjectRegistry {
    /** The folder is there now: it may have been moved, or its disk is not connected. */
    fun exists(dir: Path): Boolean

    fun describe(dir: Path): ProjectInfo

    fun whileClosed(dir: Path, action: () -> Unit)

    fun open(dir: Path): ProjectInfo

    /** The place of ordinary conversations: an empty folder instead of a project. */
    fun talk(): ProjectInfo

    fun close(project: ProjectInfo)
}
