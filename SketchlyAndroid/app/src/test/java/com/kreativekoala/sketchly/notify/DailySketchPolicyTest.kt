package com.kreativekoala.sketchly.notify

import com.kreativekoala.usersignal.LifecycleEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class DailySketchPolicyTest {
    private val zone = TimeZone.getTimeZone("America/Los_Angeles")

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0): Long = Calendar.getInstance(zone).apply {
        clear(); set(y, mo - 1, d, h, mi, 0)
    }.timeInMillis

    @Test fun postsOnlyWhenOnAllowedNotDrawnAndNotIgnoredThreeTimes() {
        assertTrue(DailySketchPolicy.shouldPost(enabled = true, notificationsAllowed = true, drewToday = false, unopenedCount = 0))
        assertTrue(DailySketchPolicy.shouldPost(true, true, false, 2))
        assertFalse("switched off", DailySketchPolicy.shouldPost(false, true, false, 0))
        assertFalse("permission missing", DailySketchPolicy.shouldPost(true, false, false, 0))
        assertFalse("already drew today", DailySketchPolicy.shouldPost(true, true, true, 0))
        assertFalse("3 ignored in a row", DailySketchPolicy.shouldPost(true, true, false, 3))
        assertEquals(3, DailySketchPolicy.MAX_UNOPENED)
    }

    @Test fun offerShowsUntilAnsweredAtMostThreeTimesAndNeverWhenOn() {
        assertTrue(DailySketchPolicy.shouldOffer(enabled = false, offerAnswered = false, offerShows = 0))
        assertTrue(DailySketchPolicy.shouldOffer(false, false, 2))
        assertFalse(DailySketchPolicy.shouldOffer(false, false, 3))
        assertFalse(DailySketchPolicy.shouldOffer(false, true, 0))
        assertFalse(DailySketchPolicy.shouldOffer(true, false, 0))
    }

    @Test fun nextTriggerIsTodayAtTheHourOrTomorrow() {
        assertEquals(at(2026, 12, 25, 18), DailySketchPolicy.nextTriggerAt(at(2026, 12, 25, 9), 18, 0, zone))
        assertEquals(at(2026, 12, 26, 18), DailySketchPolicy.nextTriggerAt(at(2026, 12, 25, 18), 18, 0, zone))
        assertEquals(at(2026, 12, 26, 18), DailySketchPolicy.nextTriggerAt(at(2026, 12, 25, 21), 18, 0, zone))
        assertEquals(at(2026, 12, 25, 7, 30), DailySketchPolicy.nextTriggerAt(at(2026, 12, 25, 7, 29), 7, 30, zone))
        assertEquals(at(2027, 1, 1, 18), DailySketchPolicy.nextTriggerAt(at(2026, 12, 31, 20), 18, 0, zone))
    }

    @Test fun alarmWindowIsShortAndNotInexactRepeating() {
        assertEquals(15L * 60 * 1000, DailySketchPolicy.WINDOW_MS)
        val root = listOf(File("src/main/java/com/kreativekoala/sketchly"), File("app/src/main/java/com/kreativekoala/sketchly")).first { it.isDirectory }
        val src = File(root, "notify/DailySketch.kt").readText()
        assertFalse(src.contains("am.setInexactRepeating("))
        assertTrue(src.contains("am.setWindow("))
    }

    @Test fun defaultTimeIsSixPm() {
        assertEquals(18, DailySketchPolicy.DEFAULT_HOUR)
        assertEquals(0, DailySketchPolicy.DEFAULT_MINUTE)
    }

    @Test fun sameDayUsesLocalCalendar() {
        assertTrue(DailySketchPolicy.sameDay(at(2026, 12, 25, 0, 5), at(2026, 12, 25, 23, 59), zone))
        assertFalse(DailySketchPolicy.sameDay(at(2026, 12, 24, 23, 59), at(2026, 12, 25, 0, 1), zone))
        assertFalse("never drew", DailySketchPolicy.sameDay(0L, at(2026, 12, 25, 12), zone))
    }

    @Test fun eventsAreNamesOnly() {
        assertEquals("notif_shown_daily_sketch" to LifecycleEvent.SHOWN, NotifEvents.shownCounter(NotifEvents.KIND_DAILY_SKETCH))
        assertEquals("notif_opened_daily_sketch" to LifecycleEvent.ANSWERED, NotifEvents.openedCounter(NotifEvents.KIND_DAILY_SKETCH))
        assertEquals("notif_permission_granted_offer" to LifecycleEvent.ANSWERED, NotifEvents.permissionCounter(true, NotifEvents.SOURCE_OFFER))
        assertEquals("notif_permission_denied_settings" to LifecycleEvent.ANSWERED, NotifEvents.permissionCounter(false, NotifEvents.SOURCE_SETTINGS))
        assertEquals("notif_setting_on" to LifecycleEvent.ANSWERED, NotifEvents.settingCounter(true))
        assertEquals("notif_setting_off" to LifecycleEvent.ANSWERED, NotifEvents.settingCounter(false))
        assertEquals("notif_offer" to LifecycleEvent.DISMISSED, NotifEvents.offerCounter(LifecycleEvent.DISMISSED))
    }

    /** The permission is never requested at launch: only the offer card and the menu switch ask for it. */
    @Test fun permissionIsNotAskedAtLaunch() {
        val root = listOf(File("src/main/java/com/kreativekoala/sketchly"), File("app/src/main/java/com/kreativekoala/sketchly")).first { it.isDirectory }
        val askers = root.walkTopDown().filter { it.isFile && it.readText().contains("launch(android.Manifest.permission.POST_NOTIFICATIONS)") }
            .map { it.name }.toSet()
        assertEquals(setOf("DailySketchUi.kt"), askers)
        val launch = File(root, "MainActivity.kt").readText() + File(root, "SketchlyApplication.kt").readText()
        assertFalse(launch.contains("POST_NOTIFICATIONS"))
    }
}
