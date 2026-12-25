package app.twogether.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.UUID
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.twogether.auth.AuthViewModel
import app.twogether.pair.PairLoading
import app.twogether.pair.PairProblemScreen
import app.twogether.pair.PairUi
import app.twogether.pair.PairViewModel
import app.twogether.pair.PairingScreen
import app.twogether.pair.SafetyCodeScreen
import app.twogether.home.CoupleApp
import kotlinx.coroutines.launch

/**
 * Top of the UI tree:
 *   signed out            -> sign-in
 *   signed in, unpaired   -> pairing (code)
 *   paired, unverified    -> safety code check
 *   paired + verified     -> the app
 */
@Composable
fun AppRoot(authViewModel: AuthViewModel = viewModel()) {
    val user by authViewModel.user.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = user,
            contentKey = { it?.uid },
            transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(250)) },
            label = "auth",
        ) { currentUser ->
            if (currentUser == null) {
                SignInScreen(onSignIn = authViewModel::signIn)
            } else {
                // New id per sign-in (kept across screen rotation), so screens start
                // fresh after signing out and back in, even with the same account.
                val session = rememberSaveable(currentUser.uid) { UUID.randomUUID().toString() }
                SignedIn(
                    session = session,
                    firstName = currentUser.displayName?.substringBefore(' '),
                    onSignOut = { scope.launch { authViewModel.signOut() } },
                )
            }
        }
    }
}

@Composable
private fun SignedIn(session: String, firstName: String?, onSignOut: () -> Unit) {
    val pairVm: PairViewModel = viewModel(key = "pair-$session")
    val pairState by pairVm.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(pairVm) {
        pairVm.startListening()
        onStopOrDispose { pairVm.stopListening() }
    }

    AnimatedContent(
        targetState = pairState,
        contentKey = { it::class },
        transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) },
        label = "pair",
    ) { state ->
        when (state) {
            PairUi.Loading -> PairLoading()
            is PairUi.Unpaired -> PairingScreen(
                state = state,
                onCreateCode = pairVm::createCode,
                onCancelCode = pairVm::cancelCode,
                onJoin = pairVm::join,
                onSignOut = onSignOut,
            )
            is PairUi.Verify -> SafetyCodeScreen(
                state = state,
                onMatch = pairVm::confirmMatch,
                onNoMatch = pairVm::unpair,
                onSignOut = onSignOut,
            )
            is PairUi.Paired -> CoupleApp(
                sessionKey = session,
                session = state.session,
                firstName = firstName,
                safetyCode = state.safetyCode,
                onUnpair = pairVm::unpair,
                onSignOut = onSignOut,
            )
            is PairUi.Broken -> PairProblemScreen(
                title = "Let's fix your pairing",
                message = state.reason,
                onUnpair = pairVm::unpair,
                onSignOut = onSignOut,
            )
            is PairUi.NotAllowed -> PairProblemScreen(
                title = "Firebase said no",
                message = "Twogether only works for two specific Google accounts. Either " +
                    (state.email ?: "this account") + " isn't one of them, or the security " +
                    "rules haven't been published with your two emails yet.",
                onUnpair = null,
                onSignOut = onSignOut,
            )
        }
    }
}
