// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

/**
 * Somebody who can answer. [place] is the id of a connection or of a server of bb, an empty [model]
 * means the main one there.
 */
data class ModelRef(val place: String, val model: String, val effort: String)
