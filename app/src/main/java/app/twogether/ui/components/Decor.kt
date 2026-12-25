package app.twogether.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.twogether.R
import app.twogether.ui.theme.isDark

/**
 * The soft blush glow at the top of every screen, fading into the cream
 * (or, in dark mode, a deep warm brown) background.
 */
fun Modifier.warmBackground(): Modifier = composed {
    val colors = MaterialTheme.colorScheme
    val glow = colors.primaryContainer.copy(alpha = if (colors.isDark) 0.35f else 0.6f)
    background(colors.background).background(
        Brush.verticalGradient(0f to glow, 0.45f to colors.background, 1f to colors.background),
    )
}

/** A section heading, like "From Ananya today": serif, like the screen titles. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

/** The little dark pill on photos ("♥ sent 3:42 PM"). */
@Composable
fun PhotoLabel(text: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = if (small) 7.dp else 10.dp, vertical = if (small) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!small) {
            Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(11.dp), tint = Color.White)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            color = Color.White,
            maxLines = 1,
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
        )
    }
}
