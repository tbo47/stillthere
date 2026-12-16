package io.github.tbo47.stillthere.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.StillThereApp
import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.core.survey.ThrottleHint
import io.github.tbo47.stillthere.data.survey.SurveyController
import io.github.tbo47.stillthere.data.survey.SurveyPrefs
import io.github.tbo47.stillthere.data.survey.SurveyStatus
import io.github.tbo47.stillthere.ui.theme.NoticeBackground
import io.github.tbo47.stillthere.ui.theme.NoticeText

// What the two databases are, said the same way wherever it is said.
private const val ABOUT_OPENCELLID =
    "OpenCelliD is open data: a map of the world's cell towers that anyone may download and use."
private const val ABOUT_BEACONDB =
    "BeaconDB is what major Linux distributions use to tell a laptop or a phone where it is, for free."
private const val WHAT_IS_SENT =
    "Sent are positions along your way with the towers and networks heard there. No name and no " +
        "account go with them. Hidden networks, and networks whose owner opted out with “_nomap” in " +
        "the name, are left out."

private const val OPENCELLID_SITE = "https://opencellid.org/"

@Composable
private fun rememberSurvey(): SurveyController {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as StillThereApp).container.survey }
}

/**
 * The switch in the corner of the map: the background GPS – and with it the recording of towers
 * and networks – runs, or it does not. [onMessage] gets a sentence that says what a tap did.
 */
@Composable
fun SurveyButton(onMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val survey = rememberSurvey()
    val running by survey.running.collectAsStateWithLifecycle()
    val prefs by survey.settings.state.collectAsStateWithLifecycle()
    SmallFloatingActionButton(
        onClick = {
            when {
                running -> {
                    survey.stop()
                    onMessage(if (prefs.recording) "Background GPS and recording stopped" else "Background GPS stopped")
                }
                survey.start() -> onMessage(
                    if (prefs.recording) "Background GPS on, recording along the way" else "Background GPS on"
                )
                else -> onMessage("The background GPS needs the permission for your precise location")
            }
        },
        modifier = modifier,
    ) {
        Icon(
            painterResource(if (running) R.drawable.ic_survey else R.drawable.ic_survey_off),
            contentDescription = if (running) "Background GPS is on. Stop it" else "Background GPS is off. Start it",
            tint = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Everything about the background GPS and the survey that happens without being asked for:
 * starting the service when the app comes on screen, the explanation shown once, and the
 * suggestion about Android's Wi-Fi scan limit. It draws nothing unless a dialog is due.
 *
 * @param active false while the login screen is showing: nothing starts and nothing is asked
 */
@Composable
fun SurveyHost(active: Boolean) {
    val survey = rememberSurvey()
    val context = LocalContext.current
    val prefs by survey.settings.state.collectAsStateWithLifecycle()

    // Permissions and the scan limit change outside the app: looked at again on every return.
    var returns by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        returns++
        if (active) survey.appVisible()
    }
    LaunchedEffect(active) { if (active) survey.appVisible() }
    if (!active) return

    val canRun = remember(returns) { survey.canRun }
    val throttled = remember(returns, prefs.wifi) { survey.wifiThrottled }

    // The service is running by the time this is answered; started once more, its notification shows.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        survey.ensureRunning()
    }

    when {
        // Without the precise position there is nothing to explain yet.
        !canRun -> Unit
        !prefs.introSeen -> SurveyIntroDialog(sendAtFirst = prefs.recording) { send ->
            survey.settings.update { it.introAnswered(send) }
            survey.ensureRunning()
            if (!survey.hasNotificationPermission) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        ThrottleHint.due(prefs.useDays.count, prefs.wifi, throttled, prefs.throttleHintDay) -> {
            // Either answer starts the count of days until the next reminder.
            val shown = { survey.settings.update { it.copy(throttleHintDay = it.useDays.count.coerceAtLeast(1)) } }
            ThrottleDialog(
                developerOptionsOn = survey.developerOptionsOn,
                onOpen = {
                    shown()
                    openThrottleSetting(context, survey.developerOptionsOn)
                },
                onDismiss = shown,
            )
        }
    }
}

/**
 * Shown once, when the map is first reached with the position allowed: what the app does with
 * the GPS, and the question whether towers and networks are to be recorded and sent to BeaconDB
 * and OpenCelliD. The switch that answers it is on to begin with. Nothing runs before
 * "Continue", and the dialog cannot be left any other way.
 *
 * @param sendAtFirst where the switch stands when the dialog opens
 */
@Composable
private fun SurveyIntroDialog(sendAtFirst: Boolean, onAnswer: (send: Boolean) -> Unit) {
    // Saveable: turning the phone must not put a switch back on that was just switched off.
    var send by rememberSaveable { mutableStateOf(sendAtFirst) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("An exact position, and a way to help") },
        text = {
            // On an ordinary phone all of it shows at once. Where it does not fit, the text scrolls and
            // the switch stays in view: nobody should say yes to something they have not seen.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Still There is of little use with a vague position, so it keeps the GPS running: while " +
                            "you use it, and in the background in between. That costs battery."
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_survey),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "This button in the corner of the map stops it. So does “Stop” in the notification.",
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                    Text("Do you want to help two public projects?", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "The app can note which cell towers and Wi-Fi networks your phone hears where, and send " +
                            "that on. With it, other devices find out where they are without GPS."
                    )
                    Text("• $ABOUT_BEACONDB")
                    Text("• $ABOUT_OPENCELLID")
                    Text(WHAT_IS_SENT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "OpenCelliD also needs an access token. You can add it in the menu under “GPS and survey”, " +
                            "and change your answer there.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(
                    title = "Send to BeaconDB and OpenCelliD",
                    note = if (send) "On: recorded along the way and sent." else "Off: nothing is recorded or sent.",
                    checked = send,
                    onChange = { send = it },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAnswer(send) }) { Text("Continue") } },
    )
}

