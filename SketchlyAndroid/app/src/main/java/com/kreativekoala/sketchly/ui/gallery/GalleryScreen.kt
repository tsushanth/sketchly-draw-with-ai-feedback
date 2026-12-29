package com.kreativekoala.sketchly.ui.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.kreativekoala.sketchly.data.local.DrawingSessionEntity

/**
 * Root/home screen — a grid of past practice drawings, mirroring the iOS
 * app's Gallery tab (Views/Gallery/GalleryView.swift), scoped down to the
 * user's own local drawings (the iOS community-feed aspect is out of scope
 * for this scaffold).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    onNewDrawing: () -> Unit,
    onOpenPaywall: () -> Unit,
    onDrawingClick: (Long) -> Unit,
    viewModel: GalleryViewModel = hiltViewModel()
) {
    val sessions by viewModel.sessions.collectAsState()
    val premium by viewModel.isPremium.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.GALLERY_OPENED) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (premium) "Sketchly Premium" else "Sketchly") },
                actions = {
                    if (!premium) {
                        TextButton(onClick = onOpenPaywall) {
                            Icon(Icons.Filled.Star, contentDescription = null)
                            Text("Premium", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                    GalleryOverflowMenu()
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewDrawing) {
                Icon(Icons.Filled.Add, contentDescription = "New drawing")
            }
        }
    ) { padding ->
        if (sessions.isEmpty()) {
            EmptyGallery(modifier = Modifier.padding(padding).fillMaxSize(), onNewDrawing = onNewDrawing)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    DrawingThumbnail(session = session, onClick = { onDrawingClick(session.id) })
                }
            }
        }
    }
}

@Composable
private fun EmptyGallery(modifier: Modifier = Modifier, onNewDrawing: () -> Unit) {
    Column(
        modifier = modifier.clickable(onClick = onNewDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Brush,
            contentDescription = null,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        Text("No drawings yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Tap + to start your first practice drawing",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, start = 32.dp, end = 32.dp)
        )
    }
}

@Composable
private fun DrawingThumbnail(session: DrawingSessionEntity, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = session.canvasImagePath,
            contentDescription = "Drawing",
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Overflow menu: "Send feedback" (one quick question, feedback/ExitFeedback.kt exit_settings form) and the app version. */
@Composable
private fun GalleryOverflowMenu() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val dailySketch = com.kreativekoala.sketchly.notify.rememberDailySketchSettings()
    Box {
        androidx.compose.material3.IconButton(onClick = { open = true }) {
            Icon(androidx.compose.material.icons.Icons.Filled.MoreVert, contentDescription = "More options")
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // Daily sketch idea: switch + reminder time (notify/DailySketchUi.kt). The app's only settings place.
            com.kreativekoala.sketchly.notify.DailySketchMenuItems(dailySketch, onDone = { open = false })
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Send feedback") },
                onClick = {
                    open = false
                    if (!com.kreativekoala.sketchly.feedback.ExitFeedback.onSettingsFeedback(context)) {
                        android.widget.Toast.makeText(context, com.kreativekoala.sketchly.R.string.feedback_unavailable, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            )
            androidx.compose.material3.DropdownMenuItem(
                text = {
                    Text(
                        "Version ${com.kreativekoala.sketchly.BuildConfig.VERSION_NAME} (${com.kreativekoala.sketchly.BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                onClick = { open = false },
                enabled = false
            )
        }
    }
}
