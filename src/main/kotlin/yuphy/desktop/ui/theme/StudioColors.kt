// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import yuphy.desktop.domain.settings.SuitColor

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
    private val mint = Armor(Color(0xff4ddbc5), Color(0xff268ba5), Color(0xffb0ffe2))
    private val lilac = Armor(Color(0xffb094fc), Color(0xff7251c2), Color(0xffe5d1ff))
    private val blue = Armor(Color(0xff5fb8fa), Color(0xff3068b1), Color(0xffb7f4fc))
    private val orange = Armor(Color(0xffff914c), Color(0xffb64d34), Color(0xffffe39f))
    private val lime = Armor(Color(0xffaecd50), Color(0xff5d8834), Color(0xffe6ff93))
    private val rose = Armor(Color(0xfff193d5), Color(0xff9c4795), Color(0xffffdaf5))

    fun armor(color: SuitColor) =
        when (color) {
            SuitColor.GOLD -> gold
            SuitColor.CORAL -> coral
            SuitColor.MINT -> mint
            SuitColor.BLUE -> blue
            SuitColor.LILAC -> lilac
            SuitColor.ORANGE -> orange
            SuitColor.LIME -> lime
            SuitColor.ROSE -> rose
        }
}

internal data class Armor(val base: Color, val shade: Color, val shine: Color)
