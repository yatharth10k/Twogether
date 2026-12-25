package app.twogether.home

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.twogether.LaunchRequests
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.twogether.pair.PairSession
import app.twogether.mood.MoodCard
import app.twogether.mood.MoodScreen
import app.twogether.mood.MoodViewModel
import app.twogether.send.SendScreen
import app.twogether.ui.components.HeartBurst

private enum class Screen { HOME, SEND, MEMORIES, MOOD }

/** The paired app: home, send, memories, and the full-screen viewer on top. */
@Composable
fun CoupleApp(
    sessionKey: String,
    session: PairSession,
    firstName: String?,
    safetyCode: String,
    onUnpair: () -> Unit,
    onSignOut: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as Application
    // A different pairing (or new keys) always gets a fresh ViewModel.
    val vm: PhotosViewModel = viewModel(key = "photos-$sessionKey-${session.hashCode()}") {
        PhotosViewModel(app, session)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    // Moods have their own ViewModel, separate from photos.
    val moodVm: MoodViewModel = viewModel(key = "mood-$sessionKey-${session.hashCode()}") {
        MoodViewModel(app, session)
    }
    val moodState by moodVm.state.collectAsStateWithLifecycle()

    // Listen for her photos and mood only while the app is on screen. In the
    // background the ping and the 15-minute sync take over; live connections
    // left open there drained the battery.
    LifecycleStartEffect(vm) {
        vm.startSync()
        onStopOrDispose { vm.stopSync() }
    }
    LifecycleStartEffect(moodVm) {
        moodVm.startSync()
        onStopOrDispose { moodVm.stopSync() }
    }
    var screenName by rememberSaveable { mutableStateOf(Screen.HOME.name) }
    val screen = Screen.valueOf(screenName)
    fun go(to: Screen) {
        screenName = to.name
    }

    // Widget tapped: jump straight to the send screen.
    val openSend by LaunchRequests.openSend.collectAsStateWithLifecycle()
    LaunchedEffect(openSend) {
        if (openSend) {
            vm.closeViewer()
            go(Screen.SEND)
            LaunchRequests.consumeOpenSend()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                if (targetState != Screen.HOME) {
                    (slideInHorizontally(tween(300)) { it / 3 } + fadeIn(tween(300))) togetherWith
                        fadeOut(tween(150))
                } else {
                    fadeIn(tween(300)) togetherWith
                        (slideOutHorizontally(tween(250)) { it / 3 } + fadeOut(tween(250)))
                }
            },
            label = "screen",
        ) { current ->
            when (current) {
                Screen.SEND -> SendScreen(
                    vm = vm,
                    state = state,
                    partnerName = session.partnerName,
                    onClose = { go(Screen.HOME) },
                )
                Screen.MOOD -> MoodScreen(
                    state = moodState,
                    myName = firstName,
                    partnerName = session.partnerName,
                    onMove = moodVm::moveTo,
                    onToggleNeed = moodVm::toggleNeed,
                    onNote = moodVm::setNote,
                    onShare = moodVm::share,
                    onClose = { go(Screen.HOME) },
                )
                Screen.MEMORIES -> MemoriesScreen(
                    memories = state.memories,
                    partnerName = session.partnerName,
                    onOpen = vm::openViewer,
                    onClose = { go(Screen.HOME) },
                )
                Screen.HOME -> HomeScreen(
                    state = state,
                    firstName = firstName,
                    partnerName = session.partnerName,
                    safetyCode = safetyCode,
                    onSend = {
                        vm.clearMessage()
                        go(Screen.SEND)
                    },
                    onOpenPhoto = vm::openViewer,
                    onOpenMemories = { go(Screen.MEMORIES) },
                    onClearMessage = vm::clearMessage,
                    onUnpair = onUnpair,
                    onSignOut = onSignOut,
                    moodCard = {
                        MoodCard(
                            state = moodState,
                            myName = firstName,
                            partnerName = session.partnerName,
                            onOpen = {
                                moodVm.beginEdit()
                                go(Screen.MOOD)
                            },
                        )
                    },
                )
            }
        }

        // Hearts float up after each successful send.
        HeartBurst(trigger = state.sentCount + moodState.sharedCount)

        // Drawn last, so it sits on top of every screen (and gets Back first).
        val viewer = state.viewer
        AnimatedVisibility(
            visible = viewer != null,
            enter = fadeIn(tween(200)) + scaleIn(tween(250), initialScale = 0.94f),
            exit = fadeOut(tween(180)),
        ) {
            // Keep showing the last request while the exit animation runs.
            var shown by androidx.compose.runtime.remember { mutableStateOf(viewer) }
            if (viewer != null) shown = viewer
            shown?.let { PhotoViewer(it, session.partnerName, onClose = vm::closeViewer) }
        }
    }
}
