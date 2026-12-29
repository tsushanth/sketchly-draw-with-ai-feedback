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

        // Failure counters (owner 2026-12-26 "add the failure counts"): a broken feature must look different from an unused one.
        /** Saving the drawing threw (PNG write or database row); the drawing stays on the canvas. */
        const val DRAWING_SAVE_FAIL = "drawing_save_fail"
        /** A drawing tapped in the gallery loaded back onto the canvas. */
        const val GALLERY_DRAWING_OPENED = "gallery_drawing_opened"
        /** A drawing tapped in the gallery could not be loaded (row or image missing). */
        const val GALLERY_DRAWING_OPEN_FAIL = "gallery_drawing_open_fail"
        /** AI feedback ended in the Error state (the model or analysis failed). */
        const val AI_FEEDBACK_FAIL = "ai_feedback_fail"
        /** AI feedback ended in the Error state because the drawing row or image was missing. */
        const val AI_FEEDBACK_FAIL_MISSING = "ai_feedback_fail_missing"
        /** A purchase completed (Play returned OK with a purchased item). */
        const val PURCHASE_OK = "purchase_ok"
        /** Play returned OK but the purchase is still pending. */
        const val PURCHASE_PENDING = "purchase_pending"
        /** The person backed out of Play's purchase sheet. */
        const val PURCHASE_CANCELLED = "purchase_cancelled"
        /** Play said the item is already owned (purchases are reloaded). */
        const val PURCHASE_OWNED = "purchase_owned"
        /** Billing was unreachable (network, service down or disconnected, billing unavailable, plan not loaded). */
        const val PURCHASE_FAIL_NETWORK = "purchase_fail_network"
        /** Any other billing error (developer error, item unavailable, error, feature not supported). */
        const val PURCHASE_FAIL_OTHER = "purchase_fail_other"

        /** In-app update events (RatingKit-Android :update), names only: Play's update dialog or the update card shown/answered,
         *  an update installed, the Play Store page opened instead, the What's new card shown/dismissed. */
        val UPDATE: Set<String> = setOf(
            "update_prompt_shown", "update_accepted", "update_dismissed", "update_installed", "fallback_store_opened",
            "whats_new_shown", "whats_new_dismissed",
        )
        val ALL = setOf(DRAWING_STARTED, DRAWING_SAVED, AI_FEEDBACK_SHOWN, FEEDBACK_LIMIT, GALLERY_OPENED, PAYWALL_OPENED,
            DRAWING_SAVE_FAIL, GALLERY_DRAWING_OPENED, GALLERY_DRAWING_OPEN_FAIL, AI_FEEDBACK_FAIL, AI_FEEDBACK_FAIL_MISSING,
            PURCHASE_OK, PURCHASE_PENDING, PURCHASE_CANCELLED, PURCHASE_OWNED, PURCHASE_FAIL_NETWORK, PURCHASE_FAIL_OTHER) + UPDATE
    }

    /** The step for a Play Billing response code (BillingClient.BillingResponseCode values). [purchased]: an item came back PURCHASED. */
    fun purchaseStep(responseCode: Int, purchased: Boolean = false): String = when (responseCode) {
        0 -> if (purchased) Steps.PURCHASE_OK else Steps.PURCHASE_PENDING // OK
        1 -> Steps.PURCHASE_CANCELLED // USER_CANCELED
        7 -> Steps.PURCHASE_OWNED // ITEM_ALREADY_OWNED
        -1, 2, 3, 12 -> Steps.PURCHASE_FAIL_NETWORK // SERVICE_DISCONNECTED, SERVICE_UNAVAILABLE, BILLING_UNAVAILABLE, NETWORK_ERROR
        else -> Steps.PURCHASE_FAIL_OTHER
    }

    /** Counts [name] for a caught failure, but not for a coroutine cancelled because the screen closed. */
    fun stepFailure(name: String, e: Throwable) {
        if (e is java.util.concurrent.CancellationException) return
        step(name)
    }

    /** Tests only: sees every step passed to [step], even with no tracker (debug/JVM), so a test can check a failure path fires. */
    @Volatile internal var testSink: ((String) -> Unit)? = null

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
        testSink?.let { try { it(name) } catch (_: Throwable) {} }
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
