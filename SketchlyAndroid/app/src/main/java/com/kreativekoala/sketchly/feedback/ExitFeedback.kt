package com.kreativekoala.sketchly.feedback

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.kreativekoala.sketchly.BuildConfig
import com.kreativekoala.ratingkit.RatingKit
import com.kreativekoala.usersignal.AndroidSignalStores
import com.kreativekoala.usersignal.BusyReason
import com.kreativekoala.usersignal.DenyReason
import com.kreativekoala.usersignal.DeviceInfo
import com.kreativekoala.usersignal.FieldMode
import com.kreativekoala.usersignal.FormConfig
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.HostState
import com.kreativekoala.usersignal.Localized
import com.kreativekoala.usersignal.Option
import com.kreativekoala.usersignal.Origin
import com.kreativekoala.usersignal.PromptContext
import com.kreativekoala.usersignal.PromptHandle
import com.kreativekoala.usersignal.PromptResult
import com.kreativekoala.usersignal.Question
import com.kreativekoala.usersignal.QuestionType
import com.kreativekoala.usersignal.SignalConfig
import com.kreativekoala.usersignal.SignalEngine
import com.kreativekoala.usersignal.SignalStores
import com.kreativekoala.usersignal.Signals
import com.kreativekoala.usersignal.Transport
import com.kreativekoala.usersignal.Transports
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Check-in questions (UserSignalKit, same pattern as TaskMaster / GymLog).
 *
 * - "What kept you away?" on the first open after [RETURN_AFTER_DAYS] days or more away.
 * - "What is not working for you?" from the "Send feedback" row, where the app has one.
 *
 * The automatic question is shown at most once (maxShows = 1), always dismissible, and "Don't ask again" stops it. It is held
 * back while the app reports itself busy ([busy]) and in any session where the Play review card or the "Enjoying Sketchly?"
 * question was already asked; once it shows, the review card and the Enjoying question stay away for the rest of the session
 * (RatingKit.noteOtherPromptShown). No note field: chips only.
 *
 * Answers go to Supabase (project ScribeAI, app_lifecycle.feedback, app id "sketchly", own key in Keychain
 * LIFECYCLE_KEY_*, account app-lifecycle; a blank key sends nothing). Nothing identifies the person: no install id
 * (sendSigId = false), no context keys, no app content. Only the trigger, the chosen option id, app version (+debug for
 * debug builds), Android SDK, language and a coarse days-since-install bucket.
 */
object ExitFeedback {
    const val APP_ID = "sketchly"
    const val TRIGGER_SETTINGS = "settings_feedback"
    const val TRIGGER_RETURN = "return_after_inactivity"
    const val RETURN_AFTER_DAYS = 14L
    const val BASE_URL = "https://shufmkocfnjnlwshqrue.supabase.co/functions/v1/lifecycle"

    private const val PREFS = "exit_feedback"
    private const val KEY_LAST_OPEN = "last_open_ms"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    /** The kit keeps automatic questions quiet for the first 20 s of a session; ask just after that. */
    private const val RETURN_DELAY_MS = 25_000L

    private val NOTE_MODE = FieldMode.OFF

    private fun chips(id: String, prompt: String, options: List<Pair<String, String>>) = Question(
        id = id, type = QuestionType.CHIPS, prompt = Localized.en(prompt),
        options = options.map { (oid, label) -> Option(oid, Localized.en(label)) },
    )

    val NOT_WORKING_REASONS: List<Pair<String, String>> = listOf(
        "broken" to "Something does not work",
        "feedback_quality" to "The drawing feedback",
        "drawing_tools" to "Drawing tools",
        "missing_feature" to "Something is missing",
        "price" to "Price or limits",
        "other" to "Something else",
    )

    val AWAY_REASONS: List<Pair<String, String>> = listOf(
        "was_broken" to "It was not working well", "forgot" to "I forgot about it",
        "other_app" to "I used another app", "busy" to "Just busy", "not_needed" to "I did not need it",
    )

    fun config(): SignalConfig = SignalConfig(
        app = APP_ID,
        forms = listOf(
            FormConfig(
                id = "exit_settings", family = FormFamily.EXIT, triggers = setOf(TRIGGER_SETTINGS),
                questions = listOf(chips("not_working", "What is not working for you?", NOT_WORKING_REASONS)),
                maxShows = 3, note = NOTE_MODE,
            ),
            FormConfig(
                id = "return_after_gap", family = FormFamily.RETURN, triggers = setOf(TRIGGER_RETURN),
                questions = listOf(chips("kept_away", "Welcome back. What kept you away?", AWAY_REASONS)),
                maxShows = 1, note = NOTE_MODE,
            ),
        ),
        ctxKeys = emptyList(),
        sendSigId = false,
    )

    private val _pending = MutableStateFlow<PromptHandle?>(null)
    val pending: StateFlow<PromptHandle?> = _pending.asStateFlow()

    /** Set by the app: true while it is in the middle of something. Holds back the automatic question. */
    @Volatile var busy: () -> Boolean = { false }

