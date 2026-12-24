// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.desktop.ui.theme.sans

/** A field for text. The caller keeps the text. */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    lines: Int = 1,
    code: Boolean = false,
    secret: Boolean = false,
    fill: Boolean = false,
) {
    val p = c
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val style = if (code) mono(p.ink) else sans(p.ink)
    val scroll = rememberScrollState()
    Box(
        modifier
            .background(p.raise, round(8))
            .border(1.dp, if (focused) p.accent else p.line, round(8))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        if (value.isEmpty() && hint.isNotEmpty())
            Label(hint, color = p.mute, lines = maxOf(1, lines), style = style.copy(color = p.mute))
        BasicTextField(
            value,
            onChange,
            Modifier.fillMaxWidth()
                .then(
                    if (lines > 1)
                        Modifier.then(
                                if (fill) Modifier.fillMaxHeight()
                                else Modifier.height((lines * 21).dp)
                            )
                            .verticalScroll(scroll)
                    else Modifier
                ),
            textStyle = style,
            singleLine = lines == 1,
            interactionSource = source,
            cursorBrush = SolidColor(p.accent),
            visualTransformation =
                if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}
