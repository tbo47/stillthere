package io.github.tbo47.stillthere

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.ui.AiCameraScreen
import io.github.tbo47.stillthere.ui.AiErrorDialog
import io.github.tbo47.stillthere.ui.AiProcessingDialog
import io.github.tbo47.stillthere.ui.AiReviewDialog
import io.github.tbo47.stillthere.ui.AiScanUiState
import io.github.tbo47.stillthere.ui.AiSettingsDialog
import io.github.tbo47.stillthere.ui.ConflictDialog
import io.github.tbo47.stillthere.ui.EditorOverlays
import io.github.tbo47.stillthere.ui.EditorSession
import io.github.tbo47.stillthere.ui.GpsGateDialog
import io.github.tbo47.stillthere.ui.MainScreen
import io.github.tbo47.stillthere.ui.MainViewModel
import io.github.tbo47.stillthere.ui.MenuDialog
import io.github.tbo47.stillthere.ui.QrScannerScreen
import io.github.tbo47.stillthere.ui.ScanDialogs
import io.github.tbo47.stillthere.ui.ScanState
import io.github.tbo47.stillthere.ui.SurveyHost
import io.github.tbo47.stillthere.ui.TypeChooser
import io.github.tbo47.stillthere.ui.UpdateHost
import io.github.tbo47.stillthere.ui.UploadDialog
import io.github.tbo47.stillthere.ui.rememberGpsGate
import io.github.tbo47.stillthere.ui.theme.StillTherePOISurveyTheme
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory((application as StillThereApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A cold start through the login redirect; a recreated activity must not replay it.
        if (savedInstanceState == null) handleLoginRedirect(intent)
        // Every start ends a pause of the recording.
        if (savedInstanceState == null) (application as StillThereApp).container.survey.appStarted()
        val webBase = (application as StillThereApp).container.server.webBase
        setContent {
            StillTherePOISurveyTheme {
                App(viewModel, webBase)
            }
        }
    }

    /** Also when the app comes back from another app or the phone is unlocked: the map then goes to the device. */
    override fun onStart() {
        super.onStart()
        viewModel.onBackOnScreen()
    }

    /** Another app, the home screen or the lock screen. Not a turn of the phone, after which the screen is rebuilt at once. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) viewModel.onLeftScreen()
    }

    /** The browser returning from the OpenStreetMap login page (`stillthere://oauth?...`). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLoginRedirect(intent)
    }

    private fun handleLoginRedirect(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (viewModel.isLoginRedirect(uri)) viewModel.finishLogin(uri)
    }
}

@Composable
private fun App(viewModel: MainViewModel, webBase: String) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var showUpload by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // collectLatest: a newer message takes the place of one that is still showing.
        viewModel.messages.collectLatest { message ->
            val action = when {
                message.undo != null -> "Undo"
                message.conflictKey != null -> "Choose"
                else -> null
            }
            val result = snackbar.showSnackbar(
                message = message.text,
                actionLabel = action,
                duration = if (message.long) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoRemoval(message)
                message.conflictKey?.let(viewModel::decide)
            }
        }
    }

    // The app cannot be used without the GPS. An OpenStreetMap account is needed only to upload:
    // the upload dialog asks for it.
    val gpsGate = rememberGpsGate(
        check = { viewModel.gpsMissing },
        onOpen = viewModel::startLocation,
    )
    // The GPS runs only while the app is on screen.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.startLocation() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopLocation() }
    // The survey, also only while the app is on screen: started here, and here its invitation and
    // its suggestion are made. Never at the first start, and not on top of something the user is doing.
    SurveyHost(
        active = gpsGate.need == null,
        mayAsk = !showUpload && !showMenu && viewModel.editor == null && viewModel.placement == null &&
            viewModel.choosingTypeAt == null && viewModel.aiScan == null && viewModel.previewScan == null &&
            viewModel.decision == null,
    )
    // In the APK from GitHub only: says when there is a newer release to download there.
    UpdateHost(active = gpsGate.need == null)

    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()

    val login: () -> Unit = {
        CustomTabsIntent.Builder().build().launchUrl(context, viewModel.beginLogin())
    }
    val signUp: () -> Unit = {
        CustomTabsIntent.Builder().build().launchUrl(context, viewModel.signUpUrl)
    }

    Box(Modifier.fillMaxSize()) {
        // The main screen places the messages itself, above what it shows at its lower edge.
        Scaffold { padding ->
            MainScreen(
                state = state,
                viewModel = viewModel,
                webBase = webBase,
                // Reachable beside the open editor on a wide screen: what is in it is not uploaded.
                onOpenUpload = { if (viewModel.closeEditorOrAsk()) showUpload = true },
                onOpenMenu = { showMenu = true },
                snackbar = { SnackbarHost(snackbar) },
                // The room for the system's bars is taken here, once: the editor, which the main
                // screen shows in its sheet, would otherwise leave it free a second time.
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            )
        }

        // What the editor shows over the whole screen, sheet and system bars included. Not while
        // its POI gets a new position on the map.
        viewModel.editor?.takeIf { viewModel.placement == null }?.let { session ->
            EditorOverlays(session, onScanned = viewModel::qrScanned)
        }
        // The QR scan of a POI's preview: the editor's camera and dialogs, without the editor.
        viewModel.previewScan?.let { PreviewScanHost(it, viewModel) }

        BackHandler(enabled = viewModel.placement != null, onBack = viewModel::cancelPlacement)

        // "What is it?" for a POI that is being added, over the map and its pin.
        AnimatedVisibility(visible = viewModel.choosingTypeAt != null, enter = fadeIn(), exit = fadeOut()) {
            TypeChooser(
                nsi = viewModel.chooserNsi,
                onPick = viewModel::createPoi,
                onBack = viewModel::closeTypeChooser,
            )
        }
    }

    if (showUpload) {
        UploadDialog(state, viewModel, onLogin = login, onSignUp = signUp) { showUpload = false }
    }
    if (showMenu) {
        MenuDialog(state, viewModel, onLogin = login, onSignUp = signUp) { showMenu = false }
    }
    AiScanHost(viewModel)
    // Last, so that it lies over the upload dialog it may have been opened from.
    viewModel.decision?.let {
        ConflictDialog(it.poi, onChoose = viewModel::resolveConflict, onDismiss = viewModel::postponeDecision)
    }
    // Over everything, and without closing any of it: with the GPS back on, the work goes on where it was.
    GpsGateDialog(gpsGate)
}

/**
 * The QR scan started from the preview of a POI ([MainViewModel.previewScan]): the camera over
 * the whole screen, then the dialogs the editor shows after a scan. Here "Add" stores the link
 * at once, and whatever else ends the scan leaves the POI as it was.
 */
@Composable
private fun PreviewScanHost(session: EditorSession, viewModel: MainViewModel) {
    if (session.scan == ScanState.Camera) {
        QrScannerScreen(onResult = viewModel::qrScanned, onClose = viewModel::endPreviewScan)
    }
    ScanDialogs(
        scan = session.scan,
        tags = session.tags,
        onAdd = viewModel::addScannedLink,
        onUseLinkInCode = session::useLinkInCode,
        onSkipCheck = viewModel::skipLinkCheck,
        onScanAgain = session::startScan,
        onDismiss = viewModel::endPreviewScan,
    )
}

@Composable
private fun AiScanHost(viewModel: MainViewModel) {
    val scan = viewModel.aiScan ?: return
    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()
    when (scan) {
        is AiScanUiState.Setup -> AiSettingsDialog(
            current = aiPrefs,
            firstUse = true,
            checkKey = viewModel::checkClaudeKey,
            onSave = viewModel::saveAiSettings,
            onDismiss = viewModel::cancelAiScan,
        )
        is AiScanUiState.Camera -> AiCameraScreen(
            onCaptured = viewModel::onAiPhotoCaptured,
            onOpenSettings = viewModel::openAiSettingsDuringScan,
            onClose = viewModel::cancelAiScan,
        )
        is AiScanUiState.Processing -> AiProcessingDialog(
            status = scan.status,
            onCancel = viewModel::cancelAiScan,
        )
        is AiScanUiState.Review -> AiReviewDialog(
            poiTitle = PoiLabel.title(viewModel.editor?.takeIf { scan.forEditor }?.tags ?: scan.poi.tags),
            extracted = scan.extracted,
            forEditor = scan.forEditor,
            onSaveToPoi = viewModel::applyAiResultAndSave,
            onOpenEditor = viewModel::applyAiResultInEditor,
            onRetake = viewModel::retakeAiPhoto,
            onDismiss = viewModel::cancelAiScan,
        )
        is AiScanUiState.Error -> AiErrorDialog(
            message = scan.message,
            onRetry = viewModel::retakeAiPhoto,
            onOpenSettings = viewModel::openAiSettingsDuringScan,
            onDismiss = viewModel::cancelAiScan,
        )
    }
}
