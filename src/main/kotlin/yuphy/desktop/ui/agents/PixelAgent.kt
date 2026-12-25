// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.floor
import yuphy.desktop.domain.settings.AgentAvatar
import yuphy.desktop.domain.settings.Eyes
import yuphy.desktop.domain.settings.Helmet
import yuphy.desktop.domain.settings.Shell
import yuphy.desktop.ui.theme.StudioColors

private const val GRID = 32

/** Keep every pixel on a device pixel boundary, even at fractional display scales. */
internal class PixelAgent(
    private val canvas: DrawScope,
    private val colors: StudioColors,
    private val avatar: AgentAvatar,
    private val pose: Pose,
    private val frame: Int,
) {
    constructor(
        canvas: DrawScope,
        colors: StudioColors,
        suit: Suit,
        pose: Pose,
        frame: Int,
    ) : this(canvas, colors, suit.classic, pose, frame)

    private val unit = floor(canvas.size.minDimension / GRID).coerceAtLeast(1f)
    private val left = floor((canvas.size.width - GRID * unit) / 2)
    private val top = floor(canvas.size.height - GRID * unit)
    private val armor = colors.armor(avatar.color)
    private val rim =
        when (avatar.shell) {
            Shell.SLIM -> 5
            Shell.STANDARD -> 4
            Shell.WIDE -> 3
        }
    private val ink = colors.outline
    private val working = pose == Pose.WORK
    private val bob =
        when {
            working && frame % 6 < 3 -> 1
            pose == Pose.WATCH && frame % 12 < 5 -> 1
            else -> 0
        }

    private fun block(x: Int, y: Int, w: Int, h: Int, color: Color) {
        canvas.drawRect(color, Offset(left + x * unit, top + y * unit), Size(w * unit, h * unit))
    }

    private fun bevel(x: Int, y: Int, w: Int, h: Int, color: Color) {
        block(x + 1, y, w - 2, h, color)
        block(x, y + 1, w, h - 2, color)
    }

    fun draw() {
        block(2, 30, 28, 2, colors.shadow)
        bevel(7, 19, 18, 11, ink)
        bevel(8, 20, 16, 9, armor.shade)
        block(10, 21, 12, 4, armor.base)
        when (avatar.helmet) {
            Helmet.BEACON -> beacon()
            Helmet.EARS -> ears()
            Helmet.CAP -> cap()
            Helmet.SPROUT -> leaves()
            Helmet.HEADSET -> headband()
            Helmet.DISH -> dish()
            Helmet.WINGS -> wings()
            Helmet.LAMP -> lamp()
        }
        helmet()
        face()
        if (avatar.helmet == Helmet.HEADSET) headphones()
        val tap = working && frame % 4 < 2
        hand(3, if (tap) 24 else 25)
        hand(24, if (working && !tap) 24 else 25)
        computer()
    }

    private fun beacon() {
        block(15, 4 + bob, 2, 4, ink)
        bevel(13, 1 + bob, 6, 5, ink)
        block(14, 2 + bob, 4, 3, armor.base)
        block(15, 2 + bob, 2, 2, if (working && frame % 6 < 3) colors.light else armor.shine)
        for (x in listOf(1, 26)) {
            bevel(x, 11 + bob, 5, 9, ink)
            block(x + 1, 12 + bob, 3, 6, armor.shade)
            block(x + 1, 12 + bob, 3, 3, armor.base)
        }
    }

    private fun ears() {
        for (i in 0..5) {
            val width = 3 + i
            for (x in listOf(5, 27 - width)) {
                block(x, 2 + i + bob, width, 1, ink)
                if (i > 0) block(x + 1, 2 + i + bob, width - 2, 1, armor.base)
                if (i > 2) block(x + 2, 2 + i + bob, width - 4, 1, armor.shade)
            }
        }
    }

    private fun leaves() {
        val sway = if (frame % 12 < 6) 0 else 1
        block(15, 4 + bob, 2, 5, ink)
        for (i in 0..3) {
            block(7 + i + sway, 1 + i + bob, 6, 3, ink)
            block(19 - i + sway, 1 + i + bob, 6, 3, ink)
        }
        for (i in 0..2) {
            block(8 + i + sway, 2 + i + bob, 4, 1, armor.base)
            block(20 - i + sway, 2 + i + bob, 4, 1, armor.shine)
        }
        bevel(2, 13 + bob, 28, 6, ink)
        block(3, 14 + bob, 26, 3, armor.shade)
    }

    private fun cap() {
        for (i in 0..3) {
            block(14 - 3 * i, 1 + i + bob, 4 + 6 * i, 1, ink)
            if (i > 0) block(16 - 3 * i, 1 + i + bob, 6 * i, 1, armor.shade)
        }
        block(6, 5 + bob, 20, 1, ink)
        block(9, 6 + bob, 14, 2, colors.glass)
        block(26, 5 + bob, 1, 5, ink)
        block(25, 8 + bob, 3, 3, colors.warning)
    }

    private fun headband() {
        bevel(3, 2 + bob, 26, 16, ink)
        bevel(4, 3 + bob, 24, 13, armor.base)
        block(8, 3 + bob, 16, 1, armor.shine)
        bevel(6, 5 + bob, 20, 11, ink)
    }

    private fun headphones() {
        for (x in listOf(1, 26)) {
            bevel(x, 10 + bob, 5, 10, ink)
            block(x + 1, 11 + bob, 3, 8, armor.shade)
            block(x + 1, 11 + bob, 3, 5, armor.base)
            block(x + 1, 11 + bob, 2, 1, armor.shine)
        }
        block(24, 18 + bob, 3, 2, ink)
        block(21, 19 + bob, 5, 2, ink)
        block(20, 19 + bob, 3, 1, colors.light)
    }

    private fun wings() {
        for (i in 0..2) {
            val y = 2 + i * 3 + bob
            val width = 9 - i * 2
            for (x in listOf(1 + i * 2, 22)) {
                bevel(x, y, width, 5, ink)
                block(x + 1, y + 1, width - 2, 3, armor.base)
                block(x + 1, y + 1, width - 2, 1, armor.shine)
                block(x + 1, y + 3, width - 2, 1, armor.shade)
            }
        }
    }

    private fun lamp() {
        block(15, 4 + bob, 2, 3, ink)
        bevel(12, 1 + bob, 8, 5, ink)
        block(13, 2 + bob, 6, 3, armor.base)
        block(14, 2 + bob, 4, 2, colors.light)
        for (x in listOf(8, 22)) {
            block(x, 3 + bob, 2, 1, armor.shade)
            block(x + 1, 1 + bob, 1, 1, armor.base)
        }
    }

    private fun dish() {
        block(14, 4 + bob, 4, 4, ink)
        for (i in 0..5) {
            block(9 + i, 1 + i + bob, 2 + i, 1, ink)
            if (i > 1) block(10 + i, 1 + i + bob, i, 1, armor.base)
        }
        block(16, 3 + bob, 2, 2, ink)
        block(18, 1 + bob, 3, 3, ink)
        block(19, 2 + bob, 1, 1, armor.shine)
        block(22, bob, 1, 2, armor.shade)
        block(23, 3 + bob, 2, 1, armor.base)
    }

    private fun helmet() {
        val y = 6 + bob
        val x = rim
        val w = 32 - 2 * x
        bevel(x + 1, y, w - 2, 16, ink)
        bevel(x, y + 1, w, 14, ink)
        bevel(x + 1, y + 2, w - 2, 12, armor.shade)
        bevel(x + 2, y + 1, w - 4, 14, armor.shade)
        bevel(x + 1, y + 2, w - 2, 10, armor.base)
        bevel(x + 2, y + 1, w - 5, 12, armor.base)
        block(x + 4, y + 1, 7, 1, armor.shine)
        block(x + 2, y + 2, 2, 1, armor.shine)
        block(x + 1, y + 3, 1, 3, armor.shine)
        block(11, y + 14, 10, 1, armor.base)
        if (avatar.helmet == Helmet.EARS || avatar.helmet == Helmet.WINGS) {
            block(14, y + 1, 2, 3, armor.shade)
            block(17, y + 1, 1, 3, armor.shine)
        }
    }

    private fun face() {
        val y = 10 + bob
        val lenses = avatar.eyes == Eyes.GLASSES
        val x = if (rim == 3) 6 else 7
        bevel(x, y, 32 - 2 * x, 9, ink)
        bevel(x + 1, y + 1, 30 - 2 * x, 7, colors.screen)
        block(x + 2, y + 1, 28 - 2 * x, 1, colors.glass)
        if (lenses) {
            for (i in listOf(7, 17)) {
                bevel(i, y, 8, 8, armor.shine)
                bevel(i + 1, y + 1, 6, 6, colors.screen)
            }
        }
        val blink = frame % 37 == 34
        val look = if (pose == Pose.WATCH) (frame / 8) % 3 - 1 else 0
        for (eye in listOf(10, 20)) {
            val u = eye + look
            val v = y + 3
            when {
                pose == Pose.ERROR ->
                    for (i in 0..2) {
                        block(u + i, v + i, 1, 1, colors.alarm)
                        block(u + 2 - i, v + i, 1, 1, colors.alarm)
                    }
                pose == Pose.STOP || blink -> block(u, v + 2, 3, 1, colors.light)
                pose == Pose.DONE -> {
                    block(u, v + 1, 2, 1, colors.signal)
                    block(u - 1, v + 2, 1, 1, colors.signal)
                    block(u + 2, v + 2, 1, 1, colors.signal)
                }
                else -> {
                    val signal =
                        if (pose == Pose.ASK || pose == Pose.RETURN) colors.warning
                        else colors.signal
                    block(u, v, 2, if (avatar.eyes == Eyes.TALL) 4 else 3, signal)
                    if (avatar.eyes == Eyes.BROWS) block(u - 1, v - 1, 4, 1, signal)
                    block(u, v, 1, 1, colors.light)
                }
            }
        }
        if (!lenses) block(15, y + 6, 2, 1, colors.light)
        if (!lenses && (avatar.helmet == Helmet.SPROUT || avatar.helmet == Helmet.EARS))
            for (i in listOf(9, 21)) block(i, y + 6, 2, 1, colors.alarm)
    }

    private fun hand(x: Int, y: Int) {
        bevel(x, y - 2, 5, 7, ink)
        block(x + 1, y - 1, 3, 3, armor.base)
        block(x + 1, y + 2, 3, 2, armor.shine)
        block(x + 1, y - 1, 2, 1, armor.shine)
    }

    private fun computer() {
        bevel(8, 21, 16, 10, ink)
        block(9, 22, 14, 7, colors.glass)
        block(10, 23, 12, 6, colors.screen)
        block(6, 29, 20, 2, ink)
        block(7, 29, 18, 1, colors.keys)
        block(14, 29, 4, 1, colors.glass)
        val lit =
            when (pose) {
                Pose.ERROR -> colors.alarm
                Pose.ASK,
                Pose.RETURN -> colors.warning
                Pose.REST,
                Pose.STOP -> colors.keys
                else -> colors.signal
            }
        when (pose) {
            Pose.DONE -> {
                block(13, 26, 1, 1, lit)
                block(14, 27, 2, 1, lit)
                for (i in 0..3) block(16 + i, 26 - i, 1, 1, lit)
            }
            Pose.ERROR,
            Pose.ASK,
            Pose.RETURN -> {
                block(15, 23, 2, 3, lit)
                block(15, 27, 2, 1, lit)
            }
            else -> {
                block(11, 24, 6, 1, lit)
                block(13, 26, if (working) 2 + frame % 6 else 3, 1, armor.base)
                if (working && frame % 4 < 2) block(20, 27, 1, 1, colors.light)
            }
        }
    }
}
