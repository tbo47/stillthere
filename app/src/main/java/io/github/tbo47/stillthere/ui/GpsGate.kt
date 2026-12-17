package io.github.tbo47.stillthere.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.tbo47.stillthere.data.GpsNeed

private val LOCATION_PERMISSIONS =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * The app cannot be used without the GPS: while [need] names something that is missing, the
 * dialog of [GpsGateDialog] covers everything else.
 */
@Stable
class GpsGate(private val check: () -> GpsNeed?) {
    var need by mutableStateOf(check())
        private set

    val needsPermission: Boolean get() = need == GpsNeed.PERMISSION || need == GpsNeed.PRECISE

    /** Android's own permission question is showing: not the moment for a dialog of ours behind it. */
    var asking by mutableStateOf(false)

    /** Android answers a request with "no" without asking: only its settings can change that. */
    var refusedForGood by mutableStateOf(false)

    /** Asks for the permission; set by [rememberGpsGate]. */
    var ask: () -> Unit = {}

    fun look() {
        need = check()
    }
}

/**
 * Keeps an eye on the permission and on the phone's location switch, and asks for the
 * permission once by itself when the gate becomes [active].
 *
 * @param active false while the login screen is showing: one question at a time
 * @param check what is missing right now
 * @param onOpen nothing is missing (any more)
 */
@Composable
fun rememberGpsGate(active: Boolean, check: () -> GpsNeed?, onOpen: () -> Unit): GpsGate {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val gate = remember { GpsGate(check) }

    fun mayAskAgain() = activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)

    var couldAsk by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        gate.asking = false
        gate.look()
        // Android says "may ask again" from the first refusal to the second. Neither before nor
        // after this request: it was most likely turned down without the user seeing anything.
        gate.refusedForGood = gate.needsPermission && !couldAsk && !mayAskAgain()
    }
    gate.ask = {
        couldAsk = mayAskAgain()
        gate.asking = true
        launcher.launch(LOCATION_PERMISSIONS)
    }

    // Both can change while the app is away (in the settings the gate leads to) ...
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        gate.asking = false
        gate.look()
    }
    // ... and the switch also while it is on screen, from the quick settings.
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = gate.look()
        }
        context.registerReceiver(receiver, IntentFilter(LocationManager.MODE_CHANGED_ACTION))
        onDispose { context.unregisterReceiver(receiver) }
    }

    LaunchedEffect(active) {
        if (active && gate.needsPermission) gate.ask()
    }
    LaunchedEffect(gate.need) { if (gate.need == null) onOpen() }
    return gate
}

/**
 * What is missing, and the one button that leads there. It cannot be dismissed: Back leaves the
 * app, as it would without the dialog. It goes by itself once nothing is missing.
 */
@Composable
fun GpsGateDialog(gate: GpsGate) {
    val need = gate.need ?: return
    if (gate.asking) return
    val context = LocalContext.current
    val activity = LocalActivity.current
    val inSettings = need == GpsNeed.SWITCH || gate.refusedForGood
    AlertDialog(
        onDismissRequest = { activity?.moveTaskToBack(true) },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (need == GpsNeed.SWITCH) "Turn on the GPS" else "Allow the precise location") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Still There is about the places a few steps away from you, so it works only when it knows exactly where you are.")
                when {
                    need == GpsNeed.SWITCH ->
                        Text("The location is switched off on this phone. Switch it on in the settings that open next, then come back here.")
                    gate.refusedForGood ->
                        Text(
                            "In the settings that open next, go to Permissions → Location, choose “Allow only while " +
                                "using the app” and switch on “Use precise location”. Then come back here."
                        )
                    need == GpsNeed.PRECISE ->
                        Text("So far you have allowed the approximate location only, which can be more than a kilometre off.")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        need == GpsNeed.SWITCH -> openSettings(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        gate.refusedForGood -> openSettings(
                            context,
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                        else -> gate.ask()
                    }
                },
            ) { Text(if (inSettings) "Open the settings" else "Allow") }
        },
    )
}

/** Without a new task, so that Back in the settings comes straight back to the app. */
private fun openSettings(context: Context, page: Intent) {
    for (intent in listOf(page, Intent(Settings.ACTION_SETTINGS))) {
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Not every phone has every settings page: the general one then.
        }
    }
}
