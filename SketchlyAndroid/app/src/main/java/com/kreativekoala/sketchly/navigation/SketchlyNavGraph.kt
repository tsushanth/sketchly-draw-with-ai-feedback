package com.kreativekoala.sketchly.navigation

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kreativekoala.sketchly.ui.aifeedback.AiFeedbackScreen
import com.kreativekoala.sketchly.ui.canvas.CanvasScreen
import com.kreativekoala.sketchly.ui.gallery.GalleryScreen
import com.kreativekoala.sketchly.ui.paywall.PaywallScreen
import com.kreativekoala.update.InAppUpdate
import kotlinx.coroutines.delay

/**
 * Root nav graph. Screen set mirrors the iOS app's core loop (Gallery of past drawings ->
 * Practice/Canvas -> AI Feedback) — see Sketchly/Views/Gallery/GalleryView.swift,
 * Views/Practice/{PracticeView,DrawingCanvasView,AIFeedbackView}.swift.
 *
 * The Paywall opens only from the daily feedback limit or the gallery's Premium button.
 * Drawing, saving and the gallery are always free.
 *
 * The iOS app also has a large lesson/curriculum/pixel-art surface (Views/Lessons,
 * Views/PixelArt, Views/Progress) that is NOT ported here — this scaffold covers the drawing +
 * AI critique core only, per the task scope.
 */
/** True while the canvas is on screen: the check-in question waits (ExitFeedback.busy). */
object DrawingFlow {
    @Volatile var active: Boolean = false
}

@Composable
fun SketchlyNavGraph(navController: NavHostController = rememberNavController(), openCanvasOnStart: Boolean = false) {
    // Opened from the daily sketch notice: straight to a new drawing (once; not again after a rotation).
    var canvasOpened by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(openCanvasOnStart) {
        if (openCanvasOnStart && !canvasOpened) {
            canvasOpened = true
            navController.navigate(Screen.Canvas.createRoute())
        }
    }
    androidx.compose.runtime.DisposableEffect(navController) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, _ ->
            DrawingFlow.active = destination.route == Screen.Canvas.route
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    NavHost(navController = navController, startDestination = Screen.Gallery.route) {
        composable(Screen.Gallery.route) {
            val activity = LocalContext.current as? Activity
            LaunchedEffect(Unit) {
                delay(1500)
                // Play's update dialog after feedback on a drawing, otherwise WhatsNew's card (RatingKit-Android :update shows it).
                (activity as? androidx.activity.ComponentActivity)?.let { InAppUpdate.onHomeResumed(it) }
                // Fix notice card, after the other prompts; never in a session where one of them showed (the kit enforces it).
                activity?.let { com.kreativekoala.notices.Notices.maybeShow(it) }
                // "Enjoying Sketchly?" on the gallery, after the WhatsNew moment (never both in one session).
                delay(com.kreativekoala.sketchly.EnjoyPrompt.SHOW_DELAY_MS)
                // The review card gets its turn first: someone who leaves the feedback screen before its read delay comes back
                // here with the success still waiting, and the question must never come before (and so block) the card.
                com.kreativekoala.sketchly.ReviewAsk.askIfDue(activity)
                activity?.let { com.kreativekoala.sketchly.EnjoyPrompt.maybeShow(it, com.kreativekoala.sketchly.EnjoyPrompt.PLACEMENT_GALLERY) }
            }
            // Leaving home cancels this visit's pending WhatsNew card / Play prompt, so neither lands on the next screen.
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.kreativekoala.update.InAppUpdate.onHomeLeft() } }
            GalleryScreen(
                onNewDrawing = { navController.navigate(Screen.Canvas.createRoute()) },
                onOpenPaywall = { navController.navigate(Screen.Paywall.createRoute("gallery")) },
                onDrawingClick = { drawingId ->
                    navController.navigate(Screen.Canvas.createRoute(drawingId))
                }
            )
        }
        composable(
            route = Screen.Canvas.route,
            arguments = listOf(navArgument("drawingId") { type = NavType.LongType; defaultValue = -1L })
        ) {
            CanvasScreen(
                onBack = { navController.popBackStack() },
                onRequestAiFeedback = { drawingId ->
                    navController.navigate(Screen.AiFeedback.createRoute(drawingId))
                }
            )
        }
        composable(
            route = Screen.AiFeedback.route,
            arguments = listOf(navArgument("drawingId") { type = NavType.LongType })
        ) { backStackEntry ->
            val drawingId = backStackEntry.arguments?.getLong("drawingId") ?: return@composable
            AiFeedbackScreen(
                drawingId = drawingId,
                onDone = { navController.popBackStack() },
                onOpenPaywall = { navController.navigate(Screen.Paywall.createRoute("feedback_limit")) }
            )
        }
        composable(
            route = Screen.Paywall.route,
            arguments = listOf(navArgument("placement") { type = NavType.StringType })
        ) { backStackEntry ->
            PaywallScreen(
                placement = backStackEntry.arguments?.getString("placement") ?: "unknown",
                onDismiss = { navController.popBackStack() }
            )
        }
    }
}
