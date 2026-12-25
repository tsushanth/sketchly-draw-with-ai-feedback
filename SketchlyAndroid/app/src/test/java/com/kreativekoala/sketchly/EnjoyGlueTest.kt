package com.kreativekoala.sketchly

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** "Enjoying Sketchly?" glue: the library owns eligibility; the app records each success and offers it after the review ask. */
class EnjoyGlueTest {
    private fun src(path: String) = File("src/main/java/com/kreativekoala/sketchly/$path").readText()

    @Test fun feedbackShownRecordsBothSuccessesThenAsksReviewFirst() {
        val s = src("ui/aifeedback/AiFeedbackScreen.kt")
        val enjoyRecord = s.indexOf("EnjoyPrompt.recordFeedbackShown(context)")
        val ratingRecord = s.indexOf("ReviewAsk.recordSuccess(context)")
        val review = s.indexOf("ReviewAsk.askIfDue(it)")
        val enjoy = s.indexOf("EnjoyPrompt.maybeShow(it, EnjoyPrompt.PLACEMENT_AFTER_FEEDBACK)")
        assertTrue(enjoyRecord >= 0 && ratingRecord >= 0)
        assertTrue(review in 0 until enjoy)
    }

    @Test fun galleryAsksReviewBeforeTheQuestion() {
        val s = src("navigation/SketchlyNavGraph.kt")
        val review = s.indexOf("ReviewAsk.askIfDue(activity)")
        val enjoy = s.indexOf("EnjoyPrompt.maybeShow(it, com.kreativekoala.sketchly.EnjoyPrompt.PLACEMENT_GALLERY)")
        assertTrue(review in 0 until enjoy)
    }

    @Test fun noAppSideEligibilityOverride() {
        val init = src("SketchlyApplication.kt") + src("EnjoyPrompt.kt")
        for (k in listOf("minSuccesses", "minDistinctDays", "totalSuccesses")) assertFalse(k, init.contains("$k ="))
    }
}
