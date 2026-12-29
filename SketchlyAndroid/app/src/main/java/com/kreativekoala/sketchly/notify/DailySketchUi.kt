package com.kreativekoala.sketchly.notify

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kreativekoala.sketchly.R
import com.kreativekoala.usersignal.LifecycleEvent

/**
 * Offer card under the first AI feedback. The Android 13+ system dialog appears only after "Remind me"; "Not now" never
 * triggers it. Shown on at most [DailySketchPolicy.MAX_OFFER_SHOWS] feedback screens until answered.
 */
@Composable
fun DailySketchOfferCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(DailySketch.shouldOffer(context)) }
    LaunchedEffect(Unit) { if (visible) DailySketch.recordOfferShown(context) }

    fun enable() {
        DailySketch.markOfferAnswered(context)
        DailySketch.setEnabled(context, true, log = false)
        visible = false
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        NotifEvents.permission(granted, NotifEvents.SOURCE_OFFER)
        if (granted) enable() else {
            DailySketch.markOfferAnswered(context); visible = false
            // "Remind me" with notifications refused (or blocked for good, so no dialog showed): say why nothing was set up.
            android.widget.Toast.makeText(context, R.string.notif_permission_denied, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    if (!visible) return
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.notif_daily_offer_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.notif_daily_offer_body, DailySketch.timeLabel(context)),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    NotifEvents.offer(LifecycleEvent.ANSWERED)
                    if (DailySketch.needsRuntimePermission(context)) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else enable()
                }) { Text(stringResource(R.string.notif_daily_offer_yes)) }
                TextButton(onClick = {
                    NotifEvents.offer(LifecycleEvent.DISMISSED)
                    DailySketch.markOfferAnswered(context)
                    visible = false
                }) { Text(stringResource(R.string.notif_daily_offer_no)) }
            }
        }
    }
}

/** Opens the system notification settings for this app (notifications blocked and no runtime dialog available). */
private fun openSystemNotificationSettings(c: Context) {
    try {
        c.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Throwable) {
        android.widget.Toast.makeText(c, R.string.tap_no_settings, android.widget.Toast.LENGTH_LONG).show()
    }
}

/** Switch state + the permission launcher, kept outside the dropdown so a result is not lost if the menu closes. */
class DailySketchSettingsState internal constructor(
    enabledState: androidx.compose.runtime.MutableState<Boolean>,
    timeState: androidx.compose.runtime.MutableState<String>,
    internal val toggle: (Boolean) -> Unit,
) {
    var enabled by enabledState
    var time by timeState
}

@Composable
fun rememberDailySketchSettings(): DailySketchSettingsState {
    val context = LocalContext.current
    val enabled = remember { mutableStateOf(DailySketch.isEnabled(context)) }
    val time = remember { mutableStateOf(DailySketch.timeLabel(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        NotifEvents.permission(granted, NotifEvents.SOURCE_SETTINGS)
        if (granted) {
            DailySketch.markOfferAnswered(context)
            DailySketch.setEnabled(context, true); enabled.value = true
        } else {
            // The switch stays off: say why (after "don't ask again" no dialog appears at all).
            android.widget.Toast.makeText(context, R.string.notif_permission_denied, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    return remember {
        DailySketchSettingsState(enabled, time) { want ->
            when {
                !want -> { DailySketch.setEnabled(context, false); enabled.value = false }
                DailySketch.needsRuntimePermission(context) -> launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                !DailySketch.notificationsAllowed(context) -> openSystemNotificationSettings(context)
                else -> { DailySketch.markOfferAnswered(context); DailySketch.setEnabled(context, true); enabled.value = true }
            }
        }
    }
}

/**
 * The app's settings for the notice, as two rows in the gallery's overflow menu (the app has no separate Settings screen):
 * "Daily sketch idea" with a switch, and "Reminder time" with the current time (opens the system time picker).
 */
@Composable
fun DailySketchMenuItems(state: DailySketchSettingsState, onDone: () -> Unit) {
    val context = LocalContext.current
    // Re-read on each open: the offer card may have turned it on since.
    LaunchedEffect(Unit) { state.enabled = DailySketch.isEnabled(context); state.time = DailySketch.timeLabel(context) }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.notif_daily_setting)) },
        trailingIcon = { Switch(checked = state.enabled, onCheckedChange = { state.toggle(it) }) },
        onClick = { state.toggle(!state.enabled) },
    )
    DropdownMenuItem(
        text = {
            Column {
                Text(stringResource(R.string.notif_daily_time))
                Text(state.time, style = MaterialTheme.typography.bodySmall)
            }
        },
        onClick = {
            onDone()
            android.app.TimePickerDialog(
                context,
                { _, h, m -> DailySketch.setTime(context, h, m); state.time = DailySketch.timeLabel(context) },
                DailySketch.hour(context), DailySketch.minute(context),
                android.text.format.DateFormat.is24HourFormat(context),
            ).show()
        },
    )
}
