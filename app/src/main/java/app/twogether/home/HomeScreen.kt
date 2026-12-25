package app.twogether.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.twogether.ui.theme.ThemeMode
import app.twogether.ui.theme.ThemeSettings
import app.twogether.ui.components.PhotoLabel
import app.twogether.ui.components.SectionTitle
import app.twogether.ui.components.warmBackground
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.twogether.AppConfig
import app.twogether.R
import app.twogether.pair.SafetyCodeCard
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import app.twogether.time.Day
import app.twogether.ui.components.FileImage
import app.twogether.ui.components.PulsingHeart
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun HomeScreen(
    state: PhotosUiState,
    firstName: String?,
    partnerName: String,
    safetyCode: String,
    onSend: () -> Unit,
    onOpenPhoto: (List<ShownPhoto>, Int) -> Unit,
    onOpenMemories: () -> Unit,
    onClearMessage: () -> Unit,
    onUnpair: () -> Unit,
    onSignOut: () -> Unit,
    /** The shared mood pad, drawn below her photos. */
    moodCard: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme

    // Show "Sent ♥" (or an error) briefly, then fade it away.
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(4000)
            onClearMessage()
        }
    }

    Column(Modifier.fillMaxSize().warmBackground().safeDrawingPadding()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulsingHeart(size = 30.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        Day.greeting(firstName),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "You & $partnerName ♥\uFE0E",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                AccountMenu(safetyCode, partnerName, onUnpair, onSignOut)
            }

            // Partner's photos today
            SectionTitle("From $partnerName today")
            AnimatedContent(
                targetState = when {
                    !state.loaded -> 0
                    state.incoming.isEmpty() -> 1
                    else -> 2
                },
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) },
                label = "today",
            ) { shown ->
                when (shown) {
                    0 -> LoadingCard()
                    1 -> EmptyToday(partnerName)
                    else -> PhotoPager(state.incoming) { index -> onOpenPhoto(state.incoming, index) }
                }
            }
            if (state.unreadable > 0) {
                Text(
                    "${state.unreadable} photo(s) failed the security check and were hidden.",
                    color = colors.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            moodCard()

            // What I sent today
            SectionTitle("You sent today")
            if (state.sent.isEmpty()) {
                Text(
                    "Nothing yet. Make $partnerName smile?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 8.dp),
                ) {
                    itemsIndexed(state.sent, key = { _, photo -> photo.id }) { index, photo ->
                        PhotoCard(
                            photo,
                            Modifier.size(width = 96.dp, height = 128.dp),
                            small = true,
                            onClick = { onOpenPhoto(state.sent, index) },
                        )
                    }
                }
            }

            MemoriesEntry(state.memories, onOpenMemories)

            Text(
                when (state.keystoreProtected) {
                    true -> "🔒 End-to-end encrypted · only your two phones can see these"
                    false -> "⚠ Encryption key is NOT protected by Android Keystore on this phone"
                    null -> "Setting up encryption keys…"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }

        // Bottom: status message + send button
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedVisibility(visible = state.message != null) {
                Text(
                    state.message.orEmpty(),
                    color = if (state.isError) colors.error else colors.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val left = state.leftToday
            Button(
                onClick = onSend,
                enabled = left != 0,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) {
                Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (left == 0) "All sent for today ♥\uFE0E" else "Send $partnerName a photo",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            LeftTodayText(left, Modifier.fillMaxWidth())
        }
    }
}

/** While the photos load: a soft card with a beating heart (no spinner). */
@Composable
private fun LoadingCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        PulsingHeart(size = 48.dp, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    }
}

@Composable
private fun EmptyToday(partnerName: String) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
    ) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PulsingHeart(size = 56.dp, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            Spacer(Modifier.height(12.dp))
            Text(
                "No photos yet today",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                "When $partnerName sends one, it'll appear here ♥\uFE0E",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "6 of 8 left today", or "More tomorrow ♥" at zero. */
@Composable
fun LeftTodayText(left: Int?, modifier: Modifier = Modifier) {
    Text(
        when (left) {
            null -> " " // keeps the space while the server answers
            0 -> "You've sent all ${AppConfig.DAILY_PHOTO_LIMIT} for today. More tomorrow ♥\uFE0E"
            else -> "$left of ${AppConfig.DAILY_PHOTO_LIMIT} left today"
        },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/** "Memories" card: a peek at the latest earlier photos, opens the Memories screen. */
@Composable
private fun MemoriesEntry(memories: List<MemoryDay>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val total = memories.sumOf { it.photos.size }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Memories",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSecondaryContainer,
                )
                Text(
                    if (total == 0) {
                        "Earlier days will be saved here"
                    } else {
                        "$total photo${if (total == 1) "" else "s"} over ${memories.size} " +
                            "day${if (memories.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSecondaryContainer,
                )
            }
            // Up to three overlapping little thumbnails of the newest memories.
            Box {
                memories.flatMap { it.photos }.take(3).forEachIndexed { i, photo ->
                    FileImage(
                        photo.file,
                        Modifier
                            .padding(start = (i * 22).dp)
                            .size(width = 40.dp, height = 52.dp)
                            .clip(MaterialTheme.shapes.small),
                        sample = 4,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoPager(photos: List<ShownPhoto>, onOpen: (Int) -> Unit) {
    val pager = rememberPagerState(pageCount = { photos.size })
    // A new photo arrived: jump to it (newest is first).
    LaunchedEffect(photos.firstOrNull()?.id) {
        if (pager.currentPage != 0) pager.animateScrollToPage(0)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pager,
            key = { photos[it].id },
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            PhotoCard(photos[page], Modifier.fillMaxWidth().aspectRatio(3f / 4f), onClick = { onOpen(page) })
        }
        if (photos.size > 1) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(photos.size) { i ->
                    val selected = i == pager.currentPage
                    val width by animateDpAsState(if (selected) 18.dp else 7.dp, label = "dot")
                    val color by animateColorAsState(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        label = "dotColor",
                    )
                    Box(Modifier.size(width = width, height = 7.dp).clip(CircleShape).background(color))
                }
            }
        }
    }
}

@Composable
private fun PhotoCard(photo: ShownPhoto, modifier: Modifier, small: Boolean = false, onClick: () -> Unit) {
    val shape = if (small) MaterialTheme.shapes.large else MaterialTheme.shapes.extraLarge
    Box(
        modifier
            // A soft, rosy shadow lifts the photo off the page.
            .shadow(
                elevation = if (small) 3.dp else 10.dp,
                shape = shape,
                ambientColor = MaterialTheme.colorScheme.primary,
                spotColor = MaterialTheme.colorScheme.primary,
            )
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
    ) {
        FileImage(photo.file, Modifier.fillMaxSize(), sample = if (small) 4 else 1)
        PhotoLabel(
            if (small) Day.time(Date(photo.sentAtMillis)) else "sent ${Day.time(Date(photo.sentAtMillis))}",
            small = small,
            modifier = Modifier.align(Alignment.BottomStart).padding(if (small) 6.dp else 14.dp),
        )
    }
}

/** Light / Dark / Phone's setting. Applies instantly, so you can preview each one. */
@Composable
private fun ThemeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current by ThemeSettings.mode(context).collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Theme") },
        text = {
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .selectable(
                                selected = mode == current,
                                onClick = { ThemeSettings.set(context, mode) },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

/** "⋮" menu: theme, safety code, unpair, sign out. */
@Composable
private fun AccountMenu(
    safetyCode: String,
    partnerName: String,
    onUnpair: () -> Unit,
    onSignOut: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) } // "safety" | "unpair"

    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Menu")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Theme") }, onClick = { open = false; dialog = "theme" })
            DropdownMenuItem(text = { Text("Safety code") }, onClick = { open = false; dialog = "safety" })
            DropdownMenuItem(text = { Text("Unpair") }, onClick = { open = false; dialog = "unpair" })
            DropdownMenuItem(text = { Text("Sign out") }, onClick = { open = false; dialog = "signout" })
        }
    }

    when (dialog) {
        "theme" -> ThemeDialog(onDismiss = { dialog = null })
        "safety" -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Done") } },
            title = { Text("Safety code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$partnerName's phone should show exactly the same numbers.")
                    SafetyCodeCard(safetyCode)
                }
            },
        )
        "unpair" -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = {
                TextButton(onClick = { dialog = null; onUnpair() }) { Text("Unpair") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            title = { Text("Unpair from $partnerName?") },
            text = {
                Text(
                    "All your photos, including Memories, are deleted from both phones and from " +
                        "Firebase. You'll need a new code to pair again.",
                )
            },
        )
        "signout" -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = {
                TextButton(onClick = { dialog = null; onSignOut() }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            title = { Text("Sign out?") },
            text = {
                Text(
                    "For privacy, your photos and Memories are deleted from this phone when you " +
                        "sign out, and most of them can't be brought back.",
                )
            },
        )
    }
}
