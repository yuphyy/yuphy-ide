// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.spec

import yuphy.desktop.application.AppServices
import yuphy.engine.common.Secrecy

internal class SpecPrivacy(app: AppServices) {
    private val connections = app.settings.value.connections()
    private val keys =
        connections
            .map { app.providerKeys.keyFor(it, connections) }
            .filter { it.isNotBlank() }
            .distinct()
    private val sensitive =
        Regex(
            """(?i)\b(?:password|passwd|bearer|authorization|secret|token|api[ _-]?key)\b["']?\s*[:= ]\s*\S+"""
        )

    fun safe(text: String) =
        !Secrecy.hasSecret(text) &&
            Secrecy.mask(text) == text &&
            keys.none { Secrecy.mask(text, it) != text } &&
            !sensitive.containsMatchIn(text) &&
            text.none { it.category == CharCategory.FORMAT || it.isISOControl() && it !in "\n\r\t" }
}
