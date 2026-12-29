// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import yuphy.desktop.application.bb.ServerOptions
import yuphy.desktop.domain.bb.BbMachine
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.*

@OptIn(ExperimentalComposeUiApi::class)
internal fun bbMachineFieldTests() {
    test("A single registered bb machine still needs a visible explicit selector") {
        val only = BbMachine("host-A", "Computer", true, false, true)
        val options = ServerOptions(emptyList(), emptyList(), listOf(only))
        onUi {
            val scene =
                ImageComposeScene(620, 300) {
                    MachineField(BbServer(ssh = false), options) {
                        error("No implicit machine selection")
                    }
                }
            try {
                scene.render().close()
                fun SemanticsNode.interactive(): Boolean =
                    config.getOrNull(SemanticsActions.OnClick) != null ||
                        children.any { it.interactive() }
                yes(scene.semanticsOwners.any { it.rootSemanticsNode.interactive() })
            } finally {
                scene.close()
            }
        }
    }
}
