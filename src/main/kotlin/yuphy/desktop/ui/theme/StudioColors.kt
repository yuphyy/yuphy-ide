// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** Solid outlines keep the silhouettes legible on both day and night backgrounds. */
internal class StudioColors(private val p: Palette) {
    private fun shade(ink: Color, amount: Float) = ink.copy(alpha = amount).compositeOver(p.panel)

    val sky = shade(p.accent, if (p.dark) 0.14f else 0.11f)
    val horizon = shade(p.warn, if (p.dark) 0.10f else 0.07f)
    val distant = shade(p.accent, 0.13f)
    val roof = shade(p.accent, 0.21f)
    val window = p.panel.copy(alpha = 0.70f)
    val star = p.accent.copy(alpha = 0.46f)
    val desk = shade(p.accent, 0.08f)
    val edge = shade(p.accent, 0.30f)
    val outline = Color(0xff241e40)
    val screen = Color(0xff272e50)
    val glass = Color(0xff414c74)
    val keys = Color(0xff65739d)
    val light = Color(0xfffffaf0)
    val shadow = Color(0xff18172e).copy(alpha = 0.16f)
    val signal = Color(0xff8effdf)
    val warning = Color(0xffffcd5b)
    val alarm = Color(0xffff8682)
    val gold = Armor(Color(0xffffc449), Color(0xffdf763a), Color(0xffffec9c))
    val coral = Armor(Color(0xffff6875), Color(0xffbf365b), Color(0xffffb393))
    val mint = Armor(Color(0xff4ddbc5), Color(0xff268ba5), Color(0xffb0ffe2))
    val lilac = Armor(Color(0xffb094fc), Color(0xff7251c2), Color(0xffe5d1ff))
}

internal data class Armor(val base: Color, val shade: Color, val shine: Color)
