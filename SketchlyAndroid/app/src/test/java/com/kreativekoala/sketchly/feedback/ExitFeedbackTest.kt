package com.kreativekoala.sketchly.feedback

import com.kreativekoala.usersignal.Answer
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.Origin
import com.kreativekoala.usersignal.Payload
import com.kreativekoala.usersignal.PromptContext
import com.kreativekoala.usersignal.PromptResult
import com.kreativekoala.usersignal.SignalStores
import com.kreativekoala.usersignal.Transport
import com.kreativekoala.usersignal.TransportResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitFeedbackTest {
    private class Capture : Transport {
        val sent = ArrayList<Map<String, Any?>>()
        override val enabled = true
        override fun send(payload: Payload): TransportResult { sent.add(payload.toWire()); return TransportResult.Success }
    }

    @After fun reset() { ExitFeedback.busy = { false } }

    @Test fun configIsValid() {
        assertEquals(emptyList<String>(), ExitFeedback.config().errors)
        assertEquals("sketchly", ExitFeedback.config().app)
        assertFalse(ExitFeedback.config().sendSigId)
        assertTrue(ExitFeedback.config().ctxKeys.isEmpty())
    }

    @Test fun returnQuestionIsAskedOnceAndSendsNoId() {
        val t = Capture()
        val s = ExitFeedback.create(SignalStores.inMemory(), t)
        s.onSessionStart()
        val r = s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.USER_ACTION, FormFamily.RETURN, PromptContext())
        assertTrue(r is PromptResult.Granted)
        (r as PromptResult.Granted).handle.answer(Answer(chips = listOf(ExitFeedback.AWAY_REASONS.first().first)))
        s.flush()
        val answer = t.sent.single { it["type"] == "answer" }
        assertEquals("sketchly", answer["app"])
        assertEquals("return", answer["form"])
        assertEquals(ExitFeedback.TRIGGER_RETURN, answer["trigger"])
        assertNull(answer["sig_id"])
        val again = s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.USER_ACTION, FormFamily.RETURN, PromptContext())
        assertTrue(again is PromptResult.Denied)
    }

    @Test fun dismissedReturnQuestionIsNotAskedAgain() {
        val s = ExitFeedback.create(SignalStores.inMemory(), Capture())
        s.onSessionStart()
        val r = s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.USER_ACTION, FormFamily.RETURN, PromptContext())
        (r as PromptResult.Granted).handle.dismiss()
        assertTrue(s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.USER_ACTION, FormFamily.RETURN, PromptContext()) is PromptResult.Denied)
    }

    @Test fun settingsRowAlwaysOpens() {
        val s = ExitFeedback.create(SignalStores.inMemory(), Capture())
        s.onSessionStart()
        val r = s.requestPrompt(ExitFeedback.TRIGGER_SETTINGS, Origin.USER_REQUESTED, FormFamily.EXIT, PromptContext())
        assertTrue(r is PromptResult.Granted)
    }

    @Test fun daysAwayAndVersionLabel() {
        val day = 24L * 60 * 60 * 1000
        assertNull(ExitFeedback.daysAway(0L, 100 * day))
        assertEquals(14L, ExitFeedback.daysAway(day, 15 * day))
        assertNull(ExitFeedback.daysAway(2 * day, day))
        assertEquals("1.0", ExitFeedback.versionLabel("1.0", false))
        assertEquals("1.0+debug", ExitFeedback.versionLabel("1.0", true))
    }

    @Test fun settingsRowOpensTheNotWorkingQuestionEvenWhenBusy() {
        // The "Send feedback" row is user-requested: it opens even while the app reports itself busy or another prompt
        // already came up this session, and it is not limited by "Don't ask again".
        ExitFeedback.busy = { true }
        val s = ExitFeedback.create(SignalStores.inMemory(), Capture())
        s.onSessionStart()
        val r = s.requestPrompt(ExitFeedback.TRIGGER_SETTINGS, Origin.USER_REQUESTED, FormFamily.EXIT, PromptContext())
        assertTrue(r is PromptResult.Granted)
        assertEquals("exit_settings", (r as PromptResult.Granted).handle.form.id)
        r.handle.dontAskAgain()
        assertTrue(s.requestPrompt(ExitFeedback.TRIGGER_SETTINGS, Origin.USER_REQUESTED, FormFamily.EXIT, PromptContext()) is PromptResult.Granted)
    }
}
