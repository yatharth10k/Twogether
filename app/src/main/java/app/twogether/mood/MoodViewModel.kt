package app.twogether.mood

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.twogether.crypto.DeviceKeys
import app.twogether.pair.PairSession
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MoodUiState(
    /** My last shared mood (from this phone), and when. */
    val mine: Mood? = null,
    val mineAtMillis: Long? = null,
    val partner: PartnerMood = PartnerMood.None,
    /** What I'm choosing on the mood screen; null = no dot placed yet. */
    val draft: Mood? = null,
    val sharing: Boolean = false,
    /** Goes up by one after each successful share (closes the screen, floats hearts). */
    val sharedCount: Int = 0,
    val error: String? = null,
)

/** Kept separate from the photo code on purpose: moods can't break photos. */
class MoodViewModel(
    private val app: Application,
    private val session: PairSession,
) : AndroidViewModel(app) {

    private val store = MoodStore(app)
    private val repository = viewModelScope.async {
        MoodRepository(FirebaseFirestore.getInstance(), DeviceKeys.load(app).crypto, session)
    }

    private val _state = MutableStateFlow(
        store.get(session.pairId).let { MoodUiState(mine = it?.mood, mineAtMillis = it?.sharedAtMillis) },
    )
    val state: StateFlow<MoodUiState> = _state.asStateFlow()

    private var listenJob: Job? = null

    /** Listen for her mood while the paired screens are shown (retries like photos do). */
    fun startSync() {
        if (listenJob?.isActive == true) return
        listenJob = viewModelScope.launch {
            val repo = runCatching { repository.await() }.getOrNull() ?: return@launch
            repo.observePartner()
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) return@retryWhen false
                    delay(minOf(60_000L, 2_000L shl attempt.toInt().coerceAtMost(5)))
                    true
                }
                .collect { partner -> _state.update { it.copy(partner = partner) } }
        }
    }

    fun stopSync() {
        listenJob?.cancel()
        listenJob = null
    }

    // ── Choosing my mood ──────────────────────────────────────────────────

    /** Opening the mood screen: start from my current mood (or no dot yet). */
    fun beginEdit() = _state.update { it.copy(draft = it.mine, error = null) }

    fun moveTo(x: Float, y: Float) = _state.update {
        val d = it.draft ?: Mood(0f, 0f)
        it.copy(draft = d.copy(x = x.coerceIn(-1f, 1f), y = y.coerceIn(-1f, 1f)))
    }

    fun toggleNeed(id: String) = _state.update {
        val d = it.draft ?: return@update it
        it.copy(draft = d.copy(needs = if (id in d.needs) d.needs - id else d.needs + id))
    }

    fun setNote(note: String) = _state.update {
        val d = it.draft ?: Mood(0f, 0f)
        it.copy(draft = d.copy(note = note.take(Mood.NOTE_LIMIT)))
    }

    fun share() {
        val draft = _state.value.draft ?: return
        if (_state.value.sharing) return
        val mood = draft.copy(note = draft.note.trim())
        _state.update { it.copy(sharing = true, error = null) }
        viewModelScope.launch {
            try {
                repository.await().share(mood)
                val now = System.currentTimeMillis()
                store.save(session.pairId, mood, now)
                _state.update {
                    it.copy(mine = mood, mineAtMillis = now, sharing = false, sharedCount = it.sharedCount + 1)
                }
            } catch (e: Exception) {
                _state.update { it.copy(sharing = false, error = explain(e)) }
            }
        }
    }

    private fun explain(e: Exception): String = when {
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Firebase refused this. Make sure the newest Firestore rules are published."
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Can't reach Firebase. Check your internet connection."
        else -> "Couldn't share your mood: ${e.message ?: e.javaClass.simpleName}"
    }
}
