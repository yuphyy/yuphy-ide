// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.file.Files
import java.nio.file.Path
import yuphy.engine.common.Product

/** Where the program keeps settings, chats, skills and everything else of its own. */
object HomeFolder {
    /** It is there as soon as somebody has worked in the folder. */
    private const val SIGN = "settings.json"

    /**
     * Those who come from Digital Agent keep their folder: there is nothing to move, so nothing can
     * be lost. The launcher in npm/yuphy.js chooses in the same way.
     */
    fun find(environment: Map<String, String>, userHome: Path): Path {
        listOf("YUPHY_HOME", "DIGITAL_AGENT_HOME")
            .firstNotNullOfOrNull { environment[it]?.ifEmpty { null } }
            ?.let {
                return Path.of(it)
            }
        val own = userHome.resolve("." + Product.ID)
        val old = userHome.resolve("." + Product.OLD_ID)
        return if (!isUsed(own) && isUsed(old)) old else own
    }

    private fun isUsed(folder: Path) = Files.isRegularFile(folder.resolve(SIGN))
}
