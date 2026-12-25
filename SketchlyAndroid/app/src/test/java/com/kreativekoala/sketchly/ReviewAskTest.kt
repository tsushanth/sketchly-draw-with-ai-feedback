package com.kreativekoala.sketchly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Play review card is asked for only from the calm screen, and at the first success on any day. */
class ReviewAskTest {
    private val src = File("src/main/java/com/kreativekoala/sketchly")

    @Test fun askedOnlyFromCalmScreens() {
        val callers = src.walkTopDown().filter { it.extension == "kt" && it.name != "ReviewAsk.kt" }
            .filter { it.readText().contains("ReviewAsk.askIfDue") }.map { it.name }.toSet()
        // The feedback result screen, and the gallery (calm, idle) right before "Enjoying Sketchly?" there.
        assertEquals(setOf("AiFeedbackScreen.kt", "SketchlyNavGraph.kt"), callers)
    }

    @Test fun scheduleAsksAtTheFirstSuccessOnAnyDay() {
        assertEquals(1, ReviewAsk.CONFIG.minMoments)
        assertEquals(0, ReviewAsk.CONFIG.minDaysSinceFirstOpen)
        val now = 1_800_000_000_000L
        assertEquals(com.kreativekoala.ratingkit.RatingPolicy.Decision.Ask, com.kreativekoala.ratingkit.RatingPolicy.decide(com.kreativekoala.ratingkit.RatingPolicy.State(firstOpenAt = now - 60_000, moments = 1), now, ReviewAsk.CONFIG, com.kreativekoala.ratingkit.RatingPolicy.Trigger.MOMENT))
        // Play's quota and our own backoff still apply: 3 lifetime asks, the gaps, and the quiet period after an error.
        assertEquals(3, ReviewAsk.CONFIG.maxAttempts)
        assertEquals(listOf(60, 120), ReviewAsk.CONFIG.gapsDays)
        assertTrue(ReviewAsk.SETTLE_MILLIS >= 1_000L)
    }
}
