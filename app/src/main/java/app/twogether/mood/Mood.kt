package app.twogether.mood

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * A mood is a point on the mood pad:
 *   x = how pleasant it feels, -1 (not great) .. +1 (great)
 *   y = how much energy you have, -1 (drained) .. +1 (buzzing)
 * plus what would help, and a little note.
 */
data class Mood(
    val x: Float,
    val y: Float,
    val needs: List<String> = emptyList(), // ids from MoodWords.NEEDS
    val note: String = "",
) {
    /** "Chill", "A bit tired", "Really excited"… */
    val word: String get() = MoodWords.describe(x, y)

    fun toBytes(): ByteArray = JSONObject()
        .put("v", 1)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("needs", JSONArray(needs))
        .put("note", note)
        .toString()
        .toByteArray(Charsets.UTF_8)

    companion object {
        const val NOTE_LIMIT = 120

        /** Reads a mood, keeping only sane values (it came from another phone). */
        fun fromBytes(bytes: ByteArray): Mood {
            val o = JSONObject(String(bytes, Charsets.UTF_8))
            val needs = o.optJSONArray("needs")
                ?.let { arr -> List(arr.length()) { arr.optString(it) } }
                .orEmpty()
                .filter { it in MoodWords.NEEDS }
                .distinct()
            return Mood(
                x = o.getDouble("x").toFloat().coerceIn(-1f, 1f),
                y = o.getDouble("y").toFloat().coerceIn(-1f, 1f),
                needs = needs,
                note = o.optString("note").take(NOTE_LIMIT),
            )
        }
    }
}

/** Turning a point into a word, and the "what would help" choices. No Android code: unit-tested. */
object MoodWords {
    /**
     * Twelve moods around the pad, every 30°, starting at "great, medium energy"
     * (straight right) and going anticlockwise (up = more energy).
     */
    private val AROUND = listOf(
        "Happy", "Cheerful", "Excited", // pleasant, rising energy
        "Energetic", "Tense", "Stressed", // high energy, getting unpleasant
        "Upset", "Sad", "Bored", // unpleasant, falling energy
        "Tired", "Chill", "Content", // low energy, getting pleasant again
    )

    fun describe(x: Float, y: Float): String {
        val strength = hypot(x, y).coerceAtMost(1f)
        if (strength < 0.2f) return "Okay"
        var degrees = Math.toDegrees(atan2(y, x).toDouble())
        if (degrees < 0) degrees += 360.0
        val word = AROUND[((degrees + 15) / 30).toInt() % AROUND.size]
        return when {
            strength < 0.5f -> "A bit ${word.lowercase()}"
            strength > 0.85f -> "Really ${word.lowercase()}"
            else -> word
        }
    }

    /** "What would help": id to label. The ids are what gets stored. */
    val NEEDS: Map<String, String> = linkedMapOf(
        "call" to "A call",
        "hug" to "A hug",
        "space" to "Some space",
        "food" to "Food",
        "listen" to "Someone to listen",
        "distract" to "A distraction",
        "cheer" to "Encouragement",
    )
}
