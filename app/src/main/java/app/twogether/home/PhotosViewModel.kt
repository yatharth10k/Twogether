package app.twogether.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.twogether.AppConfig
import app.twogether.crypto.DeviceKeys
import app.twogether.pair.PairSession
import app.twogether.photo.PhotoCache
import app.twogether.photo.PhotoCompressor
import app.twogether.photo.PhotoRepository
import app.twogether.photo.SendLimitReachedException
import app.twogether.push.DeviceTokens
import app.twogether.push.PingWorker
import app.twogether.time.Day
import app.twogether.widget.WidgetUpdater
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A decrypted photo on this phone. Images are loaded from [file] when shown. */
class ShownPhoto(val id: String, val file: File, val sentAtMillis: Long, val fromMe: Boolean)

/** One earlier day in Memories: everything either of you sent that day. */
class MemoryDay(val day: String, val label: String, val photos: List<ShownPhoto>)

/** The full-screen viewer: which photos you can swipe through, and where it opened. */
class ViewerRequest(val photos: List<ShownPhoto>, val startIndex: Int)

/** The photo chosen but not sent yet. */
class PendingPhoto(val preview: ImageBitmap, val jpeg: ByteArray, val width: Int, val height: Int)

data class PhotosUiState(
    // Home
    val incoming: List<ShownPhoto> = emptyList(),
    val loaded: Boolean = false,
    val unreadable: Int = 0,
    val sent: List<ShownPhoto> = emptyList(),
    val memories: List<MemoryDay> = emptyList(),
    val keystoreProtected: Boolean? = null,
    val viewer: ViewerRequest? = null,
    /** How many I've sent today, as the SERVER counts them. Null until known. */
    val sentTodayCount: Int? = null,
    // Send
    val pending: PendingPhoto? = null,
    val preparing: Boolean = false,
    val sending: Boolean = false,
    /** Goes up by one after each successful send, so the send screen can close. */
    val sentCount: Int = 0,
    // Both
    val message: String? = null,
    val isError: Boolean = false,
) {
    /** "X of 8 left today". Null until the server has answered. */
    val leftToday: Int? get() = sentTodayCount?.let { (AppConfig.DAILY_PHOTO_LIMIT - it).coerceAtLeast(0) }
}

