// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.settings.Settings

@Immutable
data class BranchColors(
    val main: Color,
    val develop: Color,
    val feature: Color,
    val release: Color,
    val hotfix: Color,
    val other: Color,
) {
    operator fun get(role: BranchRole): Color =
        when (role) {
            BranchRole.MAIN -> main
            BranchRole.DEVELOP -> develop
            BranchRole.FEATURE -> feature
            BranchRole.RELEASE -> release
            BranchRole.HOTFIX -> hotfix
            BranchRole.OTHER -> other
        }
}

internal enum class ThemeColor(val id: String, val role: BranchRole? = null) {
    ACCENT("accent"),
    BACKGROUND("background"),
    PANEL("panel"),
    TEXT("text"),
    MAIN("main", BranchRole.MAIN),
    DEVELOP("develop", BranchRole.DEVELOP),
    FEATURE("feature", BranchRole.FEATURE),
    RELEASE("release", BranchRole.RELEASE),
    HOTFIX("hotfix", BranchRole.HOTFIX),
    OTHER("other", BranchRole.OTHER);

    val title: String
        get() =
            when (this) {
                ACCENT -> tr("Accent", "Акцент")
                BACKGROUND -> tr("Background", "Фон")
                PANEL -> tr("Panels", "Панели")
                TEXT -> tr("Text", "Текст")
                MAIN -> tr("Main", "Основная")
                DEVELOP -> tr("Develop", "Разработка")
                FEATURE -> tr("Feature", "Функция")
                RELEASE -> tr("Release", "Релиз")
                HOTFIX -> tr("Hotfix", "Хотфикс")
                OTHER -> tr("Other", "Другие")
            }

    fun inPalette(p: Palette) =
        when (this) {
            ACCENT -> p.accent
            BACKGROUND -> p.bg
            PANEL -> p.panel
            TEXT -> p.ink
            else -> p.branches[requireNotNull(role)]
        }
}

internal fun Color.hex() = "#" + (toArgb() and 0xffffff).toString(16).padStart(6, '0').uppercase()

internal fun parseColor(value: String): Color? {
    val digits = value.trim().removePrefix("#")
    if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
    return Color(digits.toInt(16) or (0xff shl 24))
}

internal fun Settings.customize(theme: Appearance, enabled: Boolean) =
    copy(customThemes = if (enabled) customThemes + theme.id else customThemes - theme.id)

internal fun Settings.withColor(theme: Appearance, slot: ThemeColor, color: Color): Settings {
    val key = theme.id + "." + slot.id
    return copy(themeColors = themeColors + (key to color.hex()))
}

internal fun Settings.resetColors(theme: Appearance) =
    copy(themeColors = themeColors.filterKeys { !it.startsWith(theme.id + ".") })

internal fun Appearance.requested(settings: Settings, slot: ThemeColor): Color =
    settings.themeColors["$id.${slot.id}"]?.let(::parseColor) ?: slot.inPalette(palette)

internal fun Color.contrast(other: Color): Float {
    val a = luminance()
    val b = other.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

private fun Color.tint(towards: Color, amount: Float) =
    towards.copy(alpha = amount).compositeOver(this)

private fun Color.readableOn(surface: Color, minimum: Float = 4.5f): Color {
    if (contrast(surface) >= minimum) return this
    val end = if (surface.luminance() > 0.179f) Color.Black else Color.White
    var low = 0f
    var high = 1f
    repeat(9) {
        val mid = (low + high) / 2
        if (tint(end, mid).contrast(surface) < minimum) low = mid else high = mid
    }
    return tint(end, high)
}

internal fun Palette.branchOutline(color: Color) = panel.tint(color, 0.72f).readableOn(panel, 3f)

internal fun Palette.badge(color: Color, current: Boolean, remote: Boolean): Color {
    if (remote) return panel
    val tinted = panel.tint(color, if (current) 0.18f else 0.12f)
    return if (tinted.contrast(color) >= 4.5f) tinted else panel
}

/** Keep the selected theme's light or dark character, even for pasted colors. */
internal fun Appearance.colors(settings: Settings): Palette {
    if (id !in settings.customThemes || settings.themeColors.keys.none { it.startsWith("$id.") })
        return palette
    val base = palette
    if (
        ThemeColor.entries.none { it.role == null && requested(settings, it) != it.inPalette(base) }
    )
        return base.copy(branches = branchColors(settings, base.panel))
    val text = if (base.dark) Color.White else Color.Black
    fun surface(slot: ThemeColor) = requested(settings, slot).readableOn(text, 10f)
    val panel = surface(ThemeColor.PANEL)
    val bg = surface(ThemeColor.BACKGROUND)
    val changedPanel = panel != base.panel
    fun tint(original: Color, amount: Float) =
        if (changedPanel) panel.tint(text, amount) else original
    val raise = tint(base.raise, 0.05f)
    val hardest = listOf(panel, bg, raise).minBy { it.contrast(text) }
    val accent = requested(settings, ThemeColor.ACCENT).readableOn(hardest)
    val soft = if (!changedPanel && accent == base.accent) base.soft else panel.tint(accent, 0.13f)
    val accentText = accent.readableOn(soft)
    return base.copy(
        bg = bg,
        panel = panel,
        raise = raise,
        line = tint(base.line, 0.16f),
        ink = requested(settings, ThemeColor.TEXT).readableOn(hardest).readableOn(soft),
        mute = base.mute.readableOn(hardest),
        accent = accentText,
        on = base.on.readableOn(accentText),
        soft = soft,
        ok = base.ok.readableOn(hardest),
        warn = base.warn.readableOn(hardest),
        bad = base.bad.readableOn(hardest),
        keyword = base.keyword.readableOn(panel),
        string = base.string.readableOn(panel),
        number = base.number.readableOn(panel),
        name = base.name.readableOn(panel),
        comment = base.comment.readableOn(panel),
        branches = branchColors(settings, panel),
    )
}

private fun Appearance.branchColors(settings: Settings, panel: Color): BranchColors {
    fun branch(slot: ThemeColor) = requested(settings, slot).readableOn(panel)
    return BranchColors(
        branch(ThemeColor.MAIN),
        branch(ThemeColor.DEVELOP),
        branch(ThemeColor.FEATURE),
        branch(ThemeColor.RELEASE),
        branch(ThemeColor.HOTFIX),
        branch(ThemeColor.OTHER),
    )
}
