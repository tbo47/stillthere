package io.github.tbo47.stillthere.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tbo47.stillthere.BuildConfig
import io.github.tbo47.stillthere.StillThereApp
import io.github.tbo47.stillthere.core.update.AvailableUpdate
import io.github.tbo47.stillthere.data.Updates

// The update check on screen. Compiled into debug builds and into a release made with
// -Pupdate.github=…; every other release gets the empty functions of src/noUpdateCheck instead.
// See IMPLEMENTATION.md, "Update check".

@Composable
private fun rememberUpdates(): Updates {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as StillThereApp).container.updates }
}

/**
 * Asks GitHub for a newer release whenever the app comes on screen (the answer is good for a
 * day), and offers one that was just found.
 *
 * @param active false while the GPS gate is showing: nothing is asked and nothing is offered
 */
@Composable
fun UpdateHost(active: Boolean) {
    val updates = rememberUpdates()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(updates, active, lifecycle) {
        if (active) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { updates.check() }
    }

    val offer by updates.offer.collectAsStateWithLifecycle()
    val update = offer
    if (!active || update == null) return

    val context = LocalContext.current
    val size = update.bytes?.let { " (${Formatter.formatShortFileSize(context, it)})" }.orEmpty()
    AlertDialog(
        onDismissRequest = updates::offerSeen,
        title = { Text("Version ${update.version} is available") },
        text = {
            Text(
                "You have version ${BuildConfig.VERSION_NAME}. \"Download\" fetches the new one from GitHub in " +
                    "your browser$size. Open the file once it is there to install it over this one: your " +
                    "changes and settings are kept.\n\n" +
                    "Not now? The download stays in the menu, under \"About\"."
            )
        },
        confirmButton = {
            TextButton(onClick = { updates.offerSeen(); download(context, update) }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = updates::offerSeen) { Text("Later") } },
    )
}

/** A line for the menu that is there for as long as GitHub has a newer release than the app. */
@Composable
fun UpdateMenuLine() {
    val update = rememberUpdates().available.collectAsStateWithLifecycle().value ?: return
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Version ${update.version} is available", modifier = Modifier.weight(1f))
        TextButton(onClick = { download(context, update) }) { Text("Download") }
    }
}

private fun download(context: Context, update: AvailableUpdate) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser, so nothing to download with.
    }
}
