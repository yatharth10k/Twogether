package app.twogether.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.twogether.R
import app.twogether.time.Day
import app.twogether.ui.components.FileImage
import app.twogether.ui.components.PhotoLabel
import app.twogether.ui.components.PulsingHeart
import app.twogether.ui.components.SectionTitle
import app.twogether.ui.components.warmBackground
import java.util.Date

/** Every earlier day's photos, from both of you, newest day first. */
@Composable
fun MemoriesScreen(
    memories: List<MemoryDay>,
    partnerName: String,
    onOpen: (List<ShownPhoto>, Int) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().warmBackground().safeDrawingPadding()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Memories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Every day you've shared, you & $partnerName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (memories.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PulsingHeart(size = 56.dp, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Your memories will collect here, day by day ♥\uFE0E",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Today's photos move here after midnight.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            memories.forEach { day ->
                // The day's chip stays pinned at the top while you scroll through it.
                stickyHeader(key = "header-${day.day}") {
                    Row(
                        Modifier
                            .padding(top = 12.dp, bottom = 4.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionTitle(day.label)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${day.photos.size} ♥\uFE0E",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                // A 3-column grid, built from rows so it can live inside this list.
                items(day.photos.chunked(3), key = { row -> "row-${day.day}-${row.first().id}" }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { photo ->
                            MemoryTile(
                                photo = photo,
                                partnerName = partnerName,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpen(day.photos, day.photos.indexOf(photo)) },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryTile(photo: ShownPhoto, partnerName: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .aspectRatio(3f / 4f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        FileImage(photo.file, Modifier.fillMaxSize(), sample = 4)
        PhotoLabel(
            "${if (photo.fromMe) "You" else partnerName} · ${Day.time(Date(photo.sentAtMillis))}",
            small = true,
            modifier = Modifier.align(Alignment.BottomStart).padding(5.dp),
        )
    }
}
