package app.twogether.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

sealed interface SignInResult {
    data object Success : SignInResult
    data object Cancelled : SignInResult
    data class Error(val message: String) : SignInResult
}

/**
 * Google sign-in in two steps:
 *  1. Android's Credential Manager shows the "Sign in with Google" sheet and
 *     gives us a Google ID token (a signed statement "this is account X").
 *  2. We hand that token to Firebase Auth, which creates/loads our Firebase user.
 *
 * [webClientId] is the OAuth "Web client" ID that Firebase creates when you
 * enable the Google provider; the google-services plugin puts it in
 * R.string.default_web_client_id.
 */
class AuthRepository(
    private val auth: FirebaseAuth,
    private val credentialManager: CredentialManager,
    private val webClientId: String,
) {
    val currentUser: FirebaseUser? get() = auth.currentUser

    /** Emits the signed-in user (or null) now and every time it changes. */
    val userFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /** [activityContext] must be an Activity: the account picker is shown on top of it. */
    suspend fun signInWithGoogle(activityContext: Context): SignInResult {
        val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption)
            .build()

        return try {
            val credential = credentialManager.getCredential(activityContext, request).credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                SignInResult.Success
            } else {
                SignInResult.Error("Unexpected credential type: ${credential.type}")
            }
        } catch (e: GetCredentialCancellationException) {
            SignInResult.Cancelled
        } catch (e: NoCredentialException) {
            // Usually means the app's SHA-1 fingerprint isn't registered in Firebase,
            // or there is no Google account on the phone.
            SignInResult.Error(
                "Couldn't get a Google sign-in. Check that a Google account is on this " +
                    "phone and that the app's SHA-1 is added in Firebase project settings.",
            )
        } catch (e: GetCredentialException) {
            SignInResult.Error(e.message ?: "Google sign-in failed.")
        } catch (e: GoogleIdTokenParsingException) {
            SignInResult.Error("Google returned a token we couldn't read.")
        } catch (e: FirebaseException) {
            SignInResult.Error(e.message ?: "Firebase sign-in failed.")
        }
    }

    suspend fun signOut() {
        auth.signOut()
        // Also forget the "last used account" so the picker shows again next time.
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        } catch (_: Exception) {
            // Not critical: Firebase is already signed out.
        }
    }
}
