package com.kreativekoala.sketchly.feedback

import com.kreativekoala.enjoy.Feedback
import com.kreativekoala.enjoy.FeedbackSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReasonsSinkTest {
    private fun no(text: String?, reasons: List<String>) = Feedback(
        packageName = "com.kreativekoala.sketchly", versionName = "1", versionCode = 1, locale = "en-US", answer = Feedback.NO, text = text,
        placement = "home", promptId = "6f1c2c1e-0000-4000-8000-000000000000", reasons = reasons, lastAction = "done", errorCode = null,
    )

    private class Capture : FeedbackSink {
        val got = mutableListOf<Feedback>()
        override fun send(feedback: Feedback) { got += feedback }
    }

    @Test fun serverGetsReasonsButNeverText() {
        val server = Capture(); val email = Capture()
        ReasonsSink(email, server).send(no("my private words", listOf(Feedback.REASON_SLOW, Feedback.REASON_OTHER)))
        assertEquals(1, server.got.size)
        assertNull(server.got[0].text)
        assertEquals(listOf(Feedback.REASON_SLOW, Feedback.REASON_OTHER), server.got[0].reasons)
        assertEquals("done", server.got[0].lastAction)
    }

    @Test fun emailStillGetsTheFullAnswer() {
        val server = Capture(); val email = Capture()
        val f = no("my private words", listOf(Feedback.REASON_BROKE))
        ReasonsSink(email, server).send(f)
        assertEquals(listOf(f), email.got)
    }

    @Test fun bareYesAndNoTapReachTheServer() {
        val server = Capture(); val email = Capture()
        val sink = ReasonsSink(email, server)
        sink.send(no(null, emptyList()))
        sink.send(no(null, emptyList()).copy(answer = Feedback.YES))
        assertEquals(listOf(Feedback.NO, Feedback.YES), server.got.map { it.answer })
    }

    @Test fun aFailingServerNeverStopsTheEmail() {
        val email = Capture()
        ReasonsSink(email, FeedbackSink { throw IllegalStateException("offline") }).send(no("x", listOf(Feedback.REASON_OTHER)))
        assertEquals(1, email.got.size)
    }

    @Test fun wiredAsTheEnjoySink() {
        val src = File("src/main/java/com/kreativekoala/sketchly/SketchlyApplication.kt").readText()
        assertTrue(src.contains("ReasonsSink("))
    }
}
