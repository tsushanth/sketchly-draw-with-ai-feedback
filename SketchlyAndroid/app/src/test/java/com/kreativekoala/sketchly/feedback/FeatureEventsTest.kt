package com.kreativekoala.sketchly.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureEventsTest {
    private class MapStore : Activation.Store {
        val m = mutableMapOf<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String) { m[key] = value }
    }

    private val all = FeatureEvents.Steps.ALL

    @Test fun eachStepOncePerDay() {
        val store = MapStore(); val sent = mutableListOf<String>(); var day = "2026-12-26"
        val t = FeatureEvents.Tracker(store, all, { day }) { sent += it; true }
        t.step(FeatureEvents.Steps.DRAWING_SAVED); t.step(FeatureEvents.Steps.DRAWING_SAVED)
        t.step(FeatureEvents.Steps.GALLERY_OPENED)
        day = "2026-12-27"
        t.step(FeatureEvents.Steps.DRAWING_SAVED)
        assertEquals(listOf("step.drawing_saved", "step.gallery_opened", "step.drawing_saved"), sent)
    }

    @Test fun unknownNamesAreNeverSent() {
        val sent = mutableListOf<String>()
        val t = FeatureEvents.Tracker(MapStore(), all, { "2026-12-26" }) { sent += it; true }
        t.step("my drawing.png"); t.step("")
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun failedSendRetriesSameDayOnlyOnFlush() {
        val store = MapStore(); val sent = mutableListOf<String>(); var online = false; var day = "2026-12-26"
        val t = FeatureEvents.Tracker(store, all, { day }) { if (online) { sent += it; true } else false }
        t.step(FeatureEvents.Steps.AI_FEEDBACK_SHOWN); t.step(FeatureEvents.Steps.PAYWALL_OPENED)
        online = true
        t.flush()
        assertEquals(listOf("step.ai_feedback_shown", "step.paywall_opened").sorted(), sent.sorted())
        online = false; day = "2026-12-27"
        t.step(FeatureEvents.Steps.DRAWING_STARTED)
        day = "2026-12-28"; online = true
        t.flush() // yesterday's failed send is dropped, never sent under the wrong day
        assertEquals(2, sent.size)
    }

    @Test fun triggersFitTheServerLimitWithRobotTags() {
        // Server accepts ^[A-Za-z0-9][A-Za-z0-9_.-]{0,47}$; ".robot.prtest" may be appended.
        for (s in all) assertTrue(s, Regex("^[a-z0-9_]+$").matches(s) && (FeatureEvents.PREFIX + s + ".robot.prtest").length <= 48)
    }
}