class PhotosViewModel(
    private val app: Application,
    private val session: PairSession,
) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(PhotosUiState())
    val state: StateFlow<PhotosUiState> = _state.asStateFlow()

    private val cache = PhotoCache(app)
    private val keys = viewModelScope.async { DeviceKeys.load(app) }
    private val repository = viewModelScope.async {
        PhotoRepository(FirebaseFirestore.getInstance(), keys.await().crypto, session, cache)
    }

    /** Emits today's date, and again when midnight passes while the app is open. */
    private val days = flow {
        while (true) {
            emit(Day.today())
            delay(30_000)
        }
    }.distinctUntilChanged()

    private var syncJob: Job? = null
    private var countedDay: String? = null // the day sentTodayCount is about

    init {
        // At midnight "today" empties and yesterday moves into Memories.
        viewModelScope.launch { days.collect { reload() } }
    }

    /**
     * Listen for her photos. Called whenever the paired screens appear, and
     * stopped when they disappear (e.g. unpairing), so a fresh listener always
     * starts. If Firebase refuses or drops it (for example, while a pairing is
     * still being set up), it tries again: after 2 s, 4 s, 8 s… up to 1 minute.
     */
    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            val loaded = runCatching { keys.await() }.getOrNull()
            ensureActive() // app left the screen meanwhile: not an error
            _state.update { it.copy(keystoreProtected = loaded?.keystoreProtected) }
            if (loaded == null) {
                showError("Couldn't set up this phone's encryption keys.")
                return@launch
            }
            val repo = repository.await()

            // Tell her phone where to ping this one (skipped if already saved).
            launch {
                runCatching { DeviceTokens.register(session.pairId, session.myUid) }
            }

            // "X of 8 left today": the server's count, restarted each new day.
            launch {
                days.collectLatest { day ->
                    if (day != countedDay) _state.update { it.copy(sentTodayCount = null) }
                    countedDay = day
                    repo.observeSentCount(day)
                        .retryWhen { cause, attempt -> retryAfter(cause, attempt, showErrors = false) }
                        .collect { count -> _state.update { it.copy(sentTodayCount = count) } }
                }
            }

            repo.archivePartnerPhotos()
                .retryWhen { cause, attempt -> retryAfter(cause, attempt, showErrors = true) }
                .collect { unreadable ->
                    _state.update { it.copy(unreadable = unreadable) }
                    reload()
                }
        }
    }

    fun stopSync() {
        syncJob?.cancel()
        syncJob = null
    }

    /** Wait 2 s, 4 s, 8 s… (max 1 min), then try a dropped listener again. */
    private suspend fun retryAfter(cause: Throwable, attempt: Long, showErrors: Boolean): Boolean {
        if (cause is CancellationException) return false
        if (showErrors && attempt >= 2) showError(explain(cause)) // only if it keeps failing
        delay(minOf(60_000L, 2_000L shl attempt.toInt().coerceAtMost(5)))
        return true
    }

    /** Rebuild every list from the private cache on this phone. */
    private suspend fun reload() {
        val today = Day.today()
        val (incoming, sent, memories) = withContext(Dispatchers.IO) {
            fun shown(day: String, kind: PhotoCache.Kind) = cache.list(day, kind).map {
                ShownPhoto(it.id, it.file, it.sentAtMillis, fromMe = kind == PhotoCache.Kind.SENT)
            }
            Triple(
                shown(today, PhotoCache.Kind.RECEIVED),
                shown(today, PhotoCache.Kind.SENT),
                cache.days().filter { it != today }.map { day ->
                    MemoryDay(
                        day = day,
                        label = Day.label(day),
                        photos = (shown(day, PhotoCache.Kind.SENT) + shown(day, PhotoCache.Kind.RECEIVED))
                            .sortedByDescending { it.sentAtMillis },
                    )
                }.filter { it.photos.isNotEmpty() },
            )
        }
        val widgetChanged = incoming.map { it.id } != _state.value.incoming.map { it.id } || !_state.value.loaded
        _state.update { it.copy(incoming = incoming, sent = sent, memories = memories, loaded = true) }
        // Today's photos from her changed (new photo, or a new day): redraw the widget.
        if (widgetChanged) WidgetUpdater.refresh(app)
    }

    // ── Viewer ─────────────────────────────────────────────────────────────

    fun openViewer(photos: List<ShownPhoto>, index: Int) =
        _state.update { it.copy(viewer = ViewerRequest(photos, index)) }

    fun closeViewer() = _state.update { it.copy(viewer = null) }

    // ── Sending ────────────────────────────────────────────────────────────

    fun onPicked(uri: Uri) = prepare { PhotoCompressor.fromUri(app, uri) }

    fun onCaptured(bitmap: Bitmap, rotationDegrees: Int, mirror: Boolean) =
        prepare { PhotoCompressor.fromBitmap(bitmap, rotationDegrees, mirror) }

    private fun prepare(compress: () -> ByteArray) {
        _state.update { it.copy(preparing = true, message = null) }
        viewModelScope.launch {
            try {
                val pending = withContext(Dispatchers.Default) {
                    val jpeg = compress()
                    val (w, h) = PhotoCompressor.sizeOf(jpeg)
                    val preview = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).asImageBitmap()
                    PendingPhoto(preview, jpeg, w, h)
                }
                _state.update { it.copy(pending = pending, preparing = false) }
            } catch (e: Exception) {
                _state.update { it.copy(preparing = false) }
                showError("Couldn't read that photo.")
            }
        }
    }

    fun discard() = _state.update { it.copy(pending = null, message = null) }

    fun send() {
        val pending = _state.value.pending ?: return
        if (_state.value.sending) return
        _state.update { it.copy(sending = true, message = null) }
        viewModelScope.launch {
            try {
                repository.await().send(pending.jpeg)
                _state.update {
                    it.copy(
                        sending = false,
                        pending = null,
                        sentCount = it.sentCount + 1,
                        message = "Sent to ${session.partnerName} ♥\uFE0E",
                        isError = false,
                    )
                }
                // Ping her phone. A background job, so it still goes out if you
                // close the app right after sending.
                PingWorker.send(app)
                reload()
            } catch (e: Exception) {
                _state.update { it.copy(sending = false) }
                showError(explain(e))
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun showError(text: String) = _state.update { it.copy(message = text, isError = true) }

    private fun explain(e: Throwable): String = when {
        e is SendLimitReachedException ->
            "You've sent all ${AppConfig.DAILY_PHOTO_LIMIT} photos for today. More tomorrow ♥\uFE0E"
        e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Firebase refused this. Check that your phone's date and time are set " +
                "automatically, and that the newest Firestore rules are published."
        e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Can't reach Firebase. Check your internet connection."
        else -> "Something went wrong: ${e.message ?: e.javaClass.simpleName}"
    }
}
