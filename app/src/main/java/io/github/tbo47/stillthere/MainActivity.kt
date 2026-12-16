package io.github.tbo47.stillthere

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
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
import io.github.tbo47.stillthere.ui.EditorScreen
import io.github.tbo47.stillthere.ui.EditorSession
import io.github.tbo47.stillthere.ui.LoginScreen
import io.github.tbo47.stillthere.ui.MainScreen
import io.github.tbo47.stillthere.ui.MainViewModel
import io.github.tbo47.stillthere.ui.MenuDialog
import io.github.tbo47.stillthere.ui.SurveyHost
import io.github.tbo47.stillthere.ui.TypeChooser
import io.github.tbo47.stillthere.ui.UploadDialog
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
        // Every start turns the background GPS back on; switched off, it stays off only until then.
        if (savedInstanceState == null) (application as StillThereApp).container.survey.appStarted()
        val webBase = (application as StillThereApp).container.server.webBase
        setContent {
            StillTherePOISurveyTheme {
                App(viewModel, webBase)
            }
        }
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

    // Without an OpenStreetMap account there is nothing to do here: the login screen comes first.
    val needsLogin = state.userName == null && !viewModel.lookingAround

    // Ask for the location once, when the map first shows; without it the map still works by
    // dragging. Not on top of the login screen: one question at a time.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.startLocation() }
    LaunchedEffect(needsLogin) {
        if (needsLogin) {
            // Logged out from the menu, or the server refused the login during an upload.
            showMenu = false
            showUpload = false
        } else if (!viewModel.hasLocationPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }
    // Position updates only while the app is on screen.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.startLocation() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopLocation() }
    // The GPS in the background and the survey: started here, and here its two questions are asked.
    SurveyHost(active = !needsLogin)

    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()

    val login: () -> Unit = {
        CustomTabsIntent.Builder().build().launchUrl(context, viewModel.beginLogin())
    }

    Box(Modifier.fillMaxSize()) {
        // The main screen places the messages itself, above what it shows at its lower edge.
        Scaffold(snackbarHost = { if (needsLogin) SnackbarHost(snackbar) }) { padding ->
            if (needsLogin) {
                LoginScreen(
                    configured = viewModel.isLoginConfigured,
                    busy = viewModel.loggingIn,
                    onLogin = login,
                    onSignUp = { CustomTabsIntent.Builder().build().launchUrl(context, viewModel.signUpUrl) },
                    onLookAround = viewModel::lookAround,
                    modifier = Modifier.padding(padding),
                )
            } else {
                MainScreen(
                    state = state,
                    viewModel = viewModel,
                    onOpenUpload = { showUpload = true },
                    onOpenMenu = { showMenu = true },
                    snackbar = { SnackbarHost(snackbar) },
                    modifier = Modifier.padding(padding),
                )
            }
        }

        // The editor slides over the main screen, which stays alive underneath: the map keeps
        // its tiles and position, so coming back is instant.
        val session = viewModel.editor
        var lastSession by remember { mutableStateOf<EditorSession?>(null) }
        if (session != null) {
            lastSession = session
        }
        AnimatedVisibility(
            // Out of the way while its POI gets a new position on the map.
            visible = session != null && viewModel.placement == null,
            enter = slideInVertically { it / 6 } + fadeIn(),
            exit = slideOutVertically { it / 6 } + fadeOut(),
        ) {
            // lastSession keeps the content drawn while it animates out.
            lastSession?.let {
                EditorScreen(
                    session = it,
                    today = state.today,
                    freshFor = state.freshFor,
                    webBase = webBase,
                    onSave = viewModel::saveEditor,
                    onDelete = viewModel::deleteEditorPoi,
                    onMove = viewModel::startMoving,
                    onScanned = viewModel::qrScanned,
                    onSkipLinkCheck = viewModel::skipLinkCheck,
                    onClose = viewModel::closeEditor,
                    onAi = if (aiPrefs.showButton) viewModel::startAiScanInEditor else null,
                )
            }
        }

        // Declared after the editor, so that it wins while the editor is still sliding away.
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
        UploadDialog(state, viewModel, onLogin = login) { showUpload = false }
    }
    if (showMenu) {
        MenuDialog(state, viewModel, onLogin = login) { showMenu = false }
    }
    AiScanHost(viewModel)
    // Last, so that it lies over the upload dialog it may have been opened from.
    viewModel.decision?.let {
        ConflictDialog(it.poi, onChoose = viewModel::resolveConflict, onDismiss = viewModel::postponeDecision)
    }
}

@Composable
private fun AiScanHost(viewModel: MainViewModel) {
    val scan = viewModel.aiScan ?: return
    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()
    when (scan) {
        is AiScanUiState.Setup -> AiSettingsDialog(
            current = aiPrefs,
            firstUse = true,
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
