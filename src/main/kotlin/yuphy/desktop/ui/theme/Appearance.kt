// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.ui.graphics.Color
import yuphy.desktop.common.tr

private val midnight =
    DARK.copy(
        bg = Color(0xFF0B1420),
        panel = Color(0xFF101E2D),
        raise = Color(0xFF192C3E),
        line = Color(0xFF2A4054),
        ink = Color(0xFFE4F0FA),
        mute = Color(0xFF9CB4C9),
        accent = Color(0xFF60DFCD),
        on = Color(0xFF072427),
        soft = Color(0xFF153D43),
        add = Color(0xFF113C38),
        del = Color(0xFF412637),
        ok = Color(0xFF8AE2A6),
        warn = Color(0xFFFFC980),
        keyword = Color(0xFFC2A7FF),
        string = Color(0xFF96E3CC),
        comment = Color(0xFF8FAAC1),
        name = Color(0xFF80C6FF),
        branches =
            BranchColors(
                Color(0xFF60DFCD),
                Color(0xFF9BD991),
                Color(0xFF89BDF8),
                Color(0xFFFFCD8B),
                Color(0xFFFF96AD),
                Color(0xFFA3B8CE),
            ),
    )

private val paper =
    LIGHT.copy(
        bg = Color(0xFFEDE8DF),
        panel = Color(0xFFFFFCF5),
        raise = Color(0xFFF5F0E7),
        line = Color(0xFFDBD3C6),
        ink = Color(0xFF302B25),
        mute = Color(0xFF685F55),
        accent = Color(0xFF993E21),
        soft = Color(0xFFF8E3D5),
        add = Color(0xFFE6F1DF),
        del = Color(0xFFFAE2DA),
        ok = Color(0xFF326642),
        warn = Color(0xFF825000),
        keyword = Color(0xFF843D7F),
        string = Color(0xFF326642),
        number = Color(0xFF98431C),
        comment = Color(0xFF70695F),
        name = Color(0xFF255B86),
        branches =
            BranchColors(
                Color(0xFF963913),
                Color(0xFF17523A),
                Color(0xFF2665A0),
                Color(0xFF7B5100),
                Color(0xFFA02D55),
                Color(0xFF655C52),
            ),
    )

enum class Appearance(val id: String, val palette: Palette) {
    Dark("dark", DARK),
    Light("light", LIGHT),
    Midnight("midnight", midnight),
    Paper("paper", paper);

    val title: String
        get() =
            when (this) {
                Dark -> tr("Dark", "Тёмная")
                Light -> tr("Light", "Светлая")
                Midnight -> tr("Midnight", "Полночь")
                Paper -> tr("Paper", "Бумага")
            }

    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: Dark
    }
}
