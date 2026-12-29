// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.engine.common.Secrecy

/** The explicit save-as action may only create a new file inside this project. */
internal fun ProjectScope.copyInProject(source: Path, target: Path) {
    val root = base.toRealPath()
    fun allowed(path: Path) =
        path.startsWith(base) &&
            path == path.normalize() &&
            base.relativize(path).none { it.toString().equals(".git", true) } &&
            !Secrecy.isSecretFile(path.fileName.toString())
    require(!talk && allowed(source) && allowed(target))
    require(source.toRealPath() == root.resolve(base.relativize(source)))
    require(target.parent.toRealPath() == root.resolve(base.relativize(target.parent)))
    services.editorStorage.saveCopy(base, source, target)
}
