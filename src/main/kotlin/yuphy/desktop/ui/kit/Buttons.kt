// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.common.tr
import yuphy.desktop.ui.theme.Icon
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/** The few controls this program is built of. */
fun round(r: Int): Shape = RoundedCornerShape(r.dp)

/**
 * Something to press: reacts to the mouse, and shows a frame when it is reached with the keyboard.
 */
@Composable
fun Modifier.press(
    shape: Shape,
    idle: Color,
    hover: Color,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val frame = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    return clip(shape)
        .background(if (over && enabled) hover else idle)
        .then(if (frame) Modifier.border(2.dp, c.accent, shape) else Modifier)
        .clickable(source, null, enabled, null, role, onClick = onClick)
}

enum class Look {
    MAIN,
    SOFT,
    RAISED,
    OUTLINE,
    QUIET,
}

@Composable
fun Action(
    text: String,
    look: Look = Look.OUTLINE,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    small: Boolean = false,
    lines: Int = 1,
    onClick: () -> Unit,
) {
    val p = c
    val shape = round(if (small) 7 else 8)
    val idle =
        when (look) {
            Look.MAIN -> p.accent
            Look.SOFT -> p.soft
            Look.RAISED -> p.raise
            else -> Color.Transparent
        }
    val hover =
        when (look) {
            Look.MAIN -> p.accent.copy(alpha = 0.86f)
            Look.SOFT -> p.soft.copy(alpha = 0.75f)
            Look.RAISED -> p.line
            else -> p.raise
        }
    val ink =
        when (look) {
            Look.MAIN -> p.on
            Look.SOFT -> p.accent
            Look.QUIET -> p.mute
            else -> p.ink
        }
    Box(
        modifier
            .then(if (look == Look.OUTLINE) Modifier.border(1.dp, p.line, shape) else Modifier)
            .press(
                shape,
                if (enabled) idle else idle.copy(alpha = idle.alpha * 0.45f),
                hover,
                enabled,
                onClick = onClick,
            )
            .padding(
                horizontal = if (small) 10.dp else 14.dp,
                vertical = if (small) 3.dp else 6.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Label(
            text,
            color = if (enabled) ink else ink.copy(alpha = 0.6f),
            weight =
                if (look == Look.MAIN || look == Look.SOFT) FontWeight.SemiBold
                else FontWeight.Normal,
            lines = lines,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tip(text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    TooltipArea(
        tooltip = {
            Box(
                Modifier.padding(2.dp)
                    .shadow(6.dp, round(7))
                    .background(c.raise, round(7))
                    .border(1.dp, c.line, round(7))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
                    .widthIn(max = 420.dp)
            ) {
                Label(text, size = 12.sp)
            }
        },
        modifier = modifier,
        content = content,
    )

@Composable
fun IconButton(
    icon: Icon,
    name: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Int = 30,
    glyph: Int = 16,
    enabled: Boolean = true,
    onClick: () -> Unit,
) =
    Tip(name, modifier) {
        Box(
            Modifier.size(size.dp)
                .press(
                    round(if (size > 30) 9 else 7),
                    if (active) c.soft else Color.Transparent,
                    if (active) c.soft else c.raise,
                    enabled,
                    onClick = onClick,
                )
                .semantics {
                    contentDescription = name
                    if (active) selected = true
                },
            contentAlignment = Alignment.Center,
        ) {
            icon.Draw(if (active) c.accent else c.mute, glyph.dp)
        }
    }

@Composable
fun Dot(color: Color, size: Int = 8, modifier: Modifier = Modifier) =
    Box(modifier.size(size.dp).background(color, CircleShape))

@Composable
fun Tick(
    on: Boolean,
    text: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val p = c
    Row(
        modifier
            .press(round(6), Color.Transparent, Color.Transparent, enabled, Role.Checkbox) {
                onChange(!on)
            }
            .semantics { toggleableState = ToggleableState(on) }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(16.dp)
                .background(if (on) p.accent else p.raise, round(5))
                .border(1.dp, if (on) p.accent else p.line, round(5)),
            contentAlignment = Alignment.Center,
        ) {
            if (on) Icons.check.Draw(p.on, 12.dp)
        }
        if (text != null) {
            Spacer(Modifier.width(9.dp))
            Label(text, color = if (enabled) p.ink else p.mute)
        }
    }
}

/** A small switch of two views. */
@Composable
fun <T> Switch(options: List<Pair<T, String>>, now: T, pick: (T) -> Unit) =
    Row(Modifier.background(c.raise, round(7)).padding(2.dp)) {
        for ((id, name) in options) Box(
            Modifier.press(round(6), if (id == now) c.panel else Color.Transparent, c.panel) {
                    pick(id)
                }
                .padding(horizontal = 9.dp, vertical = 2.dp)
        ) {
            Label(name, color = if (id == now) c.accent else c.mute, size = 12.sp, lines = 1)
        }
    }

@Composable
fun CopyButton(name: String = tr("Copy", "Копировать"), copy: () -> Unit) {
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(done) {
        if (done) {
            kotlinx.coroutines.delay(1500)
            done = false
        }
    }
    Action(if (done) tr("Copied", "Скопировано") else name, Look.QUIET, small = true) {
        copy()
        done = true
    }
}
