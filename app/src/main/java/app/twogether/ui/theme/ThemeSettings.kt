package app.twogether.ui.theme

import android.content.Context
import app.twogether.widget.WidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light, dark, or whatever the phone is set to (the default). */
enum class ThemeMode(val label: String) {
    SYSTEM("Phone's setting"),
    LIGHT("Light"),
    DARK("Dark"),
}

/**
 * The theme choice, saved on this phone only (it's a personal preference, so
 * it isn't synced to Firebase). The app and the widget both follow it.
 */
object ThemeSettings {
    private const val PREFS = "twogether_settings"
    private const val KEY = "theme"

    private val state = MutableStateFlow(ThemeMode.SYSTEM)
    private var loaded = false

    fun mode(context: Context): StateFlow<ThemeMode> {
        load(context)
        return state.asStateFlow()
    }

    fun current(context: Context): ThemeMode {
        load(context)
        return state.value
    }

    /** true = dark, false = light, null = follow the phone. */
    fun forcedDark(context: Context): Boolean? = when (current(context)) {
        ThemeMode.SYSTEM -> null
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    fun set(context: Context, mode: ThemeMode) {
        load(context)
        prefs(context).edit().putString(KEY, mode.name).apply()
        state.value = mode
        WidgetUpdater.refresh(context) // redraw the widget in the new colours
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        state.value = prefs(context).getString(KEY, null)
            ?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } }
            ?: ThemeMode.SYSTEM
        loaded = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
