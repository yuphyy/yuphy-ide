// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import yuphy.desktop.domain.text.Token

/** Colors of the window. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val panel: Color,
    val raise: Color,
    val line: Color,
    val ink: Color,
    val mute: Color,
    val accent: Color,
    val on: Color,
    val soft: Color,
    val add: Color,
    val del: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val name: Color,
    val branches: BranchColors,
) {
    fun of(t: Token): Color =
        when (t) {
            Token.PLAIN -> ink
            Token.KEYWORD -> keyword
            Token.STRING -> string
            Token.NUMBER -> number
            Token.COMMENT -> comment
            Token.NAME -> name
        }
}

val DARK =
    Palette(
        true,
        bg = Color(0xFF15171C),
        panel = Color(0xFF1D2027),
        raise = Color(0xFF272B34),
        line = Color(0xFF303541),
        ink = Color(0xFFE3E6EC),
        mute = Color(0xFF99A1B0),
        accent = Color(0xFF86A8FF),
        on = Color(0xFF10131A),
        soft = Color(0xFF2A3450),
        add = Color(0xFF1D3529),
        del = Color(0xFF402529),
        ok = Color(0xFF6FC795),
        warn = Color(0xFFE6B566),
        bad = Color(0xFFF2918C),
        keyword = Color(0xFFC79BF0),
        string = Color(0xFF8FCF9F),
        number = Color(0xFFE6B566),
        comment = Color(0xFF8A93A3),
        name = Color(0xFF86A8FF),
        branches =
            BranchColors(
                Color(0xFF95B7FF),
                Color(0xFF70D3B0),
                Color(0xFFC2A5F7),
                Color(0xFFF0C37D),
                Color(0xFFFF999C),
                Color(0xFFA6AFBF),
            ),
    )

val LIGHT =
    Palette(
        false,
        bg = Color(0xFFE6E9EF),
        panel = Color(0xFFFFFFFF),
        raise = Color(0xFFF1F3F7),
        line = Color(0xFFD6DBE4),
        ink = Color(0xFF1D2330),
        mute = Color(0xFF596275),
        accent = Color(0xFF2F5BD0),
        on = Color(0xFFFFFFFF),
        soft = Color(0xFFE2EAFD),
        add = Color(0xFFDFF3E6),
        del = Color(0xFFFBE3E3),
        ok = Color(0xFF1F7A48),
        warn = Color(0xFF8F5B00),
        bad = Color(0xFFB3322C),
        keyword = Color(0xFF7A35B5),
        string = Color(0xFF1F7A48),
        number = Color(0xFF8F5B00),
        comment = Color(0xFF667085),
        name = Color(0xFF2F5BD0),
        branches =
            BranchColors(
                Color(0xFF264DAE),
                Color(0xFF146649),
                Color(0xFF7042A2),
                Color(0xFF805302),
                Color(0xFFAA303F),
                Color(0xFF505F76),
            ),
    )

val LocalPalette = staticCompositionLocalOf { DARK }

val c: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

val Sans =
    FontFamily(
        Font("fonts/Inter_400Regular.ttf", FontWeight.Normal, FontStyle.Normal),
        Font("fonts/Inter_400Regular_Italic.ttf", FontWeight.Normal, FontStyle.Italic),
        Font("fonts/Inter_500Medium.ttf", FontWeight.Medium, FontStyle.Normal),
        Font("fonts/Inter_600SemiBold.ttf", FontWeight.SemiBold, FontStyle.Normal),
    )

val Mono =
    FontFamily(
        Font("fonts/JetBrainsMono_400Regular.ttf", FontWeight.Normal, FontStyle.Normal),
        Font("fonts/JetBrainsMono_500Medium.ttf", FontWeight.Medium, FontStyle.Normal),
    )

fun sans(color: Color, size: TextUnit = 13.sp, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        color = color,
        fontSize = size,
        fontWeight = weight,
        fontFamily = Sans,
        lineHeight = size * 1.5f,
    )

fun mono(color: Color, size: TextUnit = 12.5.sp) =
    TextStyle(color = color, fontSize = size, fontFamily = Mono, lineHeight = size * 1.6f)
