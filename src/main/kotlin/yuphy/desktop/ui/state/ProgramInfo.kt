// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import yuphy.engine.common.Product

const val ATTRIBUTION = "${Product.NAME} — Abibulla Akimov"

/** Is given by the launcher. */
val VERSION: String = System.getProperty("yuphy.version") ?: "dev"
