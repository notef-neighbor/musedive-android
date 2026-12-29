// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import gg.neighbor.musedive.R
import gg.neighbor.musedive.avatar.MuseLook
import gg.neighbor.musedive.avatar.MuseMode
import kotlinx.coroutines.delay

/** The one black display, with a glassy rim. Pressing it is the same as the main talk action. */
@Composable
fun DisplayPanel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = ContinuousShape(Radius.display)
    val tap = onClick?.let {
        Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = onClickLabel, role = Role.Button, onClick = it)
    } ?: Modifier
    Column(
        modifier
            .background(Signal.night, shape)
            .border(1.dp, palette.hairline, shape)
            .padding(1.dp)
            .border(1.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.14f), 0.5f to Color.Transparent), shape)
            .then(tap),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Stable English mode identifiers; localized labels are resolved in DisplayStrip. */
fun modeWord(look: MuseLook): String =
    if (look.working && look.mode == MuseMode.THINKING) "working" else look.mode.name.lowercase()

/** The strip under the face: the mode lamp and word, an 8-segment meter, and a legend on the right. */
@Composable
fun DisplayStrip(look: MuseLook, accent: Color, legend: String, modifier: Modifier = Modifier) {
    val ink = Color.White
    Row(
        modifier.clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lamp(accent, lit = look.mode != MuseMode.OFF)
        Spacer(Modifier.width(Space.s))
        val modeLabel = if (look.working && look.mode == MuseMode.THINKING) R.string.mode_working else when (look.mode) {
            MuseMode.BOOT -> R.string.mode_boot
            MuseMode.IDLE -> R.string.mode_idle
            MuseMode.LISTENING -> R.string.mode_listening
            MuseMode.THINKING -> R.string.mode_thinking
            MuseMode.SPEAKING -> R.string.mode_speaking
            MuseMode.ERROR -> R.string.mode_error
            MuseMode.OFF -> R.string.mode_off
        }
        Text(stringResource(modeLabel), style = MuseType.mono, color = ink, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Meter(look, accent)
        Spacer(Modifier.weight(1f))
        Text(legend, style = MuseType.mono, color = ink.copy(alpha = 0.75f), maxLines = 1)
    }
}

/**
 * Eight small bars. A chasing light while Muse is busy (getting ready, listening, thinking, working, speaking);
 * one pilot light at rest; none when off; all lit on an error. With animations removed, busy shows one light.
 */
@Composable
fun Meter(look: MuseLook, accent: Color) {
    val moving = ValueAnimator.areAnimatorsEnabled()
    val busy = look.mode in BUSY
    var cursor by remember { mutableIntStateOf(0) }
    if (busy && moving) {
        LaunchedEffect(look.mode, look.working) {
            while (true) {
                delay(CHASE_MS)
                cursor = (cursor + 1) % SEGMENTS
            }
        }
    }
    val lit: (Int) -> Boolean = when {
        look.mode == MuseMode.OFF -> { _ -> false }
        look.mode == MuseMode.ERROR -> { _ -> true }
        busy && moving -> { i -> i == cursor || i == (cursor + SEGMENTS - 1) % SEGMENTS }
        else -> { i -> i == 0 }
    }
    Canvas(Modifier.size(width = 61.dp, height = 10.dp)) {
        val bar = Size(5.dp.toPx(), 9.dp.toPx())
        val gap = 3.dp.toPx()
        for (i in 0 until SEGMENTS) {
            val on = lit(i)
            val at = Offset(i * (bar.width + gap), (size.height - bar.height) / 2)
            if (on) drawRoundRect(accent.copy(alpha = 0.35f), at - Offset(1.5f, 1.5f), Size(bar.width + 3f, bar.height + 3f), CornerRadius(2.5f))
            val tail = on && busy && moving && i != cursor
            drawRoundRect(
                if (on) accent.copy(alpha = if (tail) 0.45f else 1f) else Color.White.copy(alpha = 0.23f),
                at, bar, CornerRadius(1.dp.toPx()),
            )
        }
    }
}

private val BUSY = setOf(MuseMode.BOOT, MuseMode.LISTENING, MuseMode.THINKING, MuseMode.SPEAKING)
private const val SEGMENTS = 8
private const val CHASE_MS = 220L
