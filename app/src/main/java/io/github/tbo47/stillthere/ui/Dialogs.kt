package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.BuildConfig
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.data.AppInfo

internal const val LOGIN_SETUP_HELP =
    "This build has no OpenStreetMap client id yet. Register an OAuth 2 application at " +
        "openstreetmap.org (My Settings → OAuth 2 applications) with the redirect URI " +
        "${AppInfo.OAUTH_REDIRECT_URI} and the permissions “read user preferences” and “modify the map”, " +
        "put its client id into local.properties as osm.oauth.clientId=…, and rebuild."

/**
 * Logging in, for whoever has no account connected yet. The app is used without one; only the
 * upload needs it, so this shows in the upload dialog and in the menu.
 *
 * @param why the sentence above the buttons: what the account is for, where it shows
 * @param busy the browser has come back from the login page and the app is fetching the token
 */
@Composable
private fun LoginOffer(
    why: String,
    configured: Boolean,
    busy: Boolean,
    onLogin: () -> Unit,
    onSignUp: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            !configured -> Text(LOGIN_SETUP_HELP, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Text("Logging in…", style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                Text(why, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onLogin) { Text("Log in") }
                    OutlinedButton(onClick = onSignUp) { Text("Create an account") }
                }
                Text(
                    "New to OpenStreetMap? Create the account in the browser, confirm the e-mail " +
                        "you get, then come back here and log in.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Review and send the pending edits: who is logged in, what will be uploaded (each entry can be
 * taken back), and the changeset comment.
 */
@Composable
fun UploadDialog(
    state: MainUiState,
    viewModel: MainViewModel,
    onLogin: () -> Unit,
    onSignUp: () -> Unit,
    onDismiss: () -> Unit,
) {
    var edits by remember { mutableStateOf<List<Poi>?>(null) }
    // Saveable: the dialog stays open while the user logs in in the browser, which may cost the
    // activity its life.
    var comment by rememberSaveable { mutableStateOf("") }
    var commentTouched by rememberSaveable { mutableStateOf(false) }

    // Reverting an entry or settling a conflict changes a count, which reloads the list and the
    // proposed comment.
    LaunchedEffect(state.pendingEdits, state.conflicts) {
        edits = viewModel.pendingEdits()
        if (!commentTouched) comment = viewModel.suggestedComment()
    }

    val list = edits
    val canUpload = state.userName != null && list.orEmpty().any { it.conflicts.isEmpty() } && comment.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload to OpenStreetMap") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.userName == null) {
                    LoginOffer(
                        why = "Your changes are saved to OpenStreetMap under your name. " +
                            "Log in to your OpenStreetMap account to upload them.",
                        configured = viewModel.isLoginConfigured,
                        busy = viewModel.loggingIn,
                        onLogin = onLogin,
                        onSignUp = onSignUp,
                    )
                } else {
                    Text("Logged in as ${state.userName}", style = MaterialTheme.typography.bodyMedium)
                }
                when {
                    list == null -> Unit
                    list.isEmpty() -> Text("There are no changes to upload.")
                    else -> {
                        OutlinedTextField(
                            value = comment,
                            onValueChange = { comment = it; commentTouched = true },
                            label = { Text("Changeset comment") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Column {
                            for (poi in list) {
                                HorizontalDivider()
                                PendingEditRow(
                                    poi,
                                    onRevert = { viewModel.revert(poi.key) },
                                    onDecide = { viewModel.decide(poi.key) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.upload(comment); onDismiss() }, enabled = canUpload) { Text("Upload") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PendingEditRow(poi: Poi, onRevert: () -> Unit, onDecide: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(PoiLabel.title(poi.tags), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (poi.deleted) {
                Text(
                    text = if (poi.element.canBeDeleted) "Delete" else "Mark as gone; its shape stays on the map",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (poi.isNew) {
                Text("New", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            poi.moved?.let { target ->
                val meters = Geo.distanceMeters(LatLon(poi.element.lat, poi.element.lon), target)
                Text(
                    "Moved ${formatDistance(meters)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            // A removal only carries the day the POI was found missing: not worth a line.
            for ((key, value) in if (poi.deleted) emptyMap() else poi.changes) {
                val before = poi.element.tags[key]
                Text(
                    text = when {
                        value == null -> "− $key = ${before.orEmpty()}"
                        before == null -> "+ $key = $value"
                        else -> "$key: $before → $value"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (poi.conflicts.isNotEmpty()) {
                Text(
                    "Someone else changed this too. It is not uploaded until you choose which version to keep.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = onDecide) { Text("Choose…") }
            }
            poi.error?.let {
                Text("Last attempt failed: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        IconButton(onClick = onRevert) {
            Icon(
                painterResource(R.drawable.ic_undo),
                contentDescription = if (poi.isNew) "Discard this new POI" else "Discard this change",
            )
        }
    }
}

/** "0.4 m", "12 m", "1.3 km": short distances keep a decimal, because a metre matters there. */
/** Why a POI is pointed out as old; see [io.github.tbo47.stillthere.core.osm.CheckDate.untouchedYears]. */
fun untouchedText(years: Int): String = "Not edited for $years years"

fun formatDistance(meters: Double): String = when {
    meters < 10 -> "%.1f m".format(java.util.Locale.ROOT, meters)
    meters < 1000 -> "${Math.round(meters)} m"
    else -> "%.1f km".format(java.util.Locale.ROOT, meters / 1000)
}

/** Account, how long a POI stays green, housekeeping, the way to the survey settings, and credits. */
@Composable
fun MenuDialog(
    state: MainUiState,
    viewModel: MainViewModel,
    onLogin: () -> Unit,
    onSignUp: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showSurveySettings by remember { mutableStateOf(false) }
    if (showSurveySettings) SurveySettingsDialog(onDismiss = { showSurveySettings = false })

    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()
    var showAiSettings by remember { mutableStateOf(false) }
    if (showAiSettings) {
        AiSettingsDialog(
            current = aiPrefs,
            firstUse = false,
            checkKey = viewModel::checkClaudeKey,
            onSave = { method, key ->
                viewModel.saveAiSettings(method, key)
                showAiSettings = false
            },
            onDismiss = { showAiSettings = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Still There") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("OpenStreetMap account", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                if (state.userName == null) {
                    LoginOffer(
                        why = "Not logged in. The account is needed only to upload your changes.",
                        configured = viewModel.isLoginConfigured,
                        busy = viewModel.loggingIn,
                        onLogin = onLogin,
                        onSignUp = onSignUp,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.userName, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::logout) { Text("Log out") }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("How long a POI stays green", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Counted from the day it was last checked. Schools, hospitals, churches and the like " +
                        "always stay green for ${CheckDate.STRUCTURE_FRESH_FOR.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in FreshFor.entries) {
                        FilterChip(
                            selected = choice == state.freshFor,
                            onClick = { viewModel.setFreshFor(choice) },
                            label = { Text(choice.label) },
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Data", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Removes the downloaded POIs from this device. Changes waiting for upload are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { viewModel.clearDownloads(); onDismiss() }) { Text("Remove downloaded data") }

                Spacer(Modifier.height(16.dp))
                Text("Cell towers and Wi-Fi", style = MaterialTheme.typography.titleSmall)
                Text(
                    surveyMenuLine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { showSurveySettings = true }) { Text("Cell towers and Wi-Fi…") }

                Spacer(Modifier.height(16.dp))
                Text("AI sign & menu scanner", style = MaterialTheme.typography.titleSmall)
                Text(
                    aiPrefs.method?.title ?: "Not chosen yet — you will be asked on first use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show the AI button on a POI", Modifier.weight(1f))
                    Switch(checked = aiPrefs.showButton, onCheckedChange = viewModel::setShowAiButton)
                }
                OutlinedButton(onClick = { showAiSettings = true }) { Text("AI settings…") }

                Spacer(Modifier.height(16.dp))
                Text("About", style = MaterialTheme.typography.titleSmall)
                UpdateMenuLine() // in the APK from GitHub only
                Text(
                    "Version ${BuildConfig.VERSION_NAME}" +
                        (if (BuildConfig.OSM_SERVER == "dev") " · OSM sandbox server" else "") +
                        "\n\nMap data © OpenStreetMap contributors (ODbL). " +
                        "Street map by OpenFreeMap © OpenMapTiles, in the OSM Bright style, changed for this app (BSD-3-Clause, design CC BY 4.0). " +
                        "Aerial imagery © Esri and its data providers. " +
                        "POI icons from CoMaps (Apache-2.0; © My.com B.V., Organic Maps contributors, CoMaps contributors), redrawn for this app's markers. " +
                        "Brand suggestions from the name-suggestion-index (BSD-3-Clause), " +
                        "country borders from country-coder (ISC). Map rendering by MapLibre Native (BSD-2-Clause). " +
                        "QR codes read with ZXing (Apache-2.0).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
