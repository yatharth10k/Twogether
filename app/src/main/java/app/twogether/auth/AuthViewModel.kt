package app.twogether.auth

import android.app.Application
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.twogether.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * A ViewModel survives screen rotation, so the UI can re-read [user] after the
 * Activity is recreated. It holds no Activity reference itself.
 */
class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = AuthRepository(
        auth = FirebaseAuth.getInstance(),
        credentialManager = CredentialManager.create(app),
        // Generated from google-services.json. If this line fails to compile,
        // enable the Google provider in Firebase and re-download the JSON.
        webClientId = app.getString(R.string.default_web_client_id),
    )

    val user: StateFlow<FirebaseUser?> =
        repo.userFlow.stateIn(viewModelScope, SharingStarted.Eagerly, repo.currentUser)

    suspend fun signIn(activityContext: Context): SignInResult =
        repo.signInWithGoogle(activityContext)

    suspend fun signOut() {
        // Decrypted photos never outlive the signed-in session.
        app.twogether.photo.PhotoCache(getApplication()).clearAll()
        app.twogether.mood.MoodStore.clearAll(getApplication())
        app.twogether.widget.WidgetUpdater.refresh(getApplication())
        repo.signOut()
    }
}