    @Volatile private var signals: Signals? = null
    @Volatile private var returnDue = false
    @Volatile private var visible = false
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Another portfolio prompt (Play review card, Enjoying question, WhatsNew card) already came up in this process. */
    private fun otherPromptThisSession(): Boolean = try {
        RatingKit.askedThisSession() || RatingKit.otherPromptShownThisSession()
    } catch (_: Throwable) {
        false
    }

    /** For tests: build the engine over any stores and transport. */
    fun create(stores: SignalStores, transport: Transport, device: DeviceInfo = DeviceInfo()): Signals =
        SignalEngine(
            config = config(), stores = stores, transport = transport, device = device,
            host = HostState { if (busy() || otherPromptThisSession()) setOf(BusyReason.RECORDING) else emptySet() },
        )

    /** "1.2.3" in release, "1.2.3+debug" in debug builds, so test answers are easy to tell apart (and delete). */
    fun versionLabel(versionName: String, debug: Boolean): String = if (debug) "$versionName+debug" else versionName

    /** Whole days between two opens, or null when there was no earlier open. */
    fun daysAway(lastOpenMs: Long, nowMs: Long): Long? =
        if (lastOpenMs <= 0L || nowMs < lastOpenMs) null else (nowMs - lastOpenMs) / DAY_MS

    private fun engine(context: Context): Signals? {
        signals?.let { return it }
        // UserSignalKit needs Android 8 (java.time); on older phones the questions are simply off.
        if (Build.VERSION.SDK_INT < 26) return null
        return synchronized(this) {
            signals ?: try {
                create(
                    stores = AndroidSignalStores.create(context.applicationContext, "exit_feedback_signals"),
                    transport = Transports.create(BASE_URL, BuildConfig.EXIT_FEEDBACK_KEY),
                    device = DeviceInfo(
                        appVersion = versionLabel(BuildConfig.VERSION_NAME, BuildConfig.DEBUG),
                        osSdk = Build.VERSION.SDK_INT,
                        locale = java.util.Locale.getDefault().toLanguageTag(),
                    ),
                ).also { signals = it }
            } catch (_: Throwable) {
                null
            }
        }
    }

    /** Call from the main Activity's onCreate when savedInstanceState == null (a fresh launch, not a rotation). */
    fun onColdStart(context: Context) {
        val e = engine(context) ?: return
        try { e.onSessionStart() } catch (_: Throwable) {}
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val away = daysAway(prefs.getLong(KEY_LAST_OPEN, 0L), now)
        prefs.edit().putLong(KEY_LAST_OPEN, now).apply()
        returnDue = away != null && away >= RETURN_AFTER_DAYS
        flushAsync()
        if (returnDue) main.postDelayed({ tryReturn() }, RETURN_DELAY_MS)
    }

    /** Call from the main Activity's onResume / onPause. Nothing is ever raised while the app is in the background. */
    fun onVisible(context: Context, isVisible: Boolean) {
        visible = isVisible
        if (!isVisible) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_OPEN, System.currentTimeMillis()).apply()
            return
        }
        if (returnDue) tryReturn()
    }

    /** The user tapped "Send feedback". */
    /** False when no question could be shown (the caller then tells the person instead of doing nothing). */
    fun onSettingsFeedback(context: Context): Boolean {
        engine(context)
        return request(TRIGGER_SETTINGS, FormFamily.EXIT, Origin.USER_REQUESTED) is PromptResult.Granted
    }

    fun finished(handle: PromptHandle) {
        if (_pending.value === handle) _pending.value = null
        flushAsync()
    }

    private fun tryReturn() {
        if (!returnDue || !visible) return
        when (val r = request(TRIGGER_RETURN, FormFamily.RETURN, Origin.AUTOMATIC)) {
            is PromptResult.Granted -> returnDue = false
            is PromptResult.Denied -> if (r.reason !in TRANSIENT) returnDue = false
            null -> returnDue = false
        }
    }

    private val TRANSIENT = setOf(
        DenyReason.SESSION_QUIET, DenyReason.NAVIGATION_QUIET, DenyReason.PERMISSION_QUIET,
        DenyReason.HOST_BUSY, DenyReason.PROMPT_ACTIVE,
    )

    private fun request(trigger: String, family: FormFamily, origin: Origin): PromptResult? {
        val e = signals ?: return null
        val r = try { e.requestPrompt(trigger, origin, family, PromptContext()) } catch (_: Throwable) { return null }
        if (r is PromptResult.Granted) {
            _pending.value?.ignore()
            _pending.value = r.handle
            // One prompt per session: the review card and the Enjoying question wait for the next cold start.
            try { RatingKit.noteOtherPromptShown() } catch (_: Throwable) {}
        }
        return r
    }

    private fun flushAsync() {
        val e = signals ?: return
        Thread { try { e.flush() } catch (_: Throwable) {} }.apply { isDaemon = true }.start()
    }

}
