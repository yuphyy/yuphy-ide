package yuphy.desktop.application.port

import yuphy.desktop.domain.settings.Settings

interface SettingsStore {
    val value: Settings

    fun update(change: (Settings) -> Settings)
}
