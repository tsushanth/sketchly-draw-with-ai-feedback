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
        assertEquals("rating_moment" to LifecycleEvent.SHOWN, RatingCounters.forRating(RatingEvent.MomentRecorded(Source.TRACK_ACTION, 2)))
        assertEquals("rating_purchase" to LifecycleEvent.SHOWN, RatingCounters.forRating(RatingEvent.MomentRecorded(Source.TRACK_PURCHASE, 0)))
        assertEquals("rating_blocked_too_early" to LifecycleEvent.IGNORED, RatingCounters.forRating(RatingEvent.Blocked(Source.TRACK_ACTION, RatingEvent.BlockReason.TOO_EARLY)))
        assertEquals("rating_blocked_ask_gate" to LifecycleEvent.IGNORED, RatingCounters.forRating(RatingEvent.Blocked(Source.TRACK_PURCHASE, RatingEvent.BlockReason.ASK_GATE)))
    }

    @Test fun enjoyAnswersBecomeCounters() {
        assertEquals("enjoy" to LifecycleEvent.SHOWN, RatingCounters.forEnjoy("enjoy_prompt_shown"))
        assertEquals("enjoy_yes" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_yes"))
        assertEquals("enjoy_no" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_no"))
        assertEquals("enjoy" to LifecycleEvent.DISMISSED, RatingCounters.forEnjoy("enjoy_dismissed"))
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

    @Test fun debugBuildsSendNothingAndRobotsAreTagged() {
        val src = File("src/main/java/com/kreativekoala/sketchly/feedback/RatingCounters.kt").readText()
        assertTrue(src.contains("!BuildConfig.DEBUG") && src.contains("RobotDevice.tagTrigger(counter.first, robot)"))
    }

    @Test fun enjoyFeedbackStepAndAbandonedBecomeCounters() {
        assertEquals("enjoy_feedback" to LifecycleEvent.DISMISSED, RatingCounters.forEnjoy("enjoy_skip", mapOf("via" to "button")))
        assertEquals("enjoy_feedback" to LifecycleEvent.DISMISSED, RatingCounters.forEnjoy("enjoy_skip", mapOf("via" to "close")))
        assertEquals("enjoy_feedback_sent" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_feedback_sent", mapOf("has_text" to "true")))
        assertEquals("enjoy_email_opened" to LifecycleEvent.ANSWERED, RatingCounters.forEnjoy("enjoy_email_opened", mapOf("has_text" to "false")))
        assertEquals("enjoy" to LifecycleEvent.IGNORED, RatingCounters.forEnjoy("enjoy_abandoned", mapOf("step" to "question", "how" to "detached")))
        assertEquals("enjoy_feedback" to LifecycleEvent.IGNORED, RatingCounters.forEnjoy("enjoy_abandoned", mapOf("step" to "feedback", "how" to "process_ended")))
        assertEquals("enjoy" to LifecycleEvent.IGNORED, RatingCounters.forEnjoy("enjoy_abandoned"))
        assertNull(RatingCounters.forEnjoy("enjoy_something_new"))
        for (t in listOf("enjoy_feedback", "enjoy_feedback_sent", "enjoy_email_opened")) {
            assertTrue(t, Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,47}$").matches(t))
        }
    }

    @Test fun everyHeldBackReasonPassesTheServerPattern() {
        for (r in RatingEvent.BlockReason.values()) {
            val t = RatingCounters.forRating(RatingEvent.Blocked(Source.TRACK_ACTION, r))!!.first
            assertTrue(t, Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,47}$").matches(t + ".robot_maybe"))
        }
    }

    @Test fun aRecentErrorBlockAlsoCountsItsCause() {
        // 2027-01-01: rating_blocked_recent_error had no error attached, so no block could be tied to a failure. The total stays;
        // rating_err.<code> goes out with it (same event), so the split adds up to the total.
        val err = com.kreativekoala.ratingkit.RatingEvent.Blocked(com.kreativekoala.ratingkit.RatingEvent.Source.TRACK_ACTION, com.kreativekoala.ratingkit.RatingEvent.BlockReason.RECENT_ERROR)
        val total = RatingCounters.forRating(err)!!
        org.junit.Assert.assertEquals(listOf(total, "rating_err.unknown" to total.second), RatingCounters.countersFor(err))
        org.junit.Assert.assertEquals("rating_err.build_failed", RatingCounters.causeTrigger(com.kreativekoala.ratingkit.RatingEvent.BlockReason.RECENT_ERROR, "build_failed"))
        org.junit.Assert.assertEquals("rating_err.unknown", RatingCounters.causeTrigger(com.kreativekoala.ratingkit.RatingEvent.BlockReason.RECENT_ERROR, "Bad code!"))
        org.junit.Assert.assertNull(RatingCounters.causeTrigger(com.kreativekoala.ratingkit.RatingEvent.BlockReason.COOLDOWN, "build_failed"))
        val cool = com.kreativekoala.ratingkit.RatingEvent.Blocked(com.kreativekoala.ratingkit.RatingEvent.Source.TRACK_ACTION, com.kreativekoala.ratingkit.RatingEvent.BlockReason.COOLDOWN)
        org.junit.Assert.assertEquals(listOfNotNull(RatingCounters.forRating(cool)), RatingCounters.countersFor(cool))
        val ask = com.kreativekoala.ratingkit.RatingEvent.AskAttempted(com.kreativekoala.ratingkit.RatingEvent.Source.TRACK_ACTION, 1)
        org.junit.Assert.assertEquals(listOfNotNull(RatingCounters.forRating(ask)), RatingCounters.countersFor(ask))
    }
}
