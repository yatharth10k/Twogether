package app.twogether

/**
 * App-wide constants. If you change DAY_TIME_ZONE, the same offset must also be
 * changed in serverToday() in firestore.rules, because the server decides what
 * "today" is too. Use a fixed offset like "UTC-05:00" if your country has
 * daylight saving, because the rules can't follow it.
 */
object AppConfig {
    /** The time zone whose midnight starts a new day (photos reset). */
    const val DAY_TIME_ZONE = "Asia/Kolkata"

    /** Max photos each person can send per day (also enforced server-side). */
    const val DAILY_PHOTO_LIMIT = 8
}
