package com.kreativekoala.sketchly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Play review card is asked for only from the calm screen, and never on the first day or after a single success. */
class ReviewAskTest {
    private val src = File("src/main/java/com/kreativekoala/sketchly")

    @Test fun askedOnlyFromCalmScreens() {
        val callers = src.walkTopDown().filter { it.extension == "kt" && it.name != "ReviewAsk.kt" }
            .filter { it.readText().contains("ReviewAsk.askIfDue") }.map { it.name }.toSet()
        assertEquals(setOf("AiFeedbackScreen.kt"), callers)
    }

    @Test fun scheduleNeedsTwoSuccessesAndADay() {
        assertEquals(2, ReviewAsk.CONFIG.minMoments)
        assertEquals(1, ReviewAsk.CONFIG.minDaysSinceFirstOpen)
        assertTrue(ReviewAsk.SETTLE_MILLIS >= 1_000L)
    }
}
