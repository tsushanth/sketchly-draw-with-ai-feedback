package com.kreativekoala.sketchly.feedback

import com.kreativekoala.enjoy.EmailSink
import com.kreativekoala.enjoy.Feedback
import com.kreativekoala.enjoy.FeedbackSink
import com.kreativekoala.enjoy.HttpSink

/**
 * Where "Enjoying Sketchly?" answers go (row 24 feedback coverage, owner approved 2026-12-27).
 *
 * Every answer also goes to our feedback endpoint (kreativekoala.llc/api/feedback, the same [HttpSink] every other app uses):
 * Yes or No, where the card was shown, the random per-card prompt id, the No reasons picked from the fixed list, the last
 * finished action and a recent error code, with the device facts the kit adds. Typed text is NEVER sent there: [serverCopy]
 * drops it. The email step is unchanged: the full answer, typed text included, still goes to [email], which opens the mail app
 * addressed to support only when there are reasons or text, exactly as before. No new screen and no new text.
 */
class ReasonsSink(
    private val email: FeedbackSink,
    private val server: FeedbackSink = HttpSink(),
    /**
     * What the person just did ([Trail] via SessionTrail.snapshot()). This sink is not one the kit adds `ctx` to itself (only
     * its own HttpSink is), so the server copy takes it from here when the kit did not already attach one.
     */
    private val trail: () -> Map<String, String> = { emptyMap() },
) : FeedbackSink {
    constructor(supportEmail: String, trail: () -> Map<String, String> = { emptyMap() }) : this(EmailSink(supportEmail), HttpSink(), trail)

    override fun send(feedback: Feedback) {
        try { server.send(serverCopy(feedback, trail)) } catch (_: Throwable) { }
        try { email.send(feedback) } catch (_: Throwable) { }
    }

    companion object {
        /** What the server gets: the answer without any typed text. */
        fun serverCopy(feedback: Feedback, trail: () -> Map<String, String> = { emptyMap() }): Feedback {
            val ctx = feedback.context.ifEmpty { try { trail() } catch (_: Throwable) { emptyMap() } }
            return feedback.copy(text = null, context = ctx)
        }
    }
}
