package com.kreativekoala.sketchly.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.sketchly.data.local.DrawingSessionDao
import com.kreativekoala.sketchly.data.local.DrawingSessionEntity
import com.kreativekoala.sketchly.feedback.Trail
import android.os.SystemClock
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

/**
 * Drives the freehand drawing canvas. Mirrors the toolbar actions in the iOS
 * PracticeView (undo/redo/erase/clear/save) — see
 * Sketchly/Sketchly/Sketchly/Views/Practice/PracticeView.swift — but instead
 * of wrapping PencilKit, this draws directly with Compose's Canvas +
 * pointerInput gesture detection (see CanvasScreen.kt), which is the
 * standard, dependency-free approach for a Compose freehand canvas.
 *
 * Reopening an existing drawing (see [loadExistingDrawing]) does NOT
 * restore individual undo-able strokes — only the flattened PNG is
 * ever persisted, not vector path data. It loads that PNG as a fixed
 * background layer; new strokes draw on top of it and get composited
 * in on save. This is a deliberate, scoped tradeoff (not a bug) — full
 * stroke-level persistence would need a DB schema change.
 */
@HiltViewModel
class CanvasViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val dao: DrawingSessionDao,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val paths = mutableStateOf<List<DrawPath>>(emptyList())
    val currentColor = mutableStateOf(Color.Black)
    val currentStrokeWidth = mutableStateOf(8f)
    private val redoStack = mutableListOf<DrawPath>()

    /** Existing drawing being continued, or null for a brand-new one. */
    private var editingDrawingId: Long? = null
    val backgroundBitmap = mutableStateOf<Bitmap?>(null)

    /** A save for feedback is running: the button shows progress and a second tap is ignored. */
    val isSaving = mutableStateOf(false)

    /** The drawing to continue could not be opened (missing row or image); the screen says so once. */
    val openFailed = mutableStateOf(false)

    /** Can undo or redo do anything? (Greyed otherwise.) */
    val canRedo = mutableStateOf(false)

    init {
        val id: Long = savedStateHandle["drawingId"] ?: -1L
        if (id >= 0L) loadExistingDrawing(id)
    }

    private fun loadExistingDrawing(id: Long) {
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            val session = dao.getById(id) ?: run {
                com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.GALLERY_DRAWING_OPEN_FAIL)
                Trail.failed(Trail.OPEN_DRAWING, SystemClock.elapsedRealtime() - startedAt, "drawing_not_found")
                openFailed.value = true
                return@launch
            }
            editingDrawingId = id
            backgroundBitmap.value = BitmapFactory.decodeFile(session.canvasImagePath)
            if (backgroundBitmap.value == null) openFailed.value = true
            val waited = SystemClock.elapsedRealtime() - startedAt
            if (backgroundBitmap.value != null) Trail.ok(Trail.OPEN_DRAWING, waited) else Trail.failed(Trail.OPEN_DRAWING, waited, "image_unreadable")
            com.kreativekoala.sketchly.feedback.FeatureEvents.step(if (backgroundBitmap.value != null) com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.GALLERY_DRAWING_OPENED else com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.GALLERY_DRAWING_OPEN_FAIL)
        }
    }

    private var startedCounted = false

    fun startPath(point: Offset) {
        if (!startedCounted) {
            startedCounted = true
            com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.DRAWING_STARTED)
        }
        val newPath = DrawPath(listOf(point), currentColor.value, currentStrokeWidth.value)
        paths.value = paths.value + newPath
        redoStack.clear()
        canRedo.value = false
    }

    fun appendToCurrentPath(point: Offset) {
        val current = paths.value
        if (current.isEmpty()) return
        val last = current.last()
        val updated = last.copy(points = last.points + point)
        paths.value = current.dropLast(1) + updated
    }

    /** Returns a message to show when there is nothing it can undo (only the saved drawing's strokes), else null. */
    fun undo(): Int? {
        val current = paths.value
        if (current.isEmpty()) return canvasNoOpMessage(hasStrokes = false, hasBackground = backgroundBitmap.value != null)
        redoStack.add(current.last())
        paths.value = current.dropLast(1)
        canRedo.value = true
        return null
    }

    fun redo() {
        val last = redoStack.removeLastOrNull() ?: return
        paths.value = paths.value + last
        canRedo.value = redoStack.isNotEmpty()
    }

    /** Returns a message when only the saved drawing is left (Clear removes new strokes only), else null. */
    fun clear(): Int? {
        if (paths.value.isEmpty()) return canvasNoOpMessage(hasStrokes = false, hasBackground = backgroundBitmap.value != null)
        paths.value = emptyList()
        redoStack.clear()
        canRedo.value = false
        return null
    }

    /**
     * Rasterizes the current strokes (composited over [backgroundBitmap] if
     * continuing an existing drawing) to a PNG on disk. Reuses the same
     * [DrawingSessionEntity] row (same id, same file path) when continuing
     * an existing drawing — Room's REPLACE conflict strategy makes
     * dao.insert() with a matching id act as an update — or inserts a new
     * row for a brand-new drawing. Returns the row's id so the caller can
     * navigate straight to the AI feedback screen. If the save throws,
     * [onFailed] runs instead (the screen tells the user) and the drawing
     * stays on the canvas.
     */
    fun saveDrawing(widthPx: Int, heightPx: Int, onFailed: () -> Unit = {}, onBlocked: (Int) -> Unit = {}, onSaved: (Long) -> Unit) {
        if (isSaving.value) return
        // An empty canvas used to be saved and "analyzed", using up a free feedback on a blank page.
        feedbackBlockedMessage(hasStrokes = paths.value.any { it.points.size >= 2 }, hasBackground = backgroundBitmap.value != null)?.let {
            onBlocked(it); return
        }
        isSaving.value = true
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            val savedId = try {
                val bitmap = renderBitmap(widthPx, heightPx)
                val existingId = editingDrawingId
                val file = if (existingId != null) {
                    File(dao.getById(existingId)?.canvasImagePath ?: newDrawingFilePath())
                } else {
                    File(newDrawingFilePath())
                }
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val id = dao.insert(
                    DrawingSessionEntity(
                        id = existingId ?: 0L,
                        canvasImagePath = file.absolutePath,
                        durationSeconds = 0
                    )
                )
                // Drew today: no daily sketch notice for the rest of today.
                com.kreativekoala.sketchly.notify.DailySketch.recordDrew(appContext)
                com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.DRAWING_SAVED)
                Trail.ok(Trail.SAVE_DRAWING, SystemClock.elapsedRealtime() - startedAt)
                if (existingId != null) existingId else id
            } catch (e: Exception) {
                // A save that throws (disk full, database error) used to crash the app; count it, keep the drawing on the canvas.
                com.kreativekoala.sketchly.feedback.FeatureEvents.stepFailure(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.DRAWING_SAVE_FAIL, e)
                isSaving.value = false
                if (e is kotlinx.coroutines.CancellationException) {
                    Trail.cancelled(Trail.SAVE_DRAWING, SystemClock.elapsedRealtime() - startedAt)
                    throw e
                }
                Trail.failed(Trail.SAVE_DRAWING, SystemClock.elapsedRealtime() - startedAt, e)
                onFailed()
                return@launch
            }
            isSaving.value = false
            onSaved(savedId)
        }
    }

    private fun newDrawingFilePath(): String =
        File(appContext.filesDir, "drawing_${System.currentTimeMillis()}.png").absolutePath

    private fun renderBitmap(widthPx: Int, heightPx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(
            widthPx.coerceAtLeast(1),
            heightPx.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = AndroidCanvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        backgroundBitmap.value?.let { bg ->
            val srcRect = android.graphics.Rect(0, 0, bg.width, bg.height)
            val dstRect = android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
            canvas.drawBitmap(bg, srcRect, dstRect, null)
        }
        val paint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        paths.value.forEach { path ->
            paint.color = path.color.toArgb()
            paint.strokeWidth = path.strokeWidthPx
            for (i in 0 until path.points.size - 1) {
                val a = path.points[i]
                val b = path.points[i + 1]
                canvas.drawLine(a.x, a.y, b.x, b.y, paint)
            }
        }
        return bitmap
    }
}

/** Undo/Clear with no new strokes: on a reopened drawing say the saved strokes are fixed; on a blank canvas they are greyed (null). */
internal fun canvasNoOpMessage(hasStrokes: Boolean, hasBackground: Boolean): Int? =
    if (!hasStrokes && hasBackground) com.kreativekoala.sketchly.R.string.canvas_saved_strokes_locked else null

/** Feedback on a canvas with nothing drawn: a message instead of a blank save; null when there is something to analyze. */
internal fun feedbackBlockedMessage(hasStrokes: Boolean, hasBackground: Boolean): Int? =
    if (!hasStrokes && !hasBackground) com.kreativekoala.sketchly.R.string.canvas_draw_first else null
