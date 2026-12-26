package com.kreativekoala.sketchly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.kreativekoala.sketchly.navigation.SketchlyNavGraph
import com.kreativekoala.sketchly.ui.theme.SketchlyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) ReviewAsk.onAppOpen(this)
        // Tap on the daily sketch notice: count it and open a new drawing.
        val openCanvas = savedInstanceState == null && com.kreativekoala.sketchly.notify.DailySketch.openedFrom(intent)
        // "What kept you away?" after 14+ days away (asked once, dismissible; never on the canvas while drawing).
        com.kreativekoala.sketchly.feedback.ExitFeedback.busy = { com.kreativekoala.sketchly.navigation.DrawingFlow.active }
        if (savedInstanceState == null) com.kreativekoala.sketchly.feedback.ExitFeedback.onColdStart(this)
        setContent {
            SketchlyTheme {
                com.kreativekoala.sketchly.feedback.ExitFeedbackHost()
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SketchlyNavGraph(openCanvasOnStart = openCanvas)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        com.kreativekoala.sketchly.notify.DailySketch.onAppOpened(this)
        com.kreativekoala.sketchly.feedback.ExitFeedback.onVisible(this, true)
    }

    override fun onPause() {
        com.kreativekoala.sketchly.feedback.ExitFeedback.onVisible(this, false)
        super.onPause()
    }
}
