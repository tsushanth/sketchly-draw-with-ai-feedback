package com.kreativekoala.sketchly.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kreativekoala.sketchly.MainActivity
import com.kreativekoala.sketchly.R
import com.kreativekoala.sketchly.feedback.RatingCounters
import com.kreativekoala.usersignal.LifecycleEvent
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executors

// --- Daily sketch idea --- ONE local notification a day, opt-in (offer card after the first AI feedback, or the switch in the
// gallery's menu). No server, no account, no push token. One-shot windowed alarm (setWindow, [DailySketchPolicy.WINDOW_MS]),
// re-armed after each run: no SCHEDULE_EXACT_ALARM, and unlike setInexactRepeating(INTERVAL_DAY), whose delivery window is
// 18 hours (seen on a Pixel 9), it arrives within minutes of the chosen time. Skipped when the person
// already saved a drawing today, and paused by itself after [DailySketchPolicy.MAX_UNOPENED] notices in a row that were never
// followed by an app open, so it can never turn into spam. Same pattern as RiddleVerse DailyReminder.

/** Pure rules, JVM-testable. */
object DailySketchPolicy {
    const val DEFAULT_HOUR = 18
    const val DEFAULT_MINUTE = 0
    /** After this many notices in a row with no app open in between, stop until the person opens the app again. */
    const val MAX_UNOPENED = 3
    /** The offer card shows on at most this many feedback screens if it is never answered. */
    const val MAX_OFFER_SHOWS = 3
    /** How late the alarm may arrive after the chosen time (Android's minimum window is 10 minutes). */
    const val WINDOW_MS = 15L * 60 * 1000

    fun shouldPost(enabled: Boolean, notificationsAllowed: Boolean, drewToday: Boolean, unopenedCount: Int): Boolean =
        enabled && notificationsAllowed && !drewToday && unopenedCount < MAX_UNOPENED

    fun shouldOffer(enabled: Boolean, offerAnswered: Boolean, offerShows: Int): Boolean =
        !enabled && !offerAnswered && offerShows < MAX_OFFER_SHOWS

    /** Next occurrence of [hour]:[minute] local time strictly after [nowMs]. */
    fun nextTriggerAt(nowMs: Long, hour: Int, minute: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23)); set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMs) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    /** True when [thenMs] falls on the same local calendar day as [nowMs]. 0 = never. */
    fun sameDay(thenMs: Long, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        if (thenMs <= 0L) return false
        val a = Calendar.getInstance(zone).apply { timeInMillis = thenMs }
        val b = Calendar.getInstance(zone).apply { timeInMillis = nowMs }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }
}

/**
 * Notification events as id-free daily counters through the app's existing pipeline ([RatingCounters], Supabase
 * app_lifecycle.prompt_counters, family "pulse"). Names and short labels only, never content. A counter row has a trigger and
 * an event, so the event's parameters are part of the trigger name:
 * notif_shown {kind} -> notif_shown_<kind>; notif_opened {kind} -> notif_opened_<kind>;
 * notif_permission {result, source} -> notif_permission_<result>_<source>; notif_setting {enabled} -> notif_setting_on|off;
 * offer card -> notif_offer (shown / answered yes / dismissed = not now).
 */
object NotifEvents {
    const val KIND_DAILY_SKETCH = "daily_sketch"
    const val SOURCE_OFFER = "offer"
    const val SOURCE_SETTINGS = "settings"

    fun shownCounter(kind: String) = "notif_shown_$kind" to LifecycleEvent.SHOWN
    fun openedCounter(kind: String) = "notif_opened_$kind" to LifecycleEvent.ANSWERED
    fun permissionCounter(granted: Boolean, source: String) =
        "notif_permission_${if (granted) "granted" else "denied"}_$source" to LifecycleEvent.ANSWERED
    fun settingCounter(enabled: Boolean) = "notif_setting_${if (enabled) "on" else "off"}" to LifecycleEvent.ANSWERED
    fun offerCounter(event: LifecycleEvent) = "notif_offer" to event

    fun shown(kind: String) = RatingCounters.count(shownCounter(kind))
    fun opened(kind: String) = RatingCounters.count(openedCounter(kind))
    fun permission(granted: Boolean, source: String) = RatingCounters.count(permissionCounter(granted, source))
    fun setting(enabled: Boolean) = RatingCounters.count(settingCounter(enabled))
    fun offer(event: LifecycleEvent) = RatingCounters.count(offerCounter(event))
}

