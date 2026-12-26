package com.kreativekoala.sketchly.feedback

import android.content.Context
import android.os.Build
import com.kreativekoala.sketchly.BuildConfig
import com.kreativekoala.usersignal.CounterEvent
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.LifecycleEvent
import com.kreativekoala.usersignal.Payload
import com.kreativekoala.usersignal.TransportResult
import com.kreativekoala.usersignal.Transports
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Which features get used? Id-free daily feature counters (owner Yes 2026-12-26, "start the missing feature events").
 *
 * Each step name (see [Steps]) is sent at most once per install per UTC day as the counter `step.<name>`, so a day's count
 * is the number of installs that used that feature that day. Same endpoint, key and body as [Activation] and [RatingCounters]
 * (Supabase app_lifecycle.prompt_counters, family pulse, event shown) with the WireExtras device facts for robot filtering;
 * robots and non-Play installs are tagged ".robot" on the trigger. No install id, no content, no file names, no free text:
 * only the fixed step names below. Debug builds send nothing. A send that fails for a network reason is retried later the
 * same day (next use or next app start); a day that has passed is dropped, never sent under the wrong day.
 */
object FeatureEvents {
    const val PREFIX = "step."
    private const val PREFS = "feature_step_counters"
    private const val PENDING = "pending:"

    /** The fixed step names this app sends. Nothing else is accepted. */
    object Steps {
        const val DRAWING_STARTED = "drawing_started"
        const val DRAWING_SAVED = "drawing_saved"
        const val AI_FEEDBACK_SHOWN = "ai_feedback_shown"
        const val FEEDBACK_LIMIT = "feedback_limit"
        const val GALLERY_OPENED = "gallery_opened"
        const val PAYWALL_OPENED = "paywall_opened"
        val ALL = setOf(DRAWING_STARTED, DRAWING_SAVED, AI_FEEDBACK_SHOWN, FEEDBACK_LIMIT, GALLERY_OPENED, PAYWALL_OPENED)
    }

    /** Pure once-per-day logic (unit tested). [send] returns true when the item is done (sent or refused for good). */
    class Tracker(
        private val store: Activation.Store,
        private val allowed: Set<String>,
        private val today: () -> String,
        private val send: (String) -> Boolean,
    ) {
        fun step(name: String) {
            if (name !in allowed) return
            val day = today()
            if (store.get(name) == day) return
            if (send(PREFIX + name)) {
                store.put(name, day)
                store.put(PENDING + name, "")
            } else {
                store.put(PENDING + name, day)
            }
        }

        /** Re-sends today's steps whose send failed; older ones are dropped. */
        fun flush() {
            val day = today()
            for (name in allowed) {
                val p = store.get(PENDING + name)
                if (p.isNullOrEmpty()) continue
                if (p != day) { store.put(PENDING + name, ""); continue }
                step(name)
            }
        }
    }

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "feature-step-counters").apply { isDaemon = true } }
    @Volatile private var tracker: Tracker? = null

    /** Call once from app start. Never throws, never blocks. */
    fun init(context: Context) {
        try {
            if (BuildConfig.DEBUG || Build.VERSION.SDK_INT < 26 || BuildConfig.EXIT_FEEDBACK_KEY.isBlank()) return
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val store = object : Activation.Store {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
            }
            val robot = com.kreativekoala.ratingkit.RobotDevice.reason(app)
            val t = Tracker(store, Steps.ALL, ::utcDay) { trigger -> deliver(com.kreativekoala.ratingkit.RobotDevice.tagTrigger(trigger, robot)) }
            tracker = t
            io.execute { try { t.flush() } catch (_: Throwable) {} }
        } catch (_: Throwable) {
        }
    }

    /** A feature was used. Safe from any thread; never throws. */
    fun step(name: String) {
        val t = tracker ?: return
        try { io.execute { try { t.step(name) } catch (_: Throwable) {} } } catch (_: Throwable) {}
    }

    private fun utcDay(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    private fun deliver(trigger: String): Boolean {
        val payload = Payload.CounterPayload(CounterEvent(ExitFeedback.APP_ID, utcDay(), FormFamily.PULSE, trigger, LifecycleEvent.SHOWN))
        return when (Transports.create(ExitFeedback.BASE_URL, BuildConfig.EXIT_FEEDBACK_KEY).send(payload)) {
            is TransportResult.Retry -> false
            else -> true
        }
    }
}