/** Where the switch for Android's Wi-Fi scan limit is, in words that fit this phone. */
private fun throttleSteps(developerOptionsOn: Boolean): String =
    if (developerOptionsOn) {
        "In Settings → System → Developer options, switch off “Wi-Fi scan throttling”. Nothing else there needs to change."
    } else {
        "1. Turn on the developer options: in Settings → About phone, tap “Build number” seven times.\n" +
            "2. In Settings → System → Developer options, switch off “Wi-Fi scan throttling”. Nothing else " +
            "there needs to change."
    }

private fun throttleButton(developerOptionsOn: Boolean): String =
    if (developerOptionsOn) "Open the developer options" else "Open “About phone”"

// Android's own Settings app scrolls to the entry with this key and flashes it, when it is asked
// to with these two extras. They are not part of the public API: a phone whose settings do not
// know them opens the page at its top, which is what happened before.
private const val SETTINGS_HIGHLIGHT = ":settings:fragment_args_key"
private const val SETTINGS_ARGUMENTS = ":settings:show_fragment_args"
private const val KEY_SCAN_THROTTLING = "wifi_scan_throttling"
private const val KEY_BUILD_NUMBER = "build_number"

/**
 * Opens the developer options at "Wi-Fi scan throttling" – or, while they are not turned on,
 * "About phone" at "Build number", which is where they are turned on.
 */
private fun openThrottleSetting(context: Context, developerOptionsOn: Boolean) {
    val page = if (developerOptionsOn) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS else Settings.ACTION_DEVICE_INFO_SETTINGS
    val entry = if (developerOptionsOn) KEY_SCAN_THROTTLING else KEY_BUILD_NUMBER
    val direct = Intent(page)
        .putExtra(SETTINGS_HIGHLIGHT, entry)
        .putExtra(SETTINGS_ARGUMENTS, bundleOf(SETTINGS_HIGHLIGHT to entry))
    for (intent in listOf(direct, Intent(Settings.ACTION_SETTINGS))) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
            // Not every phone has every settings page: the next, more general one.
        }
    }
}

/**
 * The suggestion made to somebody who uses the app often, and again every now and then while
 * Android's limit is still on; see [ThrottleHint].
 */
