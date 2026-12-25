package app.twogether.mood

import android.content.Context
import org.json.JSONObject

/**
 * YOUR last shared mood, kept on this phone. (The copy in Firebase is
 * encrypted to HER key, so this phone can't read it back, same as photos.)
 * Wiped when you unpair or sign out.
 */
class MoodStore(context: Context) {
    class Saved(val mood: Mood, val sharedAtMillis: Long)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(pairId: String): Saved? = runCatching {
        val o = JSONObject(prefs.getString(pairId, null) ?: return null)
        Saved(
            Mood.fromBytes(o.getString("mood").toByteArray(Charsets.UTF_8)),
            o.getLong("at"),
        )
    }.getOrNull()

    fun save(pairId: String, mood: Mood, atMillis: Long) {
        val o = JSONObject().put("mood", String(mood.toBytes(), Charsets.UTF_8)).put("at", atMillis)
        prefs.edit().putString(pairId, o.toString()).apply()
    }

    companion object {
        private const val PREFS = "twogether_mood"

        fun clearAll(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}
