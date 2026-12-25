package app.twogether.send

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.twogether.R
import app.twogether.home.LeftTodayText
import app.twogether.home.PhotosUiState
import app.twogether.home.PhotosViewModel
import app.twogether.photo.PhotoCompressor
import app.twogether.ui.components.PhotoLabel
import app.twogether.ui.components.PulsingHeart
import app.twogether.ui.components.warmBackground

/** Take or pick ONE photo, preview it, send it. Closes itself after a successful send. */
@Composable
fun SendScreen(
    vm: PhotosViewModel,
    state: PhotosUiState,
    partnerName: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var showCamera by rememberSaveable { mutableStateOf(false) }
    var cameraDenied by rememberSaveable { mutableStateOf(false) }

    // Close after a successful send (sentCount goes up by one).
    val sentCountWhenOpened = remember { state.sentCount }
    LaunchedEffect(state.sentCount) {
        if (state.sentCount > sentCountWhenOpened) onClose()
    }

    // Android Photo Picker: single image, no storage permission needed.
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let(vm::onPicked) }

    val askCamera = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraDenied = !granted
        showCamera = granted
    }

    fun openCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) showCamera = true else askCamera.launch(Manifest.permission.CAMERA)
    }

    BackHandler {
        when {
            showCamera -> showCamera = false
            state.pending != null && !state.sending -> vm.discard()
            else -> onClose()
        }
    }

    AnimatedContent(
        targetState = showCamera,
        transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
        label = "camera",
    ) { cameraOpen ->
        if (cameraOpen) {
            CameraCapture(
                onCaptured = { bitmap, rotation, mirror ->
                    showCamera = false
                    vm.onCaptured(bitmap, rotation, mirror)
                },
                onClose = { showCamera = false },
            )
        } else {
            SendContent(
                state = state,
                partnerName = partnerName,
                cameraDenied = cameraDenied,
                onCamera = ::openCamera,
                onGallery = {
                    pickPhoto.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onSend = vm::send,
                onDiscard = vm::discard,
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun SendContent(
    state: PhotosUiState,
    partnerName: String,
    cameraDenied: Boolean,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onSend: () -> Unit,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .warmBackground()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, enabled = !state.sending) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text(
                    "Send to $partnerName",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                LeftTodayText(state.leftToday)
            }
        }

        // Photo card: preview of the chosen photo, or a soft placeholder.
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
        ) {
            AnimatedContent(
                targetState = state.pending,
                transitionSpec = {
                    (fadeIn(tween(350)) + scaleIn(tween(350), initialScale = 0.96f)) togetherWith
                        fadeOut(tween(200))
                },
                contentKey = { it?.jpeg?.size },
                label = "preview",
            ) { pending ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        pending != null -> {
                            Image(
                                bitmap = pending.preview,
                                contentDescription = "Photo to send",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            PhotoLabel(
                                if (state.sending) "Sending to $partnerName…" else "For $partnerName",
                                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                            )
                        }
                        state.preparing -> CircularProgressIndicator()
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PulsingHeart(size = 64.dp, tint = colors.primary.copy(alpha = 0.6f))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Pick a moment to share",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (state.pending == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("Camera", R.drawable.ic_camera, onCamera, Modifier.weight(1f))
                BigButton("Gallery", R.drawable.ic_gallery, onGallery, Modifier.weight(1f))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onDiscard,
                    enabled = !state.sending,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) { Text("Choose another") }
                Button(
                    onClick = onSend,
                    enabled = !state.sending && state.leftToday != 0,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    if (state.sending) {
                        CircularProgressIndicator(
                            Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimary,
                        )
                    } else {
                        Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Send")
                    }
                }
            }
        }

        AnimatedVisibility(visible = cameraDenied) {
            Text(
                "Camera permission was declined. You can allow it in Settings → Apps → Twogether.",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        AnimatedVisibility(visible = state.message != null && state.isError) {
            Text(
                state.message.orEmpty(),
                color = colors.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BigButton(label: String, icon: Int, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.height(64.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
