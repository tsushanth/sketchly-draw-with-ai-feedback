package com.kreativekoala.sketchly.feedback

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.kreativekoala.ratingkit.RatingEvent
import com.kreativekoala.sketchly.BuildConfig
import com.kreativekoala.usersignal.CounterEvent
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.LifecycleEvent
import com.kreativekoala.usersignal.Payload
import com.kreativekoala.usersignal.Transports
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Play review card and "Enjoying Sketchly?" events as id-free daily counters, so we can see whether the card is ever reached
 * (same pattern as GymLog #61). Same server and key as [ExitFeedback] (Supabase app_lifecycle.prompt_counters, app "sketchly"):
 * each event adds 1 to a (day, family "pulse", trigger, event) row. No install id, no version, no text. Debug builds and Test
 * Lab robots send nothing. RatingKit events are still written to the phone's log (adb logcat -s ReviewAsk).
 *
 * Fire and forget: a counter that cannot be sent (offline) is lost. These are rare events and the counts are a floor.
 */
object RatingCounters {
    private const val LOG_TAG = "ReviewAsk"

    /** (trigger, event) for a RatingKit event, or null when it is not counted. Triggers sit under family "pulse". */
    fun forRating(event: RatingEvent): Pair<String, LifecycleEvent>? = when (event) {
        is RatingEvent.AskAttempted -> "rating_ask" to LifecycleEvent.SHOWN
        is RatingEvent.FlowResult -> "rating_card" to if (event.likelyShown) LifecycleEvent.SHOWN else LifecycleEvent.IGNORED
        is RatingEvent.FlowRequestFailed -> "rating_request_failed" to LifecycleEvent.SHOWN
        // A success the card could follow, and why it was held back (too early, recent error, other prompt this session, ...),
        // so a card that is never asked can be explained (coverage gap 2026-12-25). Reason names only, nothing about the person.
        is RatingEvent.MomentRecorded -> (if (event.source == RatingEvent.Source.TRACK_PURCHASE) "rating_purchase" else "rating_moment") to LifecycleEvent.SHOWN
        is RatingEvent.Blocked -> "rating_blocked_" + event.reason.name.lowercase(java.util.Locale.US) to LifecycleEvent.IGNORED
        is RatingEvent.Eligible -> null
    }

    /** (trigger, event) for a RatingKit-Android :enjoy event, or null when it is not counted. [params] carries `step` for enjoy_abandoned. */
    fun forEnjoy(name: String, params: Map<String, String> = emptyMap()): Pair<String, LifecycleEvent>? = when (name) {
        "enjoy_prompt_shown" -> "enjoy" to LifecycleEvent.SHOWN
        "enjoy_yes" -> "enjoy_yes" to LifecycleEvent.ANSWERED
        "enjoy_no" -> "enjoy_no" to LifecycleEvent.ANSWERED
        "enjoy_dismissed" -> "enjoy" to LifecycleEvent.DISMISSED
        "enjoy_skip" -> "enjoy_feedback" to LifecycleEvent.DISMISSED
        "enjoy_feedback_sent" -> "enjoy_feedback_sent" to LifecycleEvent.ANSWERED
        "enjoy_email_opened" -> "enjoy_email_opened" to LifecycleEvent.ANSWERED
        "enjoy_abandoned" -> (if (params["step"] == "feedback") "enjoy_feedback" else "enjoy") to LifecycleEvent.IGNORED
        else -> null
    }

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "rating-counters").apply { isDaemon = true } }
    @Volatile private var enabled = false
    /** Why this install looks like a store robot or a non-Play install (RobotDevice), or null. Robots are tagged, not dropped. */
    @Volatile private var robot: String? = null

    fun isTestLab(context: Context): Boolean = try {
        Settings.System.getString(context.contentResolver, "firebase.test.lab") == "true"
    } catch (_: Throwable) { false }

    /** Call once from Application.onCreate, before RatingKit.init (ReviewAsk.init). */
    fun init(context: Context) {
        robot = com.kreativekoala.ratingkit.RobotDevice.reason(context)
        enabled = !BuildConfig.DEBUG && Build.VERSION.SDK_INT >= 26 && BuildConfig.EXIT_FEEDBACK_KEY.isNotBlank()
        com.kreativekoala.ratingkit.RatingKit.setEventListener { e ->
            Log.i(LOG_TAG, "${e.analyticsName} ${e.analyticsParams}")
            forRating(e)?.let { send(it) }
        }
        com.kreativekoala.enjoy.Enjoy.setEventListener { name, params -> forEnjoy(name, params)?.let { send(it) } }
    }

    /** Any other id-free counter on the same path (notification events, notify/DailySketch.kt NotifEvents). */
    fun count(counter: Pair<String, LifecycleEvent>) = send(counter)

    private fun send(counter: Pair<String, LifecycleEvent>) {
        if (!enabled) return
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val payload = Payload.CounterPayload(CounterEvent(ExitFeedback.APP_ID, day, FormFamily.PULSE, com.kreativekoala.ratingkit.RobotDevice.tagTrigger(counter.first, robot), counter.second))
        try {
            io.execute {
                try { Transports.create(ExitFeedback.BASE_URL, BuildConfig.EXIT_FEEDBACK_KEY).send(payload) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {
        }
    }
}
