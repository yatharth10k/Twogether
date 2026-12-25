package app.twogether.mood

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.twogether.R
import app.twogether.ui.components.SectionTitle
import app.twogether.ui.components.warmBackground
import kotlinx.coroutines.delay

/** After this long, her dot fades: it may not be how she feels any more. */
private const val STALE_AFTER_MS = 12 * 60 * 60 * 1000L

private fun initialOf(name: String?) = name?.trim()?.firstOrNull()?.uppercase() ?: "♥\uFE0E"

/** A clock for "2h ago" that ticks every minute. */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private fun ago(thenMillis: Long, now: Long): String {
    val minutes = ((now - thenMillis) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 24 * 60 -> "${minutes / 60}h ago"
        else -> "${minutes / (24 * 60)}d ago"
    }
}

/** The two dots, in your colours: you = rose, her = peach. */
@Composable
private fun dots(state: MoodUiState, mine: Mood?, myName: String?, partnerName: String, now: Long): Pair<PadDot?, PadDot?> {
    val colors = MaterialTheme.colorScheme
    val myDot = mine?.let { PadDot(it.x, it.y, initialOf(myName), colors.primary) }
    val herDot = (state.partner as? PartnerMood.Shared)?.let {
        PadDot(
            it.mood.x, it.mood.y, initialOf(partnerName), colors.secondary,
            faded = now - it.updatedAtMillis > STALE_AFTER_MS,
        )
    }
    return myDot to herDot
}

// ── Home: the shared pad, her note, what would help ───────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodCard(state: MoodUiState, myName: String?, partnerName: String, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val now = rememberNow()
    val (myDot, herDot) = dots(state, state.mine, myName, partnerName, now)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("How you're both feeling", Modifier.weight(1f))
            TextButton(onClick = onOpen) { Text(if (state.mine == null) "Set yours" else "Update yours") }
        }

        MoodPad(
            mine = myDot,
            partner = herDot,
            compact = true,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.3f).clip(MaterialTheme.shapes.extraLarge)
                .clickable(onClick = onOpen),
        )

        // Which dot is whose.
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(
                colors.primary,
                if (state.mine != null) "You · ${state.mine.word}" else "You · not set yet",
            )
            Legend(
                colors.secondary,
                when (val p = state.partner) {
                    is PartnerMood.Shared -> "$partnerName · ${p.mood.word} · ${ago(p.updatedAtMillis, now)}"
                    PartnerMood.None -> "$partnerName · not set yet"
                    PartnerMood.Unreadable -> "$partnerName · couldn't be verified"
                },
                Modifier.weight(1f, fill = false),
            )
        }

        // Her note and what would help her.
        (state.partner as? PartnerMood.Shared)?.mood?.let { hers ->
            if (hers.note.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = colors.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            "“${hers.note}”",
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            color = colors.onSecondaryContainer,
                        )
                        Text(
                            "$partnerName",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer.copy(alpha = 0.75f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            if (hers.needs.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "$partnerName could use",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(end = 2.dp),
                    )
                    hers.needs.forEach { id ->
                        Text(
                            MoodWords.NEEDS[id] ?: id,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.primaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

// ── Choosing your mood ────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodScreen(
    state: MoodUiState,
    myName: String?,
    partnerName: String,
    onMove: (Float, Float) -> Unit,
    onToggleNeed: (String) -> Unit,
    onNote: (String) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val now = rememberNow()
    BackHandler(enabled = !state.sharing, onBack = onClose)

    // Close after a successful share.
    val sharedWhenOpened = remember { state.sharedCount }
    LaunchedEffect(state.sharedCount) {
        if (state.sharedCount > sharedWhenOpened) onClose()
    }

    val draft = state.draft
    val (myDot, herDot) = dots(state, draft, myName, partnerName, now)

    Column(
        Modifier
            .fillMaxSize()
            .warmBackground()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, enabled = !state.sharing) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Your mood", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Tap or drag to place your dot",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        MoodPad(
            mine = myDot,
            partner = herDot,
            onMove = onMove,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        )

        // The word for where your dot is, updating as you drag.
        Text(
            draft?.word ?: "Where are you right now?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (draft != null) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        SectionTitle("What would help?")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            MoodWords.NEEDS.forEach { (id, label) ->
                FilterChip(
                    selected = draft?.needs?.contains(id) == true,
                    onClick = { onToggleNeed(id) },
                    enabled = draft != null,
                    label = { Text(label) },
                    shape = CircleShape,
                )
            }
        }

        OutlinedTextField(
            value = draft?.note.orEmpty(),
            onValueChange = onNote,
            label = { Text("A little note (optional)") },
            placeholder = { Text("exam tomorrow 😩") },
            supportingText = { Text("${draft?.note?.length ?: 0}/${Mood.NOTE_LIMIT}") },
            maxLines = 3,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )

        // Above the button, so it's on screen right where you just tapped.
        state.error?.let {
            Text(
                it,
                color = colors.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = onShare,
            enabled = draft != null && !state.sharing,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            if (state.sharing) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.onPrimary)
            } else {
                Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share with $partnerName", style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(
            "🔒 End-to-end encrypted, like your photos",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
