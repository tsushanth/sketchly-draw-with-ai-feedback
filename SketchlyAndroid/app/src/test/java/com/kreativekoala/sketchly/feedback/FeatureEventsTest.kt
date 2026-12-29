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

    // ---- failure counters (owner 2026-12-26) ----

    private fun captured(block: () -> Unit): List<String> {
        val seen = mutableListOf<String>()
        FeatureEvents.testSink = { seen += it }
        try { block() } finally { FeatureEvents.testSink = null }
        return seen
    }

    @Test fun stepListIsComplete() {
        assertEquals(setOf("drawing_started", "drawing_saved", "ai_feedback_shown", "feedback_limit", "gallery_opened", "paywall_opened",
            "drawing_save_fail", "gallery_drawing_opened", "gallery_drawing_open_fail", "ai_feedback_fail", "ai_feedback_fail_missing",
            "purchase_ok", "purchase_pending", "purchase_cancelled", "purchase_owned", "purchase_fail_network", "purchase_fail_other",
            "update_prompt_shown", "update_accepted", "update_dismissed", "update_installed", "fallback_store_opened",
            "whats_new_shown", "whats_new_dismissed"), all)
    }

    @Test fun saveAndFeedbackFailuresAreCountedButCancellationIsNot() {
        assertEquals(listOf("drawing_save_fail"), captured { FeatureEvents.stepFailure(FeatureEvents.Steps.DRAWING_SAVE_FAIL, java.io.IOException("ENOSPC")) })
        assertEquals(listOf("ai_feedback_fail"), captured { FeatureEvents.stepFailure(FeatureEvents.Steps.AI_FEEDBACK_FAIL, IllegalStateException("model")) })
        assertEquals(emptyList<String>(), captured { FeatureEvents.stepFailure(FeatureEvents.Steps.DRAWING_SAVE_FAIL, kotlinx.coroutines.CancellationException()) })
    }

    @Test fun failureStepsAreSentOncePerDayLikeTheOthers() {
        val sent = mutableListOf<String>()
        val t = FeatureEvents.Tracker(MapStore(), all, { "2026-12-26" }) { sent += it; true }
        t.step(FeatureEvents.Steps.AI_FEEDBACK_FAIL); t.step(FeatureEvents.Steps.AI_FEEDBACK_FAIL); t.step(FeatureEvents.Steps.DRAWING_SAVE_FAIL)
        assertEquals(listOf("step.ai_feedback_fail", "step.drawing_save_fail"), sent)
    }

    @Test fun purchaseResponseCodesMapToFixedBuckets() {
        val c = com.android.billingclient.api.BillingClient.BillingResponseCode::class.java
        fun code(name: String) = c.getField(name).getInt(null)
        assertEquals("purchase_ok", FeatureEvents.purchaseStep(code("OK"), purchased = true))
        assertEquals("purchase_pending", FeatureEvents.purchaseStep(code("OK"), purchased = false))
        assertEquals("purchase_cancelled", FeatureEvents.purchaseStep(code("USER_CANCELED")))
        assertEquals("purchase_owned", FeatureEvents.purchaseStep(code("ITEM_ALREADY_OWNED")))
        for (n in listOf("SERVICE_DISCONNECTED", "SERVICE_UNAVAILABLE", "BILLING_UNAVAILABLE", "NETWORK_ERROR")) assertEquals(n, "purchase_fail_network", FeatureEvents.purchaseStep(code(n)))
        for (n in listOf("ERROR", "DEVELOPER_ERROR", "ITEM_UNAVAILABLE", "FEATURE_NOT_SUPPORTED", "ITEM_NOT_OWNED")) assertEquals(n, "purchase_fail_other", FeatureEvents.purchaseStep(code(n)))
        for (code in -3..12) assertTrue("$code", FeatureEvents.purchaseStep(code) in all)
    }
}
