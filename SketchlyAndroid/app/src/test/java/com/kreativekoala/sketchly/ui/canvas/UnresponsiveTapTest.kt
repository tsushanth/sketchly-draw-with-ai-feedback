package com.kreativekoala.sketchly.ui.canvas

import com.kreativekoala.sketchly.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Audit 2026-12-29: every tap ends in navigation, a state change, progress or a message. */
class UnresponsiveTapTest {
    private val src = File("src/main/java/com/kreativekoala/sketchly")

    /** Empty content: feedback on a blank canvas asks for a drawing instead of saving a blank page and using a free feedback. */
    @Test fun feedbackOnABlankCanvasAsksToDrawFirst() {
        assertEquals(R.string.canvas_draw_first, feedbackBlockedMessage(hasStrokes = false, hasBackground = false))
        assertNull(feedbackBlockedMessage(hasStrokes = true, hasBackground = false))
        assertNull(feedbackBlockedMessage(hasStrokes = false, hasBackground = true))
    }

    /** Undo/Clear on a reopened drawing with no new strokes explains that saved strokes are fixed (it used to do nothing). */
    @Test fun undoOnSavedStrokesExplains() {
        assertEquals(R.string.canvas_saved_strokes_locked, canvasNoOpMessage(hasStrokes = false, hasBackground = true))
        assertNull(canvasNoOpMessage(hasStrokes = false, hasBackground = false)) // greyed instead
    }

    @Test fun canvasButtonsAreGreyedOrAnswered() {
        val screen = File(src, "ui/canvas/CanvasScreen.kt").readText()
        assertTrue(screen.contains("onClick = { toast(viewModel.undo()) }, enabled = hasStrokes || hasBackground"))
        assertTrue(screen.contains("enabled = viewModel.canRedo.value"))
        assertTrue(screen.contains("R.string.canvas_open_failed"))
        val vm = File(src, "ui/canvas/CanvasViewModel.kt").readText()
        assertTrue(vm.contains("if (isSaving.value) return"))
    }

    @Test fun purchaseAndPermissionOutcomesAreShown() {
        val billing = File(src, "billing/BillingManager.kt").readText()
        assertTrue(billing.contains("_message.value = PURCHASE_COULDNT_START"))
        assertTrue(billing.contains("_message.value = PURCHASE_PENDING"))
        val notif = File(src, "notify/DailySketchUi.kt").readText()
        assertEquals(2, Regex("""R\.string\.notif_permission_denied""").findAll(notif).count())
        assertTrue(File(src, "ui/gallery/GalleryScreen.kt").readText().contains("R.string.feedback_unavailable"))
    }
}
