// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import yuphy.desktop.common.projectPath
import yuphy.desktop.ui.window.CHAT

/**
 * Arguments of the program: a folder to open, or "--chat" for an ordinary chat. "--check" opens the
 * window, waits a little and closes it: with it a build server finds out whether the program starts
 * at all.
 */
class StartOptions(args: Array<String>) {
    val chat = "--chat" in args
    val check = "--check" in args
    private val argument = args.firstOrNull { !it.startsWith("--") }
    val folder: String? = argument?.let(::projectPath)?.toAbsolutePath()?.normalize()?.toString()
    val invalidFolder = argument != null && folder == null

    /**
     * What a second start asks the open program for; an empty string only brings the window to the
     * front.
     */
    val request: String
        get() = if (chat) CHAT else folder ?: ""
}