@Composable
private fun ThrottleDialog(developerOptionsOn: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hear more Wi-Fi networks") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "You use Still There often. Android lets an app look for Wi-Fi networks only four times in " +
                        "two minutes, so on a walk it looks about every 40 metres and misses networks in between."
                )
                Text("With the limit switched off, it looks every 10 seconds.")
                Text(throttleSteps(developerOptionsOn))
                Text(
                    "You find this again in the menu, under “GPS and survey”.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onOpen) { Text(throttleButton(developerOptionsOn)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}

/** Opened from the menu: the background GPS, what is recorded, the OpenCelliD token, and how it is going. */
@Composable
fun SurveySettingsDialog(onDismiss: () -> Unit) {
    val survey = rememberSurvey()
    val context = LocalContext.current
    val prefs by survey.settings.state.collectAsStateWithLifecycle()
    val status by survey.status.collectAsStateWithLifecycle()
    val running by survey.running.collectAsStateWithLifecycle()
    val onWifi by survey.onWifi.collectAsStateWithLifecycle()

    var returns by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { returns++ }
    LaunchedEffect(Unit) { survey.refreshStatus() }
    val canRun = remember(returns) { survey.canRun }
    val throttled = remember(returns) { survey.wifiThrottled }
    val wifiCanScan = remember(returns) { survey.wifiCanScan }
    val developerOptionsOn = remember(returns) { survey.developerOptionsOn }

    // Stored when the dialog closes, not letter by letter: half a token would only be refused.
    var token by remember { mutableStateOf(prefs.token) }
    val close = {
        val typed = token.trim()
        if (typed != prefs.token) {
            survey.settings.update { it.copy(token = typed) }
            survey.settingsChanged()
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("GPS and survey") },
        text = {
            // Switches and token first, the explanation after: this is opened to change something.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow(
                    title = "GPS in the background",
                    note = when {
                        !canRun -> "Needs the permission for your precise location."
                        running -> "Running: the position is exact the moment you look at the phone. It costs battery."
                        else -> "Off until the app is next started. The GPS runs only while the app is on screen."
                    },
                    checked = prefs.background && canRun,
                    enabled = canRun,
                    onChange = { on -> if (on) survey.start() else survey.stop() },
                )

                Text("Record along the way", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                SwitchRow(
                    title = "Wi-Fi networks",
                    note = if (prefs.wifi && !wifiCanScan) "Wi-Fi is switched off on this phone, so none are heard." else "Sent to BeaconDB.",
                    checked = prefs.wifi,
                    onChange = { on -> survey.settings.update { it.copy(wifi = on) } },
                )
                SwitchRow(
                    title = "Cell towers",
                    note = if (token.isBlank()) "Sent to BeaconDB. With a token below, to OpenCelliD as well." else "Sent to BeaconDB and OpenCelliD.",
                    checked = prefs.cells,
                    onChange = { on -> survey.settings.update { it.copy(cells = on) } },
                )
                if (prefs.recording && !running) {
                    Text(
                        "Nothing is recorded while the GPS in the background is off.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Text("Send", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                SwitchRow(
                    title = "Over Wi-Fi only",
                    note = if (prefs.wifiOnly) "Scans wait until the phone is on Wi-Fi." else "Off: scans are also sent over mobile data.",
                    checked = prefs.wifiOnly,
                    onChange = { on ->
                        survey.settings.update { it.copy(wifiOnly = on) }
                        // Switched off on the mobile network: what waited for Wi-Fi may go now.
                        if (!on) survey.uploadIfDue()
                    },
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.filterNot(Char::isWhitespace) },
                    label = { Text("OpenCelliD access token") },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Your own token, which is free: sign up at opencellid.org and copy it from your account " +
                        "page. Without one, cell towers go to BeaconDB only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { openInBrowser(context, OPENCELLID_SITE) }) { Text("Open opencellid.org") }

                for (line in statusLines(prefs, status, survey.isEmulator, onWifi)) {
                    Text(line.text, style = MaterialTheme.typography.bodySmall, color = if (line.problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (prefs.wifi && throttled) {
                    Surface(color = NoticeBackground, contentColor = NoticeText, shape = MaterialTheme.shapes.small) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Hear more Wi-Fi networks", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Android lets an app look for Wi-Fi networks only four times in two minutes. With " +
                                    "that limit switched off, the app looks every 10 seconds instead of every 31.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(throttleSteps(developerOptionsOn), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { openThrottleSetting(context, developerOptionsOn) }) {
                                Text(throttleButton(developerOptionsOn), color = NoticeText)
                            }
                        }
                    }
                }

                Text("Where it goes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "Cell towers and Wi-Fi networks noted together with your position let other devices find " +
                        "out where they are without GPS.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("• $ABOUT_BEACONDB", style = MaterialTheme.typography.bodySmall)
                Text("• $ABOUT_OPENCELLID", style = MaterialTheme.typography.bodySmall)
                Text(WHAT_IS_SENT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
    )
}

/** One line of the settings that says how the survey is going; [problem] lines are shown in red. */
data class StatusLine(val text: String, val problem: Boolean = false)

/**
 * What the settings say under the switches. Nothing while nothing was ever recorded.
 *
 * @param onWifi the phone reaches the internet over Wi-Fi right now
 */
fun statusLines(prefs: SurveyPrefs, status: SurveyStatus, emulator: Boolean, onWifi: Boolean): List<StatusLine> {
    val lines = ArrayList<StatusLine>()
    if (status.waiting > 0 || prefs.sent > 0) {
        lines += StatusLine("${scans(status.waiting.toLong())} waiting to be sent, ${prefs.sent} sent so far.")
    }
    if (status.waiting > 0 && prefs.wifiOnly && !onWifi) {
        lines += StatusLine("The phone is not on Wi-Fi: they wait until it is.")
    }
    if (emulator) {
        lines += StatusLine("This is an emulator. Its cell tower and its Wi-Fi network are not real, so nothing is sent from it.")
    }
    when (status.openCellId) {
        SendOutcome.REFUSED_TOKEN -> lines += StatusLine("OpenCelliD does not accept this access token. Cell towers wait until it is corrected.", problem = true)
        SendOutcome.REJECTED -> lines += StatusLine("OpenCelliD turned down some of the scans.", problem = true)
        SendOutcome.SERVER_ERROR, SendOutcome.NO_CONNECTION, SendOutcome.FAILED ->
            lines += StatusLine("OpenCelliD could not be reached last time. The app tries again.")
        SendOutcome.SENT, null -> Unit
    }
    when (status.beaconDb) {
        SendOutcome.REJECTED -> lines += StatusLine("BeaconDB turned down some of the scans.", problem = true)
        SendOutcome.SERVER_ERROR, SendOutcome.NO_CONNECTION, SendOutcome.FAILED, SendOutcome.REFUSED_TOKEN ->
            lines += StatusLine("BeaconDB could not be reached last time. The app tries again.")
        SendOutcome.SENT, null -> Unit
    }
    return lines
}

private fun scans(count: Long): String = if (count == 1L) "1 scan" else "$count scans"

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser: the address is in the text above.
    }
}

/** A title with a line of explanation and a switch; the whole row toggles. */
@Composable
private fun SwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
