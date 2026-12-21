package com.kreativekoala.sketchly

import android.app.Activity
import android.content.Context
import android.util.Log
import com.kreativekoala.ratingkit.RatingKit
import com.kreativekoala.ratingkit.RatingPolicy

/**
 * When the app asks for a Play review (RatingKit-Android, Google's in-app review card): only after feedback was shown for a drawing.
 * The success is counted the moment it happens ([recordSuccess], RatingKit's recordSuccess); the ask itself ([askIfDue], RatingKit's
 * askIfPending) happens about 1.5 s after the feedback (after it has been read for a few seconds) is on screen, and if that ask is lost, on the next visit within RatingKit's 48 hours.
 *
 * Schedule: 2 successes and at least 1 day since the first open (never on the first day), then the library's gaps (60, then 120 days),
 * 3 lifetime asks, the 2 hour quiet period after an error, and Google's own quota.
 *
 * No question of our own comes before Google's card, and the "Enjoying Sketchly?" answer plays no part in it (Play policy: no review
 * gating); RatingKit keeps the card and that question out of the same session.
 */
object ReviewAsk {
    val CONFIG = RatingPolicy.Config(minMoments = 2, minDaysSinceFirstOpen = 1)

    /** How long the screen must be in front before the ask. */
    const val SETTLE_MILLIS = 1_500L

    private const val TAG = "ReviewAsk"

    fun init(context: Context) {
        // Events go to the phone's log only (adb logcat -s ReviewAsk). Google never tells the app whether its card was shown.
        RatingKit.setEventListener { e -> Log.i(TAG, "${e.analyticsName} ${e.analyticsParams}") }
        try { RatingKit.init(context, appId = "sketchly", config = CONFIG) } catch (_: Throwable) {}
    }

    /** A cold start of the main screen: records the first open (for the day gate). Never asks. */
    fun onAppOpen(activity: Activity) = try { RatingKit.trackAppOpen(activity) } catch (_: Throwable) {}

    /** A real success. Counts it and remembers it for the next [askIfDue]. Never shows anything. */
    fun recordSuccess(context: Context) = try { RatingKit.recordSuccess(context) } catch (_: Throwable) {}

    /** Something visibly failed: no ask for the next 2 hours. */
    fun reportError() = try { RatingKit.reportError() } catch (_: Throwable) {}

    /** The calm screen has been in front for [SETTLE_MILLIS]. Does nothing unless a success is waiting and the policy allows an ask. */
    fun askIfDue(activity: Activity?) = try { RatingKit.askIfPending(activity) } catch (_: Throwable) {}
}
