// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import yuphy.engine.api.ProjectInfo

/** What happens in the background and concerns the window. */
interface ServiceEvents {
    /** Files of the project may be different now. */
    fun projectChanged(project: ProjectInfo) {}

    /** Something waits for the user or has ended. */
    fun callUser() {}

    /** A command of the agent has printed something. */
    fun output(project: ProjectInfo, text: String) {}
}
