package app.twogether.mood

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.twogether.ui.theme.isDark

/** One dot on the pad. */
class PadDot(
    val x: Float,
    val y: Float,
    val initial: String,
    val color: Color,
    /** Faded when the mood is old. */
    val faded: Boolean = false,
)

/**
 * The mood pad: left↔right = how pleasant it feels, down↔up = energy.
 * Each corner has its own soft colour. Shows both of your dots; when
 * [onMove] is set, tapping or dragging moves [mine] (x, y in -1..1).
 */
@Composable
fun MoodPad(
    mine: PadDot?,
    partner: PadDot?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onMove: ((Float, Float) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (colors.isDark) 0.38f else 0.55f
    val corners = listOf(
        Offset(0f, 0f) to Color(0xFFF08A7E), // not great + high energy: stressed (coral)
        Offset(1f, 0f) to Color(0xFFFFB868), // great + high energy: excited (golden peach)
        Offset(0f, 1f) to Color(0xFF9AA8E0), // not great + low energy: sad/tired (soft blue)
        Offset(1f, 1f) to Color(0xFF9ED3B4), // great + low energy: chill (sage)
    )
    val lineColor = colors.onSurface.copy(alpha = 0.18f)
    val labelColor = colors.onSurfaceVariant.copy(alpha = 0.85f)
    val labelSize = if (compact) 10.sp else 11.sp
    val move by rememberUpdatedState(onMove)

    BoxWithConstraints(
        modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(colors.surfaceContainerHigh)
            .then(
                if (onMove == null) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        // Tap to place, drag to move. Consuming every touch keeps the
                        // screen from scrolling while you drag on the pad.
                        fun report(p: Offset) = move?.invoke(
                            (p.x / size.width * 2f - 1f).coerceIn(-1f, 1f),
                            (1f - p.y / size.height * 2f).coerceIn(-1f, 1f),
                        )
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            report(down.position)
                            drag(down.id) { change ->
                                change.consume()
                                report(change.position)
                            }
                        }
                    }
                },
            ),
    ) {
        val width = maxWidth
        val height = maxHeight

        Canvas(Modifier.fillMaxSize()) {
            // Four soft glows, one from each corner.
            corners.forEach { (corner, color) ->
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(color.copy(alpha = tint), Color.Transparent),
                        center = Offset(corner.x * size.width, corner.y * size.height),
                        radius = size.maxDimension * 0.85f,
                    ),
                )
            }
            // The two axes, dashed, through the middle.
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            drawLine(lineColor, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2f, pathEffect = dash)
            drawLine(lineColor, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f, pathEffect = dash)
        }

        // Axis labels.
        @Composable
        fun Label(text: String, align: Alignment, bold: Boolean = false) = Text(
            text,
            fontSize = labelSize,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = labelColor,
            modifier = Modifier.align(align).padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Label("high energy", Alignment.TopCenter)
        Label("low energy", Alignment.BottomCenter)
        Label("not great", Alignment.CenterStart)
        Label("great", Alignment.CenterEnd)
        // Corner words, to get your bearings.
        Label("stressed", Alignment.TopStart, bold = true)
        Label("excited", Alignment.TopEnd, bold = true)
        Label("sad", Alignment.BottomStart, bold = true)
        Label("chill", Alignment.BottomEnd, bold = true)

        val dotSize = if (compact) 28.dp else 34.dp
        // Her dot first, so yours is on top if they overlap.
        partner?.let { Dot(it, width, height, dotSize, animate = true) }
        mine?.let { Dot(it, width, height, dotSize, animate = onMove == null) }
    }
}

@Composable
private fun Dot(dot: PadDot, width: Dp, height: Dp, size: Dp, animate: Boolean) {
    // Glide to a new position (e.g. when her mood changes), but follow your finger exactly.
    val x by animateFloatAsState(dot.x, if (animate) spring(dampingRatio = 0.7f) else snap(), label = "dotX")
    val y by animateFloatAsState(dot.y, if (animate) spring(dampingRatio = 0.7f) else snap(), label = "dotY")
    Box(
        Modifier
            .offset(
                x = width * ((x + 1f) / 2f) - size / 2,
                y = height * ((1f - y) / 2f) - size / 2,
            )
            .size(size)
            .graphicsLayer { alpha = if (dot.faded) 0.45f else 1f }
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(dot.color)
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            dot.initial,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}
