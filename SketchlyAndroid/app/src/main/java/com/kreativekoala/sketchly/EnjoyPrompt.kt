package com.kreativekoala.sketchly

import android.app.Activity
import android.content.Context
import com.kreativekoala.enjoy.Enjoy

/**
 * App glue for "Enjoying Sketchly?" (RatingKit-Android `:enjoy`). The module owns eligibility, with no app-side override:
 * offered after any completed action from the first one, only in a session where a success was recorded, at most once per
 * session; after Yes it waits 14 days, after No 3 days, after a dismissal until the next session. It stays away in a
 * session where the review card was requested or the WhatsNew card showed.
 *
 * A success is AI feedback shown for a drawing. Offered only at calm moments: the feedback screen once the feedback has been
 * on screen for a few seconds ([PLACEMENT_AFTER_FEEDBACK]), and the gallery ([PLACEMENT_GALLERY]) when the person returns to
 * it after feedback in the same session (the library needs a success this session, so a cold-start gallery visit shows nothing). Never on the canvas while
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

    fun recordFeedbackShown(context: Context) = Enjoy.recordSuccess(context, "ai_feedback_shown")

    fun maybeShow(activity: Activity, placement: String): Boolean = Enjoy.maybeShow(activity, placement)
}
