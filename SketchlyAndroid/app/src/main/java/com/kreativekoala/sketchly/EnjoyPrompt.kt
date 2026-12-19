package com.kreativekoala.sketchly

import android.app.Activity
import android.content.Context
import com.kreativekoala.enjoy.Enjoy

/**
 * App glue for "Enjoying Sketchly?" (RatingKit-Android `:enjoy`). The module owns eligibility (feedback on 3 drawings on 3
 * different days, or 5 in total; once per install; never after an answer or two dismissals) and stays away in a session
 * where the WhatsNew card showed.
 *
 * A success is AI feedback shown for a drawing. Offered only at calm moments: the feedback screen once the feedback has been
 * on screen for a few seconds ([PLACEMENT_AFTER_FEEDBACK]) and the gallery ([PLACEMENT_GALLERY]). Never on the canvas while
 * drawing, never on the paywall or while feedback is loading.
 *
 * Sink: EmailSink. Nothing is sent to a server: Yes and Skip go nowhere, and a typed "What could be better?" note opens the
 * mail app addressed to support, which the person sends themselves. HttpSink (kreativekoala.llc/api/feedback) needs Play
 * Data safety to declare App activity for this app first, which was not confirmed on 2026-12-19.
 */
object EnjoyPrompt {
    const val SUPPORT_EMAIL = "support@kreativekoala.llc"

    const val APP_NAME = "Sketchly"
    const val PLACEMENT_AFTER_FEEDBACK = "after_feedback"
    const val PLACEMENT_GALLERY = "gallery"

    /** Gallery: after the WhatsNew moment. */
    const val SHOW_DELAY_MS = 2000L

    /** Feedback screen: let the person read the feedback first. */
    const val FEEDBACK_READ_DELAY_MS = 4000L

    fun recordFeedbackShown(context: Context) = Enjoy.recordSuccess(context)

    fun maybeShow(activity: Activity, placement: String): Boolean = Enjoy.maybeShow(activity, placement)
}
