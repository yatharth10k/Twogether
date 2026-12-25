package app.twogether.photo

/**
 * Photos fill slots 1, 2, 3… in order each day, so "what's new?" doesn't need
 * the whole day downloaded again: skip the slots already on this phone, fetch
 * the next ones, and stop at the first empty slot.
 *
 * [store] runs after EACH photo, so if Android cuts us off halfway, the photos
 * already fetched are kept and the next try carries on from there.
 */
suspend fun <T : Any> fetchNewSlots(
    slots: IntRange,
    alreadyHave: (Int) -> Boolean,
    fetch: suspend (Int) -> T?,
    store: suspend (T) -> Unit,
) {
    for (slot in slots) {
        if (alreadyHave(slot)) continue
        store(fetch(slot) ?: return)
    }
}
