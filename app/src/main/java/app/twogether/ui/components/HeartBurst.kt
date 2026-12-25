package app.twogether.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.twogether.R
import kotlin.math.sin
import kotlin.random.Random

/**
 * A little shower of hearts floating up from the bottom of the screen, with a
 * gentle buzz. Plays every time [trigger] goes up (we use it after a send).
 * Draws nothing and takes no touches when idle.
 */
@Composable
fun HeartBurst(trigger: Int, modifier: Modifier = Modifier) {
    // Remembered across screen rotation, so a finished burst doesn't replay.
    var played by rememberSaveable { mutableIntStateOf(trigger) }
    if (trigger == played) return
    val haptics = LocalHapticFeedback.current
    val progress = remember(trigger) { Animatable(0f) }
    // Each heart: where it starts across the screen, size, delay, sway, colour.
    val hearts = remember(trigger) {
        val r = Random(trigger)
        List(14) {
            HeartSpec(
                x = r.nextFloat(),
                size = 14 + r.nextInt(18),
                delay = r.nextFloat() * 0.35f,
                sway = 10f + r.nextFloat() * 22f,
                phase = r.nextFloat() * 6.28f,
                peach = r.nextInt(3) == 0,
            )
        }
    }
    LaunchedEffect(trigger) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        progress.animateTo(1f, tween(durationMillis = 2200, easing = LinearEasing))
        played = trigger
    }

    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxSize()) {
        val height = maxHeight
        hearts.forEach { h ->
            // This heart's own 0..1 timeline, starting after its delay.
            val t = ((progress.value - h.delay) / (1f - h.delay)).coerceIn(0f, 1f)
            if (t <= 0f || t >= 1f) return@forEach
            Icon(
                painterResource(R.drawable.ic_heart),
                contentDescription = null,
                tint = if (h.peach) colors.secondary else colors.primary,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = maxWidth * h.x - (h.size / 2).dp, y = -(height * 0.75f * t))
                    .size(h.size.dp)
                    .graphicsLayer {
                        translationX = sin(h.phase + t * 7f) * h.sway
                        val grow = (t * 5f).coerceAtMost(1f) // pop in quickly
                        scaleX = grow
                        scaleY = grow
                        alpha = (1f - t) * 0.9f
                    },
            )
        }
    }
}

private class HeartSpec(
    val x: Float,
    val size: Int,
    val delay: Float,
    val sway: Float,
    val phase: Float,
    val peach: Boolean,
)
