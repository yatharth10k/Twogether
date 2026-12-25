package app.twogether.pair

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import app.twogether.ui.components.PulsingHeart
import app.twogether.ui.components.warmBackground
import kotlinx.coroutines.delay

/** Shared page layout for the pairing screens. */
@Composable
private fun PairingPage(
    title: String,
    subtitle: String,
    onSignOut: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .warmBackground()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        PulsingHeart(size = 56.dp)
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        content()
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}

@Composable
fun PairingScreen(
    state: PairUi.Unpaired,
    onCreateCode: () -> Unit,
    onCancelCode: () -> Unit,
    onJoin: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    PairingPage(
        title = "Let's pair your phones",
        subtitle = "One of you shows a code, the other types it in.",
        onSignOut = onSignOut,
    ) {
        // Show my code
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AnimatedContent(
                    targetState = state.myCode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "code",
                ) { code ->
                    if (code == null) {
                        Button(
                            onClick = onCreateCode,
                            enabled = !state.busy,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text("Show my code", style = MaterialTheme.typography.titleMedium) }
                    } else {
                        CodeDisplay(code, state.codeExpiresAt, onCreateCode, onCancelCode)
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text(
                "  or  ",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            HorizontalDivider(Modifier.weight(1f))
        }

        // Enter their code
        var typed by rememberSaveable { mutableStateOf("") }
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Enter the code from the other phone", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    placeholder = { Text("6 digits") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 24.sp,
                        letterSpacing = 6.sp,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onJoin(typed) },
                    enabled = typed.length == 6 && !state.busy,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Pair")
                    }
                }
            }
        }

        AnimatedVisibility(visible = state.error != null) {
            Text(
                state.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CodeDisplay(code: String, expiresAt: Long, onNewCode: () -> Unit, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(code) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val secondsLeft = ((expiresAt - now) / 1000).coerceAtLeast(0)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            "Your code",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        // Each digit on its own little tile, in two groups of three.
        Row(verticalAlignment = Alignment.CenterVertically) {
            code.forEachIndexed { i, digit ->
                if (i == 3) Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .size(width = 34.dp, height = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        digit.toString(),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (secondsLeft > 0) {
            Text(
                "Waiting for the other phone… expires in %d:%02d".format(secondsLeft / 60, secondsLeft % 60),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            LinearProgressIndicator(Modifier.fillMaxWidth(0.6f))
            TextButton(onClick = onCancel) { Text("Cancel") }
        } else {
            Text(
                "This code expired",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(onClick = onNewCode, shape = CircleShape) { Text("Make a new code") }
        }
    }
}

@Composable
fun SafetyCodeScreen(
    state: PairUi.Verify,
    onMatch: () -> Unit,
    onNoMatch: () -> Unit,
    onSignOut: () -> Unit,
) {
    PairingPage(
        title = if (state.keyChanged) {
            "${state.partnerName}'s keys changed"
        } else {
            "Paired with ${state.partnerName}!"
        },
        subtitle = if (state.keyChanged) {
            "This is normal if ${state.partnerName} reinstalled the app or got a new phone. " +
                "If not, someone may be interfering. Only confirm if the codes match."
        } else {
            "One last step. Put both phones side by side, or read the numbers out on a call. " +
                "If both show the same numbers, nobody tampered with your keys."
        },
        onSignOut = onSignOut,
    ) {
        SafetyCodeCard(state.safetyCode)
        Button(
            onClick = onMatch,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("They match ♥\uFE0E", style = MaterialTheme.typography.titleMedium) }
        OutlinedButton(
            onClick = onNoMatch,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("They don't match: unpair") }
    }
}

/** The 40-digit code in a calm, easy-to-read card. */
@Composable
fun SafetyCodeCard(code: String) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            code.split("  ").forEach { line ->
                Text(
                    line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
fun PairProblemScreen(
    title: String,
    message: String,
    onUnpair: (() -> Unit)?,
    onSignOut: () -> Unit,
) {
    PairingPage(title = title, subtitle = message, onSignOut = onSignOut) {
        if (onUnpair != null) {
            Button(
                onClick = onUnpair,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Unpair and start over") }
        }
    }
}

@Composable
fun PairLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        PulsingHeart(size = 56.dp)
    }
}
