// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import yuphy.desktop.domain.settings.Settings

interface SettingsStore {
    val value: Settings

    fun update(change: (Settings) -> Settings)
}
