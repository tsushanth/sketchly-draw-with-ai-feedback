package com.kreativekoala.sketchly

import android.app.Activity
import android.content.Context
import com.kreativekoala.enjoy.Enjoy

/**
 * App glue for "Enjoying Sketchly?" (RatingKit-Android `:enjoy`). The module owns eligibility, with no app-side override:
 * offered after any completed action from the first one, only in a session where a success was recorded, at most once per
 * session; after Yes it waits 3 days, after No 3 days, after a dismissal until the next session. It stays away in a
 * session where the review card was requested or the WhatsNew card showed.
 *
 * A success is AI feedback shown for a drawing. Offered only at calm moments: the feedback screen once the feedback has been
 * on screen for a few seconds ([PLACEMENT_AFTER_FEEDBACK]), and the gallery ([PLACEMENT_GALLERY]) when the person returns to
 * it after feedback in the same session (the library needs a success this session, so a cold-start gallery visit shows nothing). Never on the canvas while
 * drawing, never on the paywall or while feedback is loading.
 *
 * Sink: [com.kreativekoala.sketchly.feedback.ReasonsSink] (from 1.0.16, row 24 feedback coverage). Yes/No, the No reasons from
 * the fixed list, the last finished action and a recent error code go to kreativekoala.llc/api/feedback; typed text never
 * does. A No with reasons or text still opens the mail app addressed to support, as before.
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

    fun recordFeedbackShown(context: Context) = Enjoy.recordSuccess(context, "ai_feedback_shown")

    fun maybeShow(activity: Activity, placement: String): Boolean = Enjoy.maybeShow(activity, placement)
}
