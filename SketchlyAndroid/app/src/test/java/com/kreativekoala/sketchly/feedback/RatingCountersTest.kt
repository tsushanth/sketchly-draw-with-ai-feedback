package com.kreativekoala.sketchly.feedback

import com.kreativekoala.ratingkit.RatingEvent
import com.kreativekoala.ratingkit.RatingEvent.Source
import com.kreativekoala.usersignal.LifecycleEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RatingCountersTest {
    @Test fun reviewCardEventsBecomeCounters() {
        assertEquals("rating_ask" to LifecycleEvent.SHOWN, RatingCounters.forRating(RatingEvent.AskAttempted(Source.TRACK_ACTION, 1)))
        assertEquals("rating_card" to LifecycleEvent.SHOWN, RatingCounters.forRating(RatingEvent.FlowResult(Source.TRACK_ACTION, 1500, true)))
        assertEquals("rating_card" to LifecycleEvent.IGNORED, RatingCounters.forRating(RatingEvent.FlowResult(Source.TRACK_ACTION, 80, false)))
        assertEquals("rating_request_failed" to LifecycleEvent.SHOWN, RatingCounters.forRating(RatingEvent.FlowRequestFailed(Source.TRACK_ACTION)))
        assertNull(RatingCounters.forRating(RatingEvent.MomentRecorded(Source.TRACK_ACTION, 2)))
        assertNull(RatingCounters.forRating(RatingEvent.Blocked(Source.TRACK_ACTION, RatingEvent.BlockReason.TOO_EARLY)))
    }

    @Test fun enjoyAnswersBecomeCounters() {
        assertEquals("enjoy" to LifecycleEvent.SHOWN, RatingCounters.forEnjoy("enjoy_prompt_shown"))
        assertEquals("enjoy_yes" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_yes"))
        assertEquals("enjoy_no" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_no"))
        assertEquals("enjoy" to LifecycleEvent.DISMISSED, RatingCounters.forEnjoy("enjoy_dismissed"))
        assertNull(RatingCounters.forEnjoy("enjoy_feedback_sent"))
    }

    @Test fun triggersPassTheServerPattern() {
        val events = listOf(RatingEvent.AskAttempted(Source.TRACK_ACTION, 1), RatingEvent.FlowRequestFailed(Source.TRACK_ACTION))
        val triggers = events.mapNotNull { RatingCounters.forRating(it)?.first } +
            listOf("enjoy_prompt_shown", "enjoy_yes", "enjoy_no").mapNotNull { RatingCounters.forEnjoy(it)?.first }
        for (t in triggers) assertTrue(t, Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,47}$").matches(t))
    }

    @Test fun wiredInApplicationBeforeReviewAsk() {
        val app = File("src/main/java/com/kreativekoala/sketchly/SketchlyApplication.kt").readText()
        val counters = app.indexOf("RatingCounters.init(this)")
        assertTrue(counters >= 0 && counters < app.indexOf("ReviewAsk.init(this)"))
        // ReviewAsk no longer sets its own RatingKit listener (it would replace the counters one).
        assertFalse(File("src/main/java/com/kreativekoala/sketchly/ReviewAsk.kt").readText().contains("setEventListener"))
    }

    @Test fun debugBuildsSendNothing() {
        val src = File("src/main/java/com/kreativekoala/sketchly/feedback/RatingCounters.kt").readText()
        assertTrue(src.contains("!BuildConfig.DEBUG") && src.contains("isTestLab(context)"))
    }
}