object DailySketch {
    private const val TAG = "DailySketch"
    private const val PREFS = "daily_sketch_v1"
    private const val K_ENABLED = "enabled"
    private const val K_HOUR = "hour"
    private const val K_MINUTE = "minute"
    private const val K_UNOPENED = "unopened"
    private const val K_OFFER_SHOWS = "offer_shows"
    private const val K_OFFER_ANSWERED = "offer_answered"
    private const val K_LAST_DREW = "last_drew_ms"
    const val CHANNEL_ID = "daily_sketch"
    const val EXTRA_KIND = "sketchly_notif_kind"
    private const val NOTIF_ID = 8101
    private const val REQ_ALARM = 8102
    private const val REQ_OPEN = 8103

    private fun prefs(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(c: Context) = prefs(c).getBoolean(K_ENABLED, false)
    fun hour(c: Context) = prefs(c).getInt(K_HOUR, DailySketchPolicy.DEFAULT_HOUR)
    fun minute(c: Context) = prefs(c).getInt(K_MINUTE, DailySketchPolicy.DEFAULT_MINUTE)
    fun unopenedCount(c: Context) = prefs(c).getInt(K_UNOPENED, 0)

    /** The reminder time in the phone's own 12/24 h format, e.g. "6:00 PM". */
    fun timeLabel(c: Context): String {
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour(c)); set(Calendar.MINUTE, minute(c)) }
        return android.text.format.DateFormat.getTimeFormat(c).format(cal.time)
    }

    fun shouldOffer(c: Context): Boolean =
        DailySketchPolicy.shouldOffer(isEnabled(c), prefs(c).getBoolean(K_OFFER_ANSWERED, false), prefs(c).getInt(K_OFFER_SHOWS, 0))

    fun recordOfferShown(c: Context) {
        prefs(c).edit().putInt(K_OFFER_SHOWS, prefs(c).getInt(K_OFFER_SHOWS, 0) + 1).apply()
        NotifEvents.offer(LifecycleEvent.SHOWN)
    }

    fun markOfferAnswered(c: Context) = prefs(c).edit().putBoolean(K_OFFER_ANSWERED, true).apply()

    /** A drawing was saved: no notice for the rest of today. */
    fun recordDrew(c: Context) = prefs(c).edit().putLong(K_LAST_DREW, System.currentTimeMillis()).apply()

    fun notificationsAllowed(c: Context): Boolean = NotificationManagerCompat.from(c).areNotificationsEnabled()

    fun needsRuntimePermission(c: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Turns the daily notice on or off. [log] = false when the change is not the person's own switch tap. */
    fun setEnabled(c: Context, enabled: Boolean, log: Boolean = true) {
        val was = isEnabled(c)
        prefs(c).edit().putBoolean(K_ENABLED, enabled).putInt(K_UNOPENED, 0).apply()
        if (enabled) schedule(c) else cancel(c)
        syncBootReceiver(c, enabled)
        if (log && was != enabled) NotifEvents.setting(enabled)
    }

    fun setTime(c: Context, hour: Int, minute: Int) {
        prefs(c).edit().putInt(K_HOUR, hour.coerceIn(0, 23)).putInt(K_MINUTE, minute.coerceIn(0, 59)).apply()
        if (isEnabled(c)) schedule(c)
    }

    /** The app came to the front: the person is not ignoring the notices. */
    fun onAppOpened(c: Context) {
        val p = prefs(c)
        if (p.getInt(K_UNOPENED, 0) != 0) p.edit().putInt(K_UNOPENED, 0).apply()
    }

    /**
     * Idempotent: replaces any existing alarm with the next occurrence of the chosen time. Call on app start, boot, update,
     * time zone change and after each run. Phone-test builds only (-PdailySketchTestSeconds=N, never for an upload): N seconds
     * from now instead.
     */
    fun schedule(c: Context) {
        if (!isEnabled(c)) return
        val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        val test = com.kreativekoala.sketchly.BuildConfig.DAILY_SKETCH_TEST_SECONDS
        val at = if (test > 0) now + test * 1000L else DailySketchPolicy.nextTriggerAt(now, hour(c), minute(c))
        am.setWindow(AlarmManager.RTC_WAKEUP, at, DailySketchPolicy.WINDOW_MS, alarmIntent(c))
    }

    fun cancel(c: Context) {
        (c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(alarmIntent(c))
        NotificationManagerCompat.from(c).cancel(NOTIF_ID)
    }

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c.applicationContext, REQ_ALARM,
        Intent(c.applicationContext, DailySketchReceiver::class.java).setAction(DailySketchReceiver.ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The boot receiver only matters while the notice is on; disabled otherwise so a reboot never cold-starts the app. */
    private fun syncBootReceiver(c: Context, enabled: Boolean) {
        try {
            val cn = ComponentName(c.applicationContext, DailySketchBootReceiver::class.java)
            val want = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val pm = c.packageManager
            if (pm.getComponentEnabledSetting(cn) != want) pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP)
        } catch (t: Throwable) {
            Log.w(TAG, "boot receiver sync failed: ${t.javaClass.simpleName}")
        }
    }

    private fun shouldPost(c: Context): Boolean = DailySketchPolicy.shouldPost(
        enabled = isEnabled(c),
        notificationsAllowed = notificationsAllowed(c) && !needsRuntimePermission(c),
        drewToday = DailySketchPolicy.sameDay(prefs(c).getLong(K_LAST_DREW, 0L), System.currentTimeMillis()),
        unopenedCount = unopenedCount(c),
    )

    /** Runs on the alarm. Posts at most one notification and never throws. */
    fun fire(c: Context) {
        try {
            val allowed = shouldPost(c)
            Log.i(TAG, "fire allowed=$allowed enabled=${isEnabled(c)} unopened=${unopenedCount(c)}")
            if (!allowed) return
            ensureChannel(c)
            val open = PendingIntent.getActivity(
                c, REQ_OPEN,
                Intent(c, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra(EXTRA_KIND, NotifEvents.KIND_DAILY_SKETCH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(c, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(c.getString(R.string.notif_daily_title))
                .setContentText(c.getString(R.string.notif_daily_body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()
            @Suppress("MissingPermission") // checked in shouldPost
            NotificationManagerCompat.from(c).notify(NOTIF_ID, n)
            prefs(c).edit().putInt(K_UNOPENED, unopenedCount(c) + 1).apply()
            NotifEvents.shown(NotifEvents.KIND_DAILY_SKETCH)
        } catch (t: Throwable) {
            Log.w(TAG, "fire failed: ${t.javaClass.simpleName}")
        }
    }

    /**
     * Call once from MainActivity.onCreate (fresh start only). True when this launch came from a tap on the notice; logs
     * notif_opened and clears the extra so a later recreate does not count it again.
     */
    fun openedFrom(intent: Intent?): Boolean {
        val kind = intent?.getStringExtra(EXTRA_KIND) ?: return false
        intent.removeExtra(EXTRA_KIND)
        if (kind != NotifEvents.KIND_DAILY_SKETCH) return false
        NotifEvents.opened(kind)
        return true
    }

    private fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, c.getString(R.string.notif_daily_setting), NotificationManager.IMPORTANCE_DEFAULT))
    }

    internal val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "daily-sketch").apply { isDaemon = true } }
}

/** Runs [work] off the main thread for a receiver (the alarm often cold-starts the process). Always finishes the result. */
private fun BroadcastReceiver.runAsync(work: () -> Unit) {
    val result = goAsync()
    try {
        DailySketch.executor.execute {
            try { work() } catch (_: Throwable) {} finally { result.finish() }
        }
    } catch (_: Throwable) {
        result.finish()
    }
}

class DailySketchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        val app = context.applicationContext
        // One-shot alarm: post (if due), then arm tomorrow's.
        runAsync { DailySketch.fire(app); DailySketch.schedule(app) }
    }
    companion object { const val ACTION = "com.kreativekoala.sketchly.DAILY_SKETCH" }
}

/** Alarms do not survive a reboot, an app update or a time zone change. Enabled only while the notice is on. */
class DailySketchBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED -> {
                val app = context.applicationContext
                runAsync { DailySketch.schedule(app) }
            }
        }
    }
}
