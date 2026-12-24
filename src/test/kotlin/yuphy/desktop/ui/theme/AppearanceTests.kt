// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.nio.file.Files
import yuphy.desktop.application.settings.SettingsEditor
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun appearanceTests(b: Bench) {
    test("the native window icon follows each theme, custom colors and cancellation") {
        for (theme in Appearance.entries) {
            val original = Settings(theme = theme.id)
            val draft =
                original
                    .customize(theme, true)
                    .withColor(theme, ThemeColor.ACCENT, Color.Magenta)
                    .withColor(
                        theme,
                        ThemeColor.PANEL,
                        if (theme.palette.dark) Color.Black else Color.White,
                    )
            for (settings in listOf(original, draft, original)) {
                val palette = theme.colors(settings)
                val images = windowIcons(palette)
                yes(images.any { it.width == 16 } && images.last().width >= 256)
                for (image in images) {
                    val size = image.width
                    same(size, image.height)
                    same(0, image.getRGB(0, 0) ushr 24)
                    same(palette.panel.toArgb(), image.getRGB(size / 2, size / 2))
                    val pixels = image.getRGB(0, 0, size, size, null, 0, size)
                    yes(
                        pixels.any { it == palette.accent.toArgb() },
                        "Missing logo at $size for $theme",
                    )
                }
            }
        }
    }

    test("theme and motion survive saving a settings draft, restart and old files") {
        val old = SettingsFile.fromJson("""{"theme":"light"}""")
        yes(old.animations)
        same(LIGHT, Appearance.of(old.theme).palette)
        same(DARK, Appearance.of("unknown").palette)
        val folder = Files.createTempDirectory("appearance")
        val editor = b.services.run { SettingsEditor(keys, providerKeys, bb) }
        val now = old.copy(theme = "paper", animations = false)
        SettingsFile(folder).update { editor.merge(old, now) }
        val reopened = SettingsFile(folder).value
        same("paper", reopened.theme)
        yes(!reopened.animations)
        val order = generateSequence(Appearance.Dark) { it.next() }.take(4).toList()
        same(Appearance.entries.toList(), order)
        same(Appearance.Dark, order.last().next())
        same(4, order.map { it.palette.accent }.distinct().size)
    }
    test("each preset has distinct Git Flow lanes and readable badges") {
        for (theme in Appearance.entries) {
            val palette = theme.palette
            val roles = BranchRole.entries
            same(roles.size, roles.map { palette.branches[it] }.distinct().size)
            for (role in roles) {
                val color = palette.branches[role]
                yes(palette.branchOutline(color).contrast(palette.panel) >= 3f)
                for (active in listOf(true, false)) for (remote in listOf(true, false)) yes(
                    color.contrast(palette.badge(color, active, remote)) >= 4.5f,
                    "Unreadable label in $theme for $role",
                )
            }
        }
        for (role in BranchRole.entries) same(
            4,
            Appearance.entries.map { it.palette.branches[role] }.distinct().size,
        )
    }
    test("manual colors are saved per theme and can be disabled, restored or reset separately") {
        val paper = Appearance.Paper
        val dark = Appearance.Dark
        val old = SettingsFile.fromJson("""{"theme":"paper"}""")
        same(paper.palette, paper.colors(old))
        val branch = requireNotNull(parseColor("#264b63"))
        val accent = requireNotNull(parseColor("8CEEE0"))
        val edited =
            old.customize(paper, true)
                .withColor(paper, ThemeColor.FEATURE, branch)
                .customize(dark, true)
                .withColor(dark, ThemeColor.ACCENT, accent)
        val folder = Files.createTempDirectory("custom-colors")
        val editor = b.services.run { SettingsEditor(keys, providerKeys, bb) }
        SettingsFile(folder).update { editor.merge(edited, old) }
        val saved = SettingsFile(folder).value
        same(branch, paper.colors(saved).branches.feature)
        same(
            paper.palette.copy(branches = paper.palette.branches.copy(feature = branch)),
            paper.colors(saved),
        )
        same(accent, dark.colors(saved).accent)
        same(Appearance.Light.palette, Appearance.Light.colors(saved))
        val off = saved.customize(paper, false)
        same(paper.palette, paper.colors(off))
        same(branch, paper.colors(off.customize(paper, true)).branches.feature)
        same(paper.palette, paper.colors(saved.resetColors(paper)))
        same(accent, dark.colors(saved.resetColors(paper)).accent)
    }
    test("invalid colors are ignored and extreme colors preserve readability") {
        for (invalid in listOf("", "fff", "#XYZ000", "-12456", "#fffffe00")) yes(
            parseColor(invalid) == null
        )
        same("#12AB08", parseColor("12ab08")?.hex())
        for (theme in Appearance.entries) {
            for (color in listOf(Color.Black, Color.White, Color.Yellow, Color.Blue)) {
                val custom =
                    ThemeColor.entries.fold(Settings().customize(theme, true)) { current, slot ->
                        current.withColor(theme, slot, color)
                    }
                val p = theme.colors(custom)
                for (surface in listOf(p.panel, p.bg, p.raise, p.soft)) {
                    yes(p.ink.contrast(surface) >= 4.5f, "text $theme $color $surface")
                    yes(p.accent.contrast(surface) >= 4.5f, "accent $theme $color $surface")
                }
                yes(p.on.contrast(p.accent) >= 4.5f)
                for (role in BranchRole.entries) yes(p.branches[role].contrast(p.panel) >= 4.5f)
            }
        }
    }
}
