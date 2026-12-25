package app.twogether.pair

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.twogether.crypto.DeviceKeys
import app.twogether.crypto.PublicKeys
import app.twogether.photo.PhotoCache
import app.twogether.mood.MoodStore
import app.twogether.widget.WidgetUpdater
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PairUi {
    data object Loading : PairUi

    /** Not paired: show "create a code" / "enter a code". */
    data class Unpaired(
        val myCode: String? = null,
        val codeExpiresAt: Long = 0L,
        val busy: Boolean = false,
        val error: String? = null,
    ) : PairUi

    /** Paired, but safety code not confirmed yet (or the partner's keys changed). */
    data class Verify(val partnerName: String, val safetyCode: String, val keyChanged: Boolean) : PairUi

    /** Paired and verified: the normal app. */
    data class Paired(val session: PairSession, val safetyCode: String) : PairUi {
        val partnerName: String get() = session.partnerName
    }

    /** Something is inconsistent; the fix is to unpair and pair again. */
    data class Broken(val reason: String) : PairUi

    /** This Google account isn't one of the two allowed in the security rules. */
    data class NotAllowed(val email: String?) : PairUi
}

class PairViewModel(app: Application) : AndroidViewModel(app) {
    private val user = FirebaseAuth.getInstance().currentUser
        ?: error("PairViewModel needs a signed-in user")
    private val myUid = user.uid
    private val myName = user.displayName?.substringBefore(' ')?.take(60).orEmpty()

    private val repo = PairRepository(FirebaseFirestore.getInstance())
    private val store = PairStore(app)
    private val cache = PhotoCache(app)

    private val _state = MutableStateFlow<PairUi>(PairUi.Loading)
    val state: StateFlow<PairUi> = _state.asStateFlow()

    private var myKeys: PublicKeys? = null
    private var currentPair: PairDoc? = null

    private var listenJob: Job? = null

