package com.kreativekoala.sketchly.ui.aifeedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kreativekoala.sketchly.EnjoyPrompt
import com.kreativekoala.sketchly.billing.FeedbackAllowance
import com.kreativekoala.sketchly.data.remote.AIDrawingFeedbackDto

/**
 * Displays AI critique for a saved drawing — mirrors the score
 * breakdown in the iOS Views/Practice/AIFeedbackView.swift (proportions,
 * shading, line weight, composition, overall score, encouragement, top tip).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiFeedbackScreen(
    drawingId: Long,
    onDone: () -> Unit,
    onOpenPaywall: () -> Unit,
    viewModel: AiFeedbackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    // "Enjoying Sketchly?": feedback on a drawing is the success moment. Recorded once per drawing shown here (not again
    // after a rotation); the question may follow once the feedback has been on screen for a moment.
    val loaded = state is AiFeedbackUiState.Loaded
    var recordedFor by rememberSaveable { mutableStateOf(-1L) }
    val context = LocalContext.current
    LaunchedEffect(loaded) {
        if (!loaded) return@LaunchedEffect
        if (recordedFor != drawingId) {
            recordedFor = drawingId
            com.kreativekoala.sketchly.feedback.Activation.coreDone()
            com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.AI_FEEDBACK_SHOWN)
            EnjoyPrompt.recordFeedbackShown(context)
            com.kreativekoala.sketchly.ReviewAsk.recordSuccess(context)
            // Feedback on a finished drawing is the calm moment for Play's update dialog (shown, if at all, back on the gallery).
            com.kreativekoala.update.InAppUpdate.noteCalmMoment()
        }
        kotlinx.coroutines.delay(EnjoyPrompt.FEEDBACK_READ_DELAY_MS)
        if (viewModel.uiState.value is AiFeedbackUiState.Loaded) {
            (context as? android.app.Activity)?.let {
                // Play review card first (only if a success is waiting and RatingKit's schedule allows); the Enjoying
                // question then stays away for this session on its own. Neither depends on the other's answer.
                com.kreativekoala.sketchly.ReviewAsk.askIfDue(it)
                EnjoyPrompt.maybeShow(it, EnjoyPrompt.PLACEMENT_AFTER_FEEDBACK)
            }
        }
    }

    val limitReached = state is AiFeedbackUiState.LimitReached
    LaunchedEffect(limitReached) {
        if (limitReached) com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.FEEDBACK_LIMIT)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Feedback") }) }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                is AiFeedbackUiState.Loading -> LoadingState()
                is AiFeedbackUiState.Error -> ErrorState(s.message, onRetry = { viewModel.requestFeedback() })
                is AiFeedbackUiState.Loaded -> FeedbackContent(s.feedback, onDone)
                is AiFeedbackUiState.LimitReached -> LimitReachedState(onOpenPaywall, onDone)
            }
        }
    }
}

@Composable
private fun LoadingState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Text("Analyzing your drawing...", modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
            Text("Retry")
        }
    }
}

@Composable
private fun LimitReachedState(onOpenPaywall: () -> Unit, onDone: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("That's today's free feedback", style = MaterialTheme.typography.titleLarge)
        Text(
            "You've had feedback on ${FeedbackAllowance.FREE_DRAWINGS_PER_DAY} drawings today. " +
                "Drawing and saving stay free and unlimited, and your free feedback resets tomorrow. " +
                "Premium gives you feedback on every drawing.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        Button(onClick = onOpenPaywall, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
            Text("See Premium")
        }
        TextButton(onClick = onDone, modifier = Modifier.padding(top = 8.dp)) {
            Text("Maybe tomorrow")
        }
    }
}

@Composable
private fun FeedbackContent(feedback: AIDrawingFeedbackDto, onDone: () -> Unit) {
    val categories = listOf(
        "Proportions" to feedback.proportions,
        "Shading" to feedback.shading,
        "Line Weight" to feedback.lineWeight,
        "Composition" to feedback.composition
    )

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // "Get a daily sketch idea?" after AI feedback until answered (at most 3 screens); permission only on "Remind me".
        item { com.kreativekoala.sketchly.notify.DailySketchOfferCard(Modifier.padding(bottom = 16.dp)) }
        item {
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Overall Score", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "${feedback.overallScore} / 100",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        feedback.encouragement,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }

        items(categories) { (label, item) ->
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(
                        progress = { item.score / 10f },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    )
                    Text(item.comment, style = MaterialTheme.typography.bodyMedium)
                    item.suggestions.forEach { suggestion ->
                        Text(
                            "• $suggestion",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Top Tip", style = MaterialTheme.typography.titleMedium)
                    Text(feedback.topTip, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("Done")
            }
        }
    }
}
