package com.kreativekoala.sketchly.ui.aifeedback

import android.graphics.BitmapFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.sketchly.billing.BillingManager
import com.kreativekoala.sketchly.billing.FeedbackAllowance
import com.kreativekoala.sketchly.data.AiFeedbackRepository
import com.kreativekoala.sketchly.data.local.DrawingSessionDao
import com.kreativekoala.sketchly.data.remote.AIDrawingFeedbackDto
import com.kreativekoala.sketchly.feedback.Trail
import android.os.SystemClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AiFeedbackUiState {
    data object Loading : AiFeedbackUiState
    data class Loaded(val feedback: AIDrawingFeedbackDto) : AiFeedbackUiState
    data class Error(val message: String) : AiFeedbackUiState
    /** Free daily feedback used up; Premium lifts the limit. */
    data object LimitReached : AiFeedbackUiState
}

/**
 * Loads the saved drawing for [drawingId] and requests AI critique,
 * mirroring iOS's Practice -> AIFeedbackView.swift flow — except this
 * runs entirely on-device via pixel analysis (see
 * AiFeedbackRepository.kt), not a cloud call and not a VLM model
 * download. No download/model-loading state needed anymore — see
 * OnDeviceFeedbackEngine.kt for why the model dependency was cut.
 */
@HiltViewModel
class AiFeedbackViewModel @Inject constructor(
    private val dao: DrawingSessionDao,
    private val repository: AiFeedbackRepository,
    private val allowance: FeedbackAllowance,
    billing: BillingManager,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val drawingId: Long = checkNotNull(savedStateHandle["drawingId"])

    private val _uiState = MutableStateFlow<AiFeedbackUiState>(AiFeedbackUiState.Loading)
    val uiState: StateFlow<AiFeedbackUiState> = _uiState.asStateFlow()

    init {
        requestFeedback()
        // Buying Premium from the limit screen should unlock this drawing straight away.
        viewModelScope.launch {
            billing.isPremium.collect { premium ->
                if (premium && _uiState.value is AiFeedbackUiState.LimitReached) requestFeedback()
            }
        }
    }

    fun requestFeedback() {
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            if (!allowance.canAnalyze(drawingId)) {
                Trail.cancelled(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt, "limit_reached")
                _uiState.value = AiFeedbackUiState.LimitReached
                return@launch
            }
            _uiState.value = AiFeedbackUiState.Loading
            val session = dao.getById(drawingId)
            if (session == null) {
                com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.AI_FEEDBACK_FAIL_MISSING)
                Trail.failed(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt, "drawing_not_found")
                _uiState.value = AiFeedbackUiState.Error("Drawing not found.")
                return@launch
            }
            val bitmap = BitmapFactory.decodeFile(session.canvasImagePath)
            if (bitmap == null) {
                com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.AI_FEEDBACK_FAIL_MISSING)
                Trail.failed(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt, "image_unreadable")
                _uiState.value = AiFeedbackUiState.Error("Could not load the drawing image.")
                return@launch
            }
            try {
                val feedback = repository.analyzeDrawing(bitmap)
                allowance.recordUse(drawingId)
                Trail.ok(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt)
                _uiState.value = AiFeedbackUiState.Loaded(feedback)
            } catch (e: Exception) {
                com.kreativekoala.sketchly.feedback.FeatureEvents.stepFailure(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.AI_FEEDBACK_FAIL, e)
                if (e is kotlinx.coroutines.CancellationException) Trail.cancelled(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt)
                else Trail.failed(Trail.AI_FEEDBACK, SystemClock.elapsedRealtime() - startedAt, e)
                _uiState.value = AiFeedbackUiState.Error(e.message ?: "Feedback failed.")
            }
        }
    }
}
