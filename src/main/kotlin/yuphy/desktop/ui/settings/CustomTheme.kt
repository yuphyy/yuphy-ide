// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Color as AwtColor
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*

@Composable
internal fun CustomTheme(theme: Appearance, draft: SettingsDraft) {
    val settings = draft.settings
    val enabled = theme.id in settings.customThemes
    var revision by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Tick(enabled, tr("Customize colors", "Настроить цвета вручную")) {
                draft.settings = settings.customize(theme, it)
            }
            Spacer(Modifier.weight(1f))
            if (enabled)
                Action(tr("Reset colors", "Сбросить цвета"), Look.QUIET, small = true) {
                    draft.settings = settings.resetColors(theme)
                    revision++
                }
        }
        if (!enabled) return@Column
        var slot by remember { mutableStateOf(ThemeColor.ACCENT) }
        Row(
            Modifier.fillMaxWidth().enterPanel(Unit).border(1.dp, c.line, round(10)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            ColorSlots(slot, Modifier.weight(0.43f)) { slot = it }
            Column(Modifier.weight(0.57f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                key(slot, revision) {
                    ColorEditor(theme.requested(settings, slot), slot.inPalette(c)) {
                        draft.settings = draft.settings.withColor(theme, slot, it)
                    }
                }
            }
        }
        Note(
            tr(
                "Preview only. Save to keep these colors for this theme.",
                "Это предпросмотр. Сохраните изменения, чтобы оставить цвета для этой темы.",
            )
        )
    }
}

@Composable
private fun ColorSlots(slot: ThemeColor, modifier: Modifier, choose: (ThemeColor) -> Unit) {
    val git = slot.role != null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Switch(listOf(false to tr("Interface", "Интерфейс"), true to "Git Flow"), git) {
            if (it != git) choose(if (it) ThemeColor.MAIN else ThemeColor.ACCENT)
        }
        val options = ThemeColor.entries.filter { (it.role != null) == git }
        for (pair in options.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (item in pair) {
                    val picked = item == slot
                    Row(
                        Modifier.weight(1f)
                            .height(32.dp)
                            .border(1.dp, if (picked) c.accent else c.line, round(7))
                            .press(round(7), if (picked) c.soft else c.panel, c.raise) {
                                choose(item)
                            }
                            .semantics { selected = picked }
                            .padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            Modifier.size(15.dp)
                                .background(item.inPalette(c), round(5))
                                .border(1.dp, c.ink.copy(alpha = 0.25f), round(5))
                        )
                        Label(item.title, Modifier.weight(1f), size = 12.sp, lines = 1)
                    }
                }
            }
        }
    }
}

private data class Tone(val hue: Float, val saturation: Float, val brightness: Float) {
    val color: Color
        get() = Color.hsv(hue * 360f, saturation, brightness)
}

private fun Color.tone(): Tone {
    val rgb = toArgb()
    val parts = AwtColor.RGBtoHSB(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255, null)
    return Tone(parts[0], parts[1], parts[2])
}

@Composable
private fun ColorEditor(initial: Color, applied: Color, change: (Color) -> Unit) {
    var tone by remember { mutableStateOf(initial.tone()) }
    var hex by remember { mutableStateOf(initial.hex()) }
    fun adjust(value: Tone, done: Boolean) {
        tone = value
        hex = value.color.hex()
        if (done) change(value.color)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(32.dp).background(tone.color, round(7)).border(1.dp, c.line, round(7)))
        Field(
            hex,
            { value ->
                hex = value.trim()
                parseColor(hex)?.let {
                    tone = it.tone()
                    change(it)
                }
            },
            Modifier.width(108.dp).semantics { contentDescription = "HEX" },
            "#RRGGBB",
            code = true,
        )
        if (parseColor(hex) == null)
            Label(
                tr("Use #RRGGBB", "Формат #RRGGBB"),
                Modifier.weight(1f),
                color = c.bad,
                size = 12.sp,
            )
        else if (initial.toArgb() != applied.toArgb())
            Label(
                tr("For contrast ", "Для контраста ") + applied.hex(),
                Modifier.weight(1f),
                size = 12.sp,
            )
    }
    Gradient(tr("Hue", "Оттенок"), tone.hue, (0..6).map { Color.hsv(it * 60f, 1f, 1f) }) {
        value,
        done ->
        adjust(tone.copy(hue = value), done)
    }
    Gradient(
        tr("Saturation", "Насыщенность"),
        tone.saturation,
        listOf(tone.copy(saturation = 0f).color, tone.copy(saturation = 1f).color),
    ) { value, done ->
        adjust(tone.copy(saturation = value), done)
    }
    Gradient(
        tr("Brightness", "Яркость"),
        tone.brightness,
        listOf(Color.Black, tone.copy(brightness = 1f).color),
    ) { value, done ->
        adjust(tone.copy(brightness = value), done)
    }
}

/** Drag locally and recolor the whole window only once, on release. */
@Composable
private fun Gradient(
    name: String,
    level: Float,
    colors: List<Color>,
    set: (Float, Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val change by rememberUpdatedState(set)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(name, Modifier.width(102.dp), color = c.mute, size = 12.sp, lines = 1)
        BoxWithConstraints(
            Modifier.weight(1f)
                .height(26.dp)
                .then(if (focused) Modifier.border(1.dp, c.accent, round(6)) else Modifier)
                .semantics {
                    contentDescription = name
                    progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                    setProgress {
                        set(it.coerceIn(0f, 1f), true)
                        true
                    }
                }
                .onKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (it.key) {
                        Key.DirectionLeft -> set((level - 0.01f).coerceAtLeast(0f), true)
                        Key.DirectionRight -> set((level + 0.01f).coerceAtMost(1f), true)
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusable(interactionSource = source)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val edge = 8.dp.toPx()
                        fun fraction(x: Float) =
                            ((x - edge) / (size.width - 2 * edge).coerceAtLeast(1f)).coerceIn(
                                0f,
                                1f,
                            )
                        var at = fraction(down.position.x)
                        down.consume()
                        change(at, false)
                        drag(down.id) {
                            at = fraction(it.position.x)
                            it.consume()
                            change(at, false)
                        }
                        change(at, true)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .height(10.dp)
                    .clip(round(5))
                    .background(Brush.horizontalGradient(colors))
            )
            Box(
                Modifier.offset(x = (maxWidth - 16.dp) * level)
                    .size(16.dp)
                    .border(1.dp, Color.Black, round(8))
                    .padding(1.dp)
                    .border(2.dp, Color.White, round(8))
            )
        }
    }
}
