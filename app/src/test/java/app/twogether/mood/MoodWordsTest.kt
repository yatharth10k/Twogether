package app.twogether.mood

import org.junit.Assert.assertEquals
import org.junit.Test

class MoodWordsTest {
    @Test
    fun centreIsOkay() {
        assertEquals("Okay", MoodWords.describe(0f, 0f))
        assertEquals("Okay", MoodWords.describe(0.1f, -0.1f))
    }

    @Test
    fun cornersMatchTheirLabels() {
        // great + lots of energy
        assertEquals("Excited", MoodWords.describe(0.5f, 0.5f))
        // not great + lots of energy
        assertEquals("Stressed", MoodWords.describe(-0.55f, 0.4f))
        // not great + drained
        assertEquals("Sad", MoodWords.describe(-0.6f, -0.35f))
        // great + low energy
        assertEquals("Chill", MoodWords.describe(0.35f, -0.6f))
    }

    @Test
    fun edgesOfTheAxes() {
        assertEquals("Happy", MoodWords.describe(0.7f, 0f))
        assertEquals("Energetic", MoodWords.describe(0f, 0.7f))
        assertEquals("Upset", MoodWords.describe(-0.7f, 0f))
        assertEquals("Tired", MoodWords.describe(0f, -0.7f))
    }

    @Test
    fun strengthChangesTheWording() {
        assertEquals("A bit tired", MoodWords.describe(0f, -0.3f))
        assertEquals("Really tired", MoodWords.describe(0f, -1f))
        // Corners of the square are past the circle: still just "really".
        assertEquals("Really excited", MoodWords.describe(1f, 1f))
    }
}
