package com.kreativekoala.sketchly.feedback

import com.kreativekoala.enjoy.Feedback
import com.kreativekoala.enjoy.FeedbackSink
import com.kreativekoala.enjoy.SessionTrail
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * A plain "Enjoying Sketchly?" No (no reasons, no text) used to arrive with placement only (same gap as SurfSense
 * h-db7886b2b1): the app never set a context provider, so nothing said what the person had just done. These check the trail is
 * wired, reaches the server copy, and never carries a message.
 */
class TrailTest {
    private val records = mutableListOf<List<Any?>>()
    private val original = Trail.sink

    @Before fun capture() { Trail.sink = { a, o, d, c -> records += listOf(a, o, d, c) } }
    @After fun restore() { Trail.sink = original }

    @Test fun errorCodesAreShortAndStable() {
        assertEquals("no_file", Trail.code(FileNotFoundException("/data/user/0/drawing_1.png")))
        assertEquals("io", Trail.code(IOException("ENOSPC")))
        assertEquals("IllegalStateException", Trail.code(IllegalStateException("private message")))
        assertEquals("error", Trail.code(null))
        assertEquals("a_b", Trail.sanitize("a b"))
    }

    @Test fun neverCarriesAMessage() {
        Trail.failed(Trail.SAVE_DRAWING, 1200, IllegalStateException("/data/user/0/com.kreativekoala.sketchly/files/x.png"))
        assertEquals(listOf(Trail.SAVE_DRAWING, SessionTrail.FAILED, 1200L, "IllegalStateException"), records.single())
    }

    @Test fun limitReachedIsCancelledNotFailed() {
        Trail.cancelled(Trail.AI_FEEDBACK, 5, "limit_reached")
        assertEquals(listOf(Trail.AI_FEEDBACK, SessionTrail.CANCELLED, 5L, "limit_reached"), records.single())
    }

    @Test fun recordsReachSessionTrailSnapshot() {
        Trail.sink = original
        Trail.failed(Trail.AI_FEEDBACK, 2500, "image_unreadable")
        val snap = SessionTrail.snapshot()
        assertEquals(Trail.AI_FEEDBACK, snap["last_action"])
        assertEquals(SessionTrail.FAILED, snap["last_outcome"])
        assertEquals("image_unreadable", snap["last_error_code"])
    }

    /** ReasonsSink is not a sink the kit adds ctx to, so it attaches the trail to the server copy itself (never to text). */
    @Test fun serverCopyCarriesTheTrail() {
        val got = mutableListOf<Feedback>()
        val server = FeedbackSink { got += it }
        val bareNo = Feedback("com.kreativekoala.sketchly", "1", 1, "en-US", Feedback.NO, "typed words", placement = "home")
        ReasonsSink(FeedbackSink { }, server) { mapOf("last_action" to Trail.AI_FEEDBACK, "last_outcome" to "failed") }.send(bareNo)
        assertNull(got.single().text)
        assertEquals(Trail.AI_FEEDBACK, got.single().context["last_action"])
        // A context the kit already attached wins.
        got.clear()
        ReasonsSink(FeedbackSink { }, server) { mapOf("last_action" to "x") }.send(bareNo.copy(context = mapOf("last_action" to "kit")))
        assertEquals("kit", got.single().context["last_action"])
    }

    @Test fun wiredIntoTheAppAndEveryMainAction() {
        val base = "src/main/java/com/kreativekoala/sketchly/"
        val app = File(base + "SketchlyApplication.kt").readText()
        assertTrue(app.contains("com.kreativekoala.enjoy.SessionTrail.init(this)"))
        assertTrue(app.contains("com.kreativekoala.enjoy.Enjoy.setContextProvider { com.kreativekoala.enjoy.SessionTrail.snapshot() }"))
        assertTrue(app.contains("ReasonsSink(EnjoyPrompt.SUPPORT_EMAIL) { com.kreativekoala.enjoy.SessionTrail.snapshot() }"))
        assertTrue(app.indexOf("Enjoy.setContextProvider") > app.indexOf("Enjoy.init("))
        val ai = File(base + "ui/aifeedback/AiFeedbackViewModel.kt").readText()
        for (n in listOf("Trail.ok(Trail.AI_FEEDBACK", "\"limit_reached\"", "\"drawing_not_found\"", "\"image_unreadable\"", "Trail.failed(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt, e)"))
            assertTrue(n, ai.contains(n))
        val canvas = File(base + "ui/canvas/CanvasViewModel.kt").readText()
        for (n in listOf("Trail.ok(Trail.SAVE_DRAWING", "Trail.failed(Trail.SAVE_DRAWING, SystemClock.elapsedRealtime() - startedAt, e)", "Trail.ok(Trail.OPEN_DRAWING", "Trail.failed(Trail.OPEN_DRAWING"))
            assertTrue(n, canvas.contains(n))
    }
}