    /**
     * Watch the pairing on Firebase. Only while the app is on screen: a live
     * connection left open in the background drains the battery.
     */
    fun startListening() {
        if (listenJob?.isActive == true) return
        listenJob = viewModelScope.launch {
            val keys = try {
                DeviceKeys.load(getApplication()).crypto.publicKeys
            } catch (e: CancellationException) {
                throw e // app left the screen meanwhile: not an error
            } catch (e: Exception) {
                _state.value = PairUi.Broken("Couldn't load this phone's encryption keys.")
                return@launch
            }
            myKeys = keys
            repo.observePair(myUid)
                .catch { e ->
                    _state.value = if (e.isPermissionDenied()) {
                        PairUi.NotAllowed(user.email)
                    } else {
                        PairUi.Broken("Couldn't load your pairing: ${e.message}")
                    }
                }
                .collect { pair -> onPairChanged(pair, keys) }
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
    }

    private fun onPairChanged(pair: PairDoc?, mine: PublicKeys) {
        currentPair = pair
        if (pair == null) {
            // Unpaired (by either of you): forget her keys and all photos.
            wipeLocal()
            _state.update { it as? PairUi.Unpaired ?: PairUi.Unpaired() }
            return
        }

        // Is this the pairing this phone remembers, or a NEW one? A new pairing
        // between the same two people gets the same id, so compare the pairing
        // code too. This catches an unpair that happened while this app was
        // closed: this phone never saw the pair disappear, only the new one.
        var pinned = store.get(myUid)
        if (pinned != null) {
            val samePairing = pinned.pairId == pair.id &&
                (pinned.pairing == null || pair.code == null || pinned.pairing == pair.code)
            if (!samePairing) {
                wipeLocal()
                pinned = null
            } else if (pinned.pairing == null && pair.code != null) {
                // Saved by an older version: remember the code from now on.
                pinned = pinned.copy(pairing = pair.code)
                store.save(myUid, pinned)
            }
        } else {
            // Nothing remembered: a brand-new pairing always starts empty.
            wipeLocal()
        }

        val partnerUid = pair.members.firstOrNull { it != myUid }
        val partnerKeys = partnerUid?.let { pair.publicKeys[it] }
        val myKeysOnServer = pair.publicKeys[myUid]
        if (partnerUid == null || partnerKeys == null || myKeysOnServer == null) {
            _state.value = PairUi.Broken("Your pairing is incomplete. Unpair and pair again.")
            return
        }
        if (myKeysOnServer != mine) {
            _state.value = PairUi.Broken(
                "This phone has new encryption keys since you paired (was the app reinstalled?). " +
                    "Unpair and pair again.",
            )
            return
        }

        val partnerName = pair.names[partnerUid].orEmpty().ifBlank { "your partner" }
        // Uses MY keys from this phone and HER keys as received. See SafetyCode.
        val code = SafetyCode.compute(mine, partnerKeys)

        _state.value = when {
            pinned != null && pinned.pairId == pair.id && pinned.verified ->
                if (pinned.partnerKeys == partnerKeys) {
                    PairUi.Paired(
                        PairSession(pair.id, myUid, partnerUid, partnerName, pinned.partnerKeys),
                        code,
                    )
                } else {
                    PairUi.Verify(partnerName, code, keyChanged = true)
                }
            else -> {
                store.save(
                    myUid,
                    PairStore.Pinned(
                        pair.id, partnerUid, partnerName, partnerKeys, verified = false, pairing = pair.code,
                    ),
                )
                PairUi.Verify(partnerName, code, keyChanged = false)
            }
        }
    }

    fun createCode() {
        val keys = myKeys ?: return
        val previous = (_state.value as? PairUi.Unpaired)?.myCode
        setUnpaired { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                previous?.let { runCatching { repo.deleteCode(it) } }
                val code = repo.createCode(myUid, myName, keys)
                setUnpaired {
                    it.copy(
                        myCode = code,
                        codeExpiresAt = System.currentTimeMillis() + PairRepository.CODE_LIFETIME_MS,
                        busy = false,
                    )
                }
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun cancelCode() {
        val code = (_state.value as? PairUi.Unpaired)?.myCode ?: return
        setUnpaired { it.copy(myCode = null) }
        viewModelScope.launch { runCatching { repo.deleteCode(code) } }
    }

    fun join(code: String) {
        val keys = myKeys ?: return
        if (!code.matches(Regex("\\d{6}"))) return
        setUnpaired { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                repo.join(code, myUid, myName, keys)
                // The pair listener moves us on to the safety code screen.
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** "The safety codes match." */
    fun confirmMatch() {
        val pair = currentPair ?: return
        val partnerUid = pair.members.firstOrNull { it != myUid } ?: return
        val partnerKeys = pair.publicKeys[partnerUid] ?: return
        val name = pair.names[partnerUid].orEmpty().ifBlank { "your partner" }
        store.save(
            myUid,
            PairStore.Pinned(pair.id, partnerUid, name, partnerKeys, verified = true, pairing = pair.code),
        )
        myKeys?.let { onPairChanged(pair, it) }
    }

    /** Also used for "the codes don't match". */
    fun unpair() {
        val pair = currentPair
        wipeLocal()
        _state.value = PairUi.Unpaired()
        if (pair != null) viewModelScope.launch { runCatching { repo.deletePair(pair.id) } }
    }

    /** Forget everything this phone kept for the pairing: her keys, photos, moods. */
    private fun wipeLocal() {
        store.clear(myUid)
        cache.clearAll()
        MoodStore.clearAll(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    private fun setUnpaired(change: (PairUi.Unpaired) -> PairUi.Unpaired) =
        _state.update { if (it is PairUi.Unpaired) change(it) else it }

    private fun fail(e: Exception) {
        // A non-allowed account is already caught by the pair listener above,
        // so a refusal here means the rules rejected this particular attempt.
        val message = when {
            e is PairingException -> e.message
            e.isPermissionDenied() ->
                "Firebase refused that. The code may have expired or already been used."
            e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Can't reach Firebase. Check your internet connection."
            else -> "Something went wrong: ${e.message ?: e.javaClass.simpleName}"
        }
        setUnpaired { it.copy(busy = false, error = message) }
    }

    private fun Throwable.isPermissionDenied() =
        this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.PERMISSION_DENIED
}
